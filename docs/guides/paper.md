# Open screens and HUDs from Paper and Folia

Use this route when a backend plugin owns the action.
A player can edit a name on the client while your plugin reads that name and updates a counter on the server.
For commands owned by a proxy, use the [Velocity guide](velocity.md).

## Installation

Follow the [plugin installation guide](installation.md#paper-folia-and-velocity) for the server JAR, client setup and compile dependencies.
Check that `plugin.yml` lists `Strata` as a required dependency.
On Folia the consumer also needs `folia-supported: true`.
The [example descriptor](../../examples/paper/src/main/resources/plugin.yml) registers two commands with these settings.

## Try the example plugin

Build the runtime and sample from the same [checkout](../development/build.md#environment).

```shell
./gradlew :runtime:paper:pluginJar :examples:paper:jar
```

1. Put both the Strata plugin JAR and the example JAR in the server's `plugins` directory.
2. Start the server, connect with a matching Fabric client and run `/strata-demo` as a player.
3. Replace **Player** with **Alex** and press **Count: 0**. The label should read **Hello, Alex.** and the button should read **Count: 1**.
4. Run the command again. The next screen starts with a fresh name and count.

If you get a message asking you to reconnect, the command handler could not find a negotiated connection for that player.
Check the [client setup](installation.md#prepare-the-client) and reconnect before retrying.

## Open a screen

The [command handler](../../examples/paper/src/main/kotlin/dev/s7a/strata/examples/paper/PaperDemoPlugin.kt) calls the following code after identifying the sender as a `Player`.
Here `this` is the plugin and `definition` is a function that creates a new `UiDefinition`.

```kotlin
if (Strata.capabilities(player) == null) {
    player.sendMessage("Install the matching Strata Fabric runtime and reconnect before opening this screen.")
    return true
}
val session = Strata.open(this, player, definition = definition)
val status = Strata.execute(player) { session.status }
if (status is UiSessionStatus.Closed) player.sendMessage("The screen could not open: ${status.reason}.")
```

Use `dev.s7a.strata.paper.Strata` on Paper's primary thread or the player's owning Folia region.
`capabilities` returns null while negotiation is incomplete or unavailable.
The factory runs synchronously inside that player's UI execution owner.

In the [counter factory](../../examples/paper/src/main/kotlin/dev/s7a/strata/examples/paper/PaperDemoScreens.kt), the click count, name field and greeting are created once per opening, before the `UiDefinition` content runs.
This gives each player independent state that survives reevaluation.
If you already have a definition with correctly owned state, import `dev.s7a.strata.paper.open` and call `definition.open(ownerPlugin, player)`.

A returned `UiSession` lets the owner check `status` and `presentation`, switch presentation, change input controls and close the interface.
The immediate status check catches an early closure.
Wait for [platform events](#platform-events-and-migration) to learn when the client has applied the UI.

### Handle an unavailable player

For an optional opening, `Strata.openOrNull(ownerPlugin, player) { ... }` returns null if the runtime, owner, player connection or definition is unavailable.
It skips the factory outside the primary thread or owning region and before negotiation.
It runs the factory on the player owner, and a factory exception still propagates.
If the plugin is disabled or the client disconnects while the factory runs, the opening returns null and leaves the definition available.
Inspect the returned session status for failures after transfer.
Use `Strata.tryRegister(ownerPlugin, type)` for an optional extension.
It returns false when the owner cannot register or the schema is already reserved.

### Open an overlay

Choose `presentation = UiPresentation.Hud` on the definition to open an overlay.
Remote presentation is initially null and changes after the client applies it; unsupported declarations produce a terminal reason.

## Input and state

Use `onActivate { ... }` for button actions.
Its receiver is the owning `UiSession`, so `close()` and `switch(UiPresentation.Hud)` control the UI delivering that event.
Typed input subscriptions declare their propagation policy before the event; event-dependent synchronous decisions require a client extension.
Run `/strata-input-demo` to open the [input example](../../examples/paper/src/shared/kotlin/dev/s7a/strata/examples/paper/PaperInputScreens.kt) and try its filtering and notifications; the [remote protocol](../reference/remote-protocol.md#editing-and-local-behavior) defines their contract.

Paper evaluates declarations and runs handlers on its primary thread.
Folia uses the player's entity scheduler, so state, declarations, and handlers follow that player across region and physical-thread changes.
The same plugin jar supports both platforms; a consuming plugin must also declare `folia-supported: true` and obey [Folia's region ownership rules](https://docs.papermc.io/paper/dev/folia-support/).
A player's handler may access only world and entity state owned by its current region.
Schedule work for other entities through their own schedulers; do not synchronously wait for another region.

Keep database and network work asynchronous and publish results through a state source.
For direct updates to caller-retained UI state on Folia, first schedule onto the player with `player.scheduler`, then call `Strata.execute(player) { ... }`.
`execute` is synchronous: it enters that player's UI owner but does not move the call onto a region.
Do not share owner-confined mutable UI state between players, or capture state constructed outside the player's factory or `execute` scope.
The `UiDefinition.open` extension remains available when its captured state already belongs to the correct owner.

Access the common session inside its execution owner; external Folia callbacks use `Strata.execute(player) { ... }` for properties and controls after entering the player's region.
Disconnect, entity retirement, and Strata shutdown release the screen and transport queues.
A dependent plugin's disable event withdraws its schemas immediately and retires affected screens before the next player-owned operation.
Terminal resource cleanup must not mutate world state: Folia can retire entities in a restricted callback or stop regions before plugin shutdown.

## Resources and extensions

Resources and native rendering capabilities come from the installed client.
Ordinary movement, including riding a minecart, keeps the UI open.
Slots use the player's existing native container; changing it retires ordinary remote screens and HUDs bound to that container, while independent HUDs remain open.
When teleportation closes a native inventory, reopen a fresh container-bound definition after arrival while retaining its caller-owned state.
See the [remote protocol](../reference/remote-protocol.md) for resource, container, and lifecycle constraints.

Register schemas with `Strata.register(ownerPlugin, projectionType)` before negotiation and install matching client factories in `FabricRemoteScreens.registry` before the first connection.
Schema changes require reconnecting; disabling an extension owner closes screens that depend on it.
The [declaration projection SPI](../reference/declaration-projection.md) defines custom component and event contracts.

## Platform events and migration

Listen to the events in `dev.s7a.strata.paper.event` with ordinary Bukkit listeners.
They report client readiness, connection end, and applied UI opening, presentation changes, and closure inside the player's UI execution owner.
Folia normally delivers them from that player's region; terminal delivery during retirement or shutdown does not grant access to native world state.
The [platform event contract](../reference/platform-events.md) defines notification order and ownership.
Use the [shared UI guide](screens-and-state.md) for categories, visibility, interaction, and game input policies.

`ScreenDefinition`, `Screens.open(...)`, and `PaperScreens.open(...)` remain [deprecated compatibility entries](../../DEPRECATION.md#paper-ui-entry-points).
New consumers need only `paper-api`; do not bundle the API or depend on implementation classes to handle lifecycle events.
