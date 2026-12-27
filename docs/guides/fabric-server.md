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
The counter survives content updates because the factory creates its state outside the definition's content.
Opening a second counter calls the factory again and starts at zero.

Keep the returned `UiSession` to switch between Screen and HUD, adjust visibility and input, or close the interface.
For later state or session access, enter `Strata.execute(server) { ... }` on the server thread.
This checks ownership synchronously.
An asynchronous caller must schedule work onto the native server thread first.

## Readiness, extensions, and lifecycle

`Strata.capabilities(player)` is null until successful negotiation or after the connection ends.
Register `Strata.listen(server, ownerMod) { event -> ... }` from `ServerLifecycleEvents.SERVER_STARTED` to receive typed readiness, disconnection, opening, presentation-change, and closure notifications.
Notifications execute on the server owner and cannot cancel committed transitions.
Opening and presentation-change notifications follow client acknowledgement; opening an API handle alone does not prove native application.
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
Native container changes retire ordinary remote Screens and Slot-bound HUDs; independent HUDs remain open.

Fabric play disconnection retires the current UI session even when the underlying socket continues through configuration.
A new play connection negotiates afresh; applications reopen UIs after readiness rather than retaining a session across configuration.
Paper/Folia and Velocity hosts use the same remote protocol and can coexist with a Fabric backend.
See [screens and state](screens-and-state.md), [platform events](../reference/platform-events.md), and the [remote protocol](../reference/remote-protocol.md) for the shared contracts.
