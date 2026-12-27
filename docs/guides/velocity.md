# Open screens and HUDs from Velocity

Use a Velocity plugin when the proxy owns the screen and its actions.
The proxy must have a backend connection for the player, even when the backend has no Strata plugin.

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

The [command handler](../../examples/velocity/src/main/kotlin/dev/s7a/strata/examples/velocity/VelocityDemoPlugin.kt) passes a factory to the proxy.
This is the opening call inside the command's `execute` method.

```kotlin
Strata.open(this@VelocityDemoPlugin, player, VelocityDemoScreens::counter).whenComplete { _, failure ->
    if (failure != null) {
        logger.warn("The example screen could not open", failure)
    }
}
```

Use `dev.s7a.strata.velocity.Strata`.
`Strata.open` queues [the counter factory](../../examples/velocity/src/main/kotlin/dev/s7a/strata/examples/velocity/VelocityDemoScreens.kt) on the proxy's dedicated UI thread.
That factory creates a new count, name field and greeting for the player.
It returns a `UiDefinition` whose button handler runs on the same thread.

The future supplies a `UiSession`.
An exceptional completion reports a problem with the opening call.
The example also listens for a [closure event](#platform-events-and-migration) with no applied presentation to catch a screen the client could not display.

Inside a UI event handler, `this` is the owning session.
From an external callback, use `Strata.execute(ownerPlugin) { ... }` for live property reads, `switch(...)` and `close()`.

### Handle an unavailable player

For optional work, `Strata.openOrNull(ownerPlugin, player) { ... }` completes with null when the plugin, worker, queue, negotiated connection or definition is unavailable.
It skips the factory when admission fails before execution.
Exceptions thrown by the factory complete the future exceptionally.
If the plugin is unloaded, the client disconnects or the backend changes while the factory runs, the future completes with null and leaves the definition available.
Consult the returned session status for closure after transfer.
`Strata.tryRegister(ownerPlugin, type)` completes with false if work cannot be admitted or a schema is already reserved.

The extension `definition.open(ownerPlugin, player)` also returns a future, but any captured owner-thread state must already belong to the UI thread.
Unavailable clients or unsupported declarations produce a terminal reason.

Use `Strata.capabilities(player)` to read negotiated capabilities asynchronously; null means negotiation is incomplete or the connection is unavailable.
Queue short external state updates with `Strata.execute(ownerPlugin) { ... }`.
Perform blocking work elsewhere, and never join a UI future from a handler or completion callback.

## Coexistence and lifecycle

One remote foreground Screen can coexist with multiple HUDs owned by Paper or Velocity.
Opening a foreground Screen replaces the previous remote foreground Screen; HUD visibility follows the definition's rules.
Switching backends retires native-container bindings and requires fresh negotiation.
Slots use the client's existing backend-managed container; Velocity does not create server inventories.
No Minecraft protocol translation or nested-proxy integration is provided.
The [remote protocol](../reference/remote-protocol.md) defines routing, resources, input propagation, and connection lifetimes.

Register extensions with `Strata.register(ownerPlugin, projectionType)` before negotiation and install matching client factories.
Missing capabilities reject the screen.
Call `Strata.release(ownerPlugin)` when a consumer stops its service early; proxy shutdown releases all owners automatically.

## Platform events and migration

Subscribe to the classes in `dev.s7a.strata.velocity.event` using Velocity's event manager.
They report negotiated client readiness, connection end, and proxy-owned UI opening, applied presentation changes, and closure.
Listeners run under Velocity's event execution model, so use detached event fields directly and queue live session access through `Strata.execute`.
The [compiled plugin](../../examples/velocity/src/main/kotlin/dev/s7a/strata/examples/velocity/VelocityDemoPlugin.kt) handles failed opening without reading owner-thread state from a listener.
See the [platform event contract](../reference/platform-events.md) for order and ownership, and the [shared UI guide](screens-and-state.md) for HUD and input behavior.

`VelocityScreens.open(...)` remains a [deprecated compatibility entry](../../DEPRECATION.md#velocity-ui-entry-points) returning the older remote handle.
New consumers compile against `velocity-api` and use the common `UiSession` through `Strata`.
