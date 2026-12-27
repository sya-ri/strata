# Open screens and HUDs from Velocity

Use the Velocity plugin when a proxy owns the UI.
Strata queues the opening on a dedicated UI thread and returns a future.
A backend needs its own Strata installation only if it also opens interfaces.
For published artifacts, follow the [matching release documentation](https://github.com/sya-ri/strata/releases).

## Installation

Download `strata-runtime-velocity-<strata-version>-plugin.jar` from [GitHub Releases](https://github.com/sya-ri/strata/releases) or [Hangar](https://hangar.papermc.io/sya-ri/Strata) and place it in Velocity's `plugins` directory.
If your installer previously resolved the `plugin` classifier from Maven Central, switch it to the matching release asset for versions after 0.4.2.
Players need their Minecraft version's Strata Fabric runtime, Fabric API, and Fabric Language Kotlin.
Use the same Strata release on both ends, or build both from the same revision using the [build guide](../development/build.md#velocity-connection-verification).
Backends that also own screens install either the [Paper runtime](paper.md) or the [Fabric server runtime](fabric-server.md), depending on their platform.

Compile a consumer against `dev.s7a.strata:strata-velocity-api:<strata-version>` and Velocity API using `compileOnly` dependencies.
Declare a required dependency on plugin ID `strata` and do not bundle another Strata runtime.
See the [example build](../../examples/velocity/build.gradle.kts) and [plugin descriptor](../../examples/velocity/src/main/resources/velocity-plugin.json).

Import `dev.s7a.strata.velocity.Strata` as the platform entry point.

## Try the example plugin

From a [development checkout](../development/build.md#environment), build the runtime and the example together.

```shell
./gradlew :runtime:velocity:pluginJar :examples:velocity:jar
```

Install the resulting Strata plugin and example plugin in the proxy's `plugins` directory.
Start the proxy and a backend server configured in Velocity.
The backend needs no Strata plugin for this example.
Connect through the proxy with the matching Fabric client, join the backend and run `/strata-proxy-demo` as a player.
Enter a name and press the counter button.
The count should increase and the greeting should include the name you entered.

## Definitions and state ownership

Strata owns a dedicated UI thread for definitions, state access, and handlers.
Pass a factory to `Strata.open(ownerPlugin, player) { ... }`, creating the `UiDefinition` and owner-thread state inside it.
The [counter example](../../examples/velocity/src/main/kotlin/dev/s7a/strata/examples/velocity/VelocityDemoScreens.kt) shows the DSL and button handlers.
The returned future supplies a `UiSession`; queue reads of its live properties and calls to `switch(...)` or `close()` with `Strata.execute(ownerPlugin) { ... }`.
Inside a UI event callback, `this` is that session and operations already run on the owner thread.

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
