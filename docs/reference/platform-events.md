# Platform lifecycle events

Use `StrataClientReadyEvent` to learn when a player can receive a UI and `StrataUiOpenedEvent` to learn when the client has applied it.
[Paper and Folia](../guides/paper.md#platform-events-and-migration) publish these events in `dev.s7a.strata.paper.event` and [Velocity](../guides/velocity.md#platform-events-and-migration) in `dev.s7a.strata.velocity.event`.
[Fabric servers](#fabric-servers) report the same transitions through `StrataUiEvent`.

## Paper and Velocity events

| Event | Committed transition | Additional data |
| --- | --- | --- |
| `StrataClientReadyEvent` | A connection completes successful capability negotiation. | Negotiated `UiClientCapabilities`, including types and HUD limit. |
| `StrataClientDisconnectedEvent` | A previously ready connection ends. | Terminal reason. |
| `StrataUiOpenedEvent` | The client applies the session's first native presentation. | Owning plugin, stable identity, session, applied presentation, optional category. |
| `StrataUiPresentationChangedEvent` | The client applies a different presentation. | The same ownership fields, previous and applied presentation. |
| `StrataUiClosedEvent` | Session ownership ends, including an unsuccessful opening. | Ownership fields, last applied presentation or null, category, terminal reason. |

Every event identifies the authenticated player associated with that connection.
Each platform reports only the sessions it owns.
A Velocity listener, for instance, receives no UI events for a Paper plugin's screen on the backend.
Listeners cannot cancel a transition.
Synchronous component input still goes through the component callbacks.

## Application and terminal boundaries

An opening call can return a session before the client applies the screen or HUD.
`StrataUiOpenedEvent` waits for the client's acknowledgement.
That acknowledgement cannot tell you whether a frame has reached the display or the player has seen it.
Rejected and superseded switches do not produce a presentation-change event.
Duplicate acknowledgements and resynchronization do not repeat opening or roll back the last applied presentation.

Each session emits exactly one `StrataUiClosedEvent`.
If the client could not display the UI after the definition transferred, that event has a null presentation and no preceding `StrataUiOpenedEvent`.
Repeated calls to `close()` have no effect, and the session cannot reopen.

On disconnect, Strata reports all of the connection's UI closures before the disconnected event.
Each successful connection has its own pair of readiness and disconnection events.
Reconnecting or switching backends can start a new pair for the same player.

If a listener opens or closes another UI, Strata defers the operation under the same rules as for UI callbacks.
Strata commits the original transition before notifying listeners.
It reports listener failures without undoing that transition or retaining a closed session.

## Threads and dependency boundaries

Paper and Folia use ordinary Bukkit events with a separate handler list for each event class.
Paper delivers events on the primary server thread.
Folia normally delivers them on the player's entity region, inside that player's UI execution owner.
If a player changes regions, their UI keeps the same owner even when the scheduler uses another thread.
During entity retirement or shutdown, read the event snapshot because the terminal callback may lack permission to access the world.
External Folia state or session access must first reach the player's region and then enter `Strata.execute(player) { ... }`.
Compile against `strata-paper-api`, declare the installed Strata plugin dependency, and register normal Bukkit listeners.

Velocity submits ordinary event objects through its event manager without waiting for listeners on the UI worker.
The ordering guarantees apply to event submission.
Asynchronous listeners can overlap and finish out of order.

The player, owner, identity, presentation, category, capabilities and reason describe the session or connection at the time of the event.
The `session` field refers to a live session on the UI worker.
Queue property reads and operations through `Strata.execute(ownerPlugin) { ... }`.
Never block the UI worker waiting for an event listener or a returned future.
Compile against `strata-velocity-api` and declare the installed `strata` plugin dependency.

The [Paper guide](../guides/paper.md), [Velocity guide](../guides/velocity.md), and their compiled plugins show installation and public API use.
The [remote protocol](remote-protocol.md) describes negotiation and acknowledgement.
[Screens and state](../guides/screens-and-state.md) explains how to control a session and how long an event receiver stays valid.

## Fabric servers

`Strata.listen(server, ownerMod, listener)` publishes the same five committed transitions as `StrataUiEvent` variants with the authenticated `ServerPlayer`.
Callbacks and live session access require the server execution owner.
A subscription ends on explicit close, owner release or server shutdown.
A listener failure leaves the transition in effect.
Each logical server manages its own connections and sessions.
See the [Fabric server guide](../guides/fabric-server.md) for dependency and registration details.
