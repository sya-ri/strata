# Open screens and HUDs from Velocity

A Velocity plugin can open a screen for a player connected to a backend, even if that backend has no Strata plugin.
The proxy runs the screen's actions.

## Installation

Follow the [Velocity installation steps](installation.md#paper-folia-and-velocity) for the proxy JAR, client setup and compile dependencies.
Declare plugin ID `strata` as required, as in the [example descriptor](../../examples/velocity/src/main/resources/velocity-plugin.json).
A backend that opens its own screens also needs the [Paper](paper.md) or [Fabric server](fabric-server.md) integration.

## Try the example plugin

Build the runtime and sample from the same [checkout](../development/build.md#environment).

```shell
./gradlew :runtime:velocity:pluginJar :examples:velocity:jar
```

1. Install both plugin JARs in the proxy's `plugins` directory.
2. Start the proxy and a configured backend. Connect through the proxy with a matching Fabric client and join the backend.
3. Run `/strata-proxy-demo` as a player. Look for **This screen is owned by the proxy.**
4. Replace **Player** with **Alex** and press **Count: 0**. The greeting becomes **Hello, Alex.** and the button shows **Count: 1**.

## Definitions and state ownership

The [command handler](../../examples/velocity/src/main/kotlin/dev/s7a/strata/examples/velocity/VelocityDemoPlugin.kt) calls `Strata.open` from `execute` and logs failures in `whenComplete`.

```kotlin
Strata.open(this@VelocityDemoPlugin, player, VelocityDemoScreens::counter).whenComplete { _, failure ->
    if (failure != null) {
        logger.warn("The example screen could not open", failure)
    }
}
```

Import `dev.s7a.strata.velocity.Strata`.
`Strata.open` queues [the counter factory](../../examples/velocity/src/main/kotlin/dev/s7a/strata/examples/velocity/VelocityDemoScreens.kt) on the proxy's dedicated UI thread.
The factory creates a count, name field and greeting for this player and returns a `UiDefinition`.
The button handler runs on the same thread.

The future supplies a `UiSession` or completes exceptionally if the opening call fails.
The client can still fail to display the screen after the future returns a session.
The example catches that case by checking `event.presentation == null` in the [closure event](#platform-events-and-migration).

In a UI handler, `this` is the owning session.
From an external callback, queue short state updates, live property reads, `switch(...)` and `close()` through `Strata.execute(ownerPlugin) { ... }`.
Keep blocking work off the UI thread and never join a UI future from a handler or completion callback.

### Handle an unavailable player

To check the connection before opening, call `Strata.capabilities(player)`.
Its future yields null while negotiation is incomplete or the connection is unavailable.

`Strata.openOrNull(ownerPlugin, player) { ... }` completes with null if the plugin, worker, queue, negotiated connection or definition is unavailable.
If Strata rejects the request before execution, the factory never runs.
A factory exception completes the future exceptionally.
If the plugin unloads, the client disconnects or the backend changes during the factory call, the future yields null and the definition remains available.
After Strata takes ownership, check the session's status for closure.

The extension `definition.open(ownerPlugin, player)` also returns a future.
Any captured owner-thread state must already belong to the UI thread.
Check the close reason for an unavailable client or unsupported declaration.
For optional extensions, `Strata.tryRegister(ownerPlugin, type)` completes with false if Strata cannot queue the work or the schema is already reserved.

## Coexistence and lifecycle

A player can have one remote foreground screen and several HUDs from Paper or Velocity.
Opening another foreground screen replaces the previous one.
Each HUD follows its own visibility rules.

Slots use the client's existing backend-managed container.
Velocity does not create server inventories.
Switching backends ends those bindings and requires fresh negotiation.
Strata supports neither Minecraft protocol translation nor nested proxies.
The [remote protocol](../reference/remote-protocol.md) defines routing, resources, input propagation, and connection lifetimes.

Register extensions with `Strata.register(ownerPlugin, projectionType)` before negotiation and install matching client factories.
If the client lacks a required capability, the screen fails to open.
If your plugin stops its service early, call `Strata.release(ownerPlugin)`.
Proxy shutdown releases all owners automatically.

## Platform events and migration

Subscribe to the classes in `dev.s7a.strata.velocity.event` using Velocity's event manager.
These events tell the plugin when a client is ready or disconnects, and when a proxy-owned UI opens, changes presentation or closes.
Listeners run under Velocity's event execution model, so use detached event fields directly and queue live session access through `Strata.execute`.
The [compiled plugin](../../examples/velocity/src/main/kotlin/dev/s7a/strata/examples/velocity/VelocityDemoPlugin.kt) handles failed opening without reading owner-thread state from a listener.
See the [platform event contract](../reference/platform-events.md) for order and ownership, and the [shared UI guide](screens-and-state.md) for HUD and input behavior.

`VelocityScreens.open(...)` remains a [deprecated compatibility entry](../../DEPRECATION.md#velocity-ui-entry-points) returning the older remote handle.
For new plugins, compile against `strata-velocity-api` and use the `UiSession` returned through `Strata`.
