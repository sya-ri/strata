# Open screens and HUDs from a Fabric server

Keep the definition, values and actions in the server Mod when a click should change server-owned state.
The client lays out the interface, draws it and handles immediate feedback.
Use a [local screen](screens-and-state.md#open-on-the-local-client) for client preferences.

## Installation

Follow the [Fabric setup](installation.md#fabric-client-and-server) on both sides.
Include the versioned runtime on the server Mod's compile classpath to import `dev.s7a.strata.runtime.minecraft.fabric.Strata`.
The same Mod supports dedicated and integrated servers.
Vanilla players may join but cannot display a Strata interface.

## Definitions and ownership

Start after `ServerLifecycleEvents.SERVER_STARTED`.
On the server thread, check `Strata.capabilities(player)` for the connected `ServerPlayer`.
If the result is null, wait for [readiness](#readiness-extensions-and-lifecycle) or offer a fallback command.

The [compiled counter](../../integration/shared/minecraft-fabric/transport/verification/src/gametest/kotlin/dev/s7a/strata/integration/minecraft/fabric/FabricServerUiExample.kt) opens one session per call.
Pass your Mod's `ModContainer` as `owner`.

```kotlin
Strata.open(owner, player) {
    val count = mutableStateOf(0)
    UiDefinition("Server counter") {
        Column(spacing = 4) {
            Text("Count: ${count.value}")
            Button("Increment", 100, modifier = Modifier.onActivate { count.value++ })
        }
    }
}
```

The player sees **Count: 0**.
Each press of **Increment** updates the value on the server.
The factory creates `count` once per opening, so the value survives content updates.
A second counter starts at zero.

Keep the returned `UiSession` to switch between Screen and HUD, adjust visibility and input, or close the interface.
For later access to state or the session, call `Strata.execute(server) { ... }` on the server thread.
It checks ownership synchronously.
From an asynchronous callback, schedule the work on the native server thread first.

## Readiness, extensions, and lifecycle

`Strata.capabilities(player)` is null until successful negotiation or after the connection ends.
Register `Strata.listen(server, ownerMod) { event -> ... }` from `ServerLifecycleEvents.SERVER_STARTED` to receive typed readiness, disconnection, opening, presentation-change, and closure notifications.
Listeners run on the server owner after each transition and cannot cancel it.
The client must acknowledge a new presentation before Strata reports an opening or a presentation change.
`Strata.open` can return a session before that acknowledgement arrives.
Close the returned subscription on the server thread when it is no longer needed.

### Register client extensions

Register projection schemas with `Strata.register(server, ownerMod, projectionType)` before players negotiate, normally from `SERVER_STARTED`.
Install matching client factories in `FabricRemoteScreens.registry` during client initialization.
Existing connections must reconnect to negotiate added schemas.
The [declaration projection contract](../reference/declaration-projection.md) describes custom elements, modifiers, and action bindings.

### Release a connection or owner

`Strata.release(server, ownerMod)` closes owned UIs, withdraws schemas, and removes that owner's subscriptions.
Server shutdown automatically releases every owner and all player transports.
Each integrated server has an independent lifetime, including when singleplayer worlds are opened again in one client process.
Changing the native container closes ordinary remote screens and slot-bound HUDs.
Independent HUDs stay open.

When the Fabric play connection ends, the session closes even if the socket stays connected through configuration.
Wait for the next play connection to negotiate, then reopen the UI when the player is ready.
The [platform events](../reference/platform-events.md) describe that sequence.

A Fabric backend can coexist with Paper, Folia and Velocity hosts that use the same [remote protocol](../reference/remote-protocol.md).
[Screens and state](screens-and-state.md) explains how to control a session on any of these hosts.
