# Open screens and HUDs from Paper and Folia

A Paper or Folia plugin can read a name the player typed on the client and update a counter on the server.
For commands owned by a proxy, use the [Velocity guide](velocity.md).

## Installation

Follow the [plugin installation guide](installation.md#paper-folia-and-velocity) for the server JAR, client setup and compile dependencies.
Check that `plugin.yml` lists `Strata` as a required dependency.
On Folia, your plugin also needs `folia-supported: true`.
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

The [command handler](../../examples/paper/src/main/kotlin/dev/s7a/strata/examples/paper/PaperDemoPlugin.kt) checks that the sender is a `Player`, then checks the connection before opening a screen.
Here `this` is the plugin and `definition` creates a fresh `UiDefinition`.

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
If the definition's state already belongs to that player, import `dev.s7a.strata.paper.open` for the `UiDefinition.open` extension and call `definition.open(ownerPlugin, player)`.

A returned `UiSession` lets the owner check `status` and `presentation`, switch presentation, change input controls and close the interface.
The immediate status check catches an early closure.
Wait for [platform events](#platform-events-and-migration) to learn when the client has applied the UI.

### Handle an unavailable player

If the command can proceed without a screen, call `Strata.openOrNull(ownerPlugin, player) { ... }`.
It returns null if the runtime, owner, player connection or definition is unavailable.
On the wrong thread or region, or before negotiation, it skips the factory.
Otherwise the factory runs on the player's UI owner and any exception it throws propagates to the caller.

If the plugin is disabled or the client disconnects while the factory runs, the call returns null and the definition remains available.
Once Strata takes ownership, check the returned session's status for failures.
For optional extensions, `Strata.tryRegister(ownerPlugin, type)` returns false when the owner cannot register or the schema is already reserved.

### Open an overlay

Set `presentation = UiPresentation.Hud` on the definition to open an overlay.
The session's presentation stays null until the client applies it.
If the declaration is unsupported, the session closes with a reason.

## Input and state

Use `onActivate { ... }` for button actions.
Its receiver is the owning `UiSession`, so `close()` and `switch(UiPresentation.Hud)` control the UI delivering that event.
Each typed input subscription specifies in advance whether input propagates.
A synchronous decision that depends on the event itself requires a client extension.
Run `/strata-input-demo` to try filtering and notifications in the [input example](../../examples/paper/src/shared/kotlin/dev/s7a/strata/examples/paper/PaperInputScreens.kt).
The [remote protocol](../reference/remote-protocol.md#editing-and-local-behavior) describes how the client handles each subscription.

Paper evaluates declarations and runs handlers on its primary thread.
Folia uses the player's entity scheduler, so state, declarations, and handlers follow that player across region and physical-thread changes.
The same Strata plugin JAR supports both platforms.
Under [Folia's region ownership rules](https://docs.papermc.io/paper/dev/folia-support/), a player's handler can access only world and entity state owned by its current region.
Schedule work for other entities through their own schedulers and avoid waiting synchronously for another region.

Run database and network work asynchronously and publish the results through a state source.
If an external callback needs direct access to a Folia player's state or session, take two steps.

1. Schedule the callback on the player's region with `player.scheduler`.
2. Inside that callback, call `Strata.execute(player) { ... }` to read or change UI state, inspect the session or control the screen.

`execute` enters the player's UI owner synchronously and leaves the caller on its current region.
Create mutable UI state inside the player's factory or `execute` scope and keep it private to that player.

Disconnect, entity retirement and Strata shutdown release the screen and transport queues.
Disabling a dependent plugin withdraws its schemas immediately and retires affected screens before the next player-owned operation.
Keep world changes out of terminal cleanup because Folia can retire entities in a restricted callback or stop regions before plugin shutdown.

## Resources and extensions

Resources and native rendering capabilities come from the installed client.
Ordinary movement, including riding a minecart, keeps the UI open.
Slots use the player's existing native container.
Changing containers closes ordinary remote screens and HUDs bound to that container, while independent HUDs remain open.
When teleportation closes a native inventory, reopen a fresh container-bound definition after arrival while retaining its caller-owned state.
See the [remote protocol](../reference/remote-protocol.md) for resource, container, and lifecycle constraints.

Register schemas with `Strata.register(ownerPlugin, projectionType)` before negotiation and install matching client factories in `FabricRemoteScreens.registry` before the first connection.
Players must reconnect after a schema change.
Disabling an extension owner closes screens that depend on it.
The [declaration projection SPI](../reference/declaration-projection.md) defines custom component and event contracts.

## Platform events and migration

Listen to the events in `dev.s7a.strata.paper.event` with ordinary Bukkit listeners.
They report client readiness, connection end, and applied UI opening, presentation changes, and closure inside the player's UI execution owner.
On Folia, delivery normally runs in that player's region.
Callbacks during retirement or shutdown do not grant access to native world state.
The [platform event contract](../reference/platform-events.md) defines notification order and ownership.
Use the [shared UI guide](screens-and-state.md) for categories, visibility, interaction, and game input policies.

`ScreenDefinition`, `Screens.open(...)`, and `PaperScreens.open(...)` remain [deprecated compatibility entries](../../DEPRECATION.md#paper-ui-entry-points).
For lifecycle events, compile against `strata-paper-api` and let the installed plugin supply the API at runtime.
