# Remote UI protocol

`runtime:remote` owns the JVM wire model and sessions without depending on Paper, Velocity, or mapped Minecraft classes.
The [Fabric server](../guides/fabric-server.md), [Paper or Folia plugin](../guides/paper.md) or [Velocity proxy](../guides/velocity.md) owns declarations, models, handlers and authoritative state.
The client owns retained layout, rendering, focus, hover, pointer capture, scroll gestures and IME composition.
The [declaration projection SPI](declaration-projection.md) is the optional platform-neutral boundary between those responsibilities.

## Connection and messages

The Fabric adapter advertises `strata:ui` through native `minecraft:register`, then sends bounded discovery.
Each available host responds with a `Hello` in a fresh host-generated transport incarnation; the client replies through that same incarnation.
The backend and proxy have separate endpoint identities and independent capability handshakes.
A proxy reissues backend discovery and renews its own transport incarnation after a server switch, so discarded transition packets cannot leave sequence gaps in either successor connection.
Stale-incarnation frames cannot enter a successor's protocol connection.
Proxy routing admits only authenticated client proxy actions and current-backend server frames.
It handles the native event and submits safe writes itself, preventing later asynchronous listeners from forwarding retired backend traffic.
The wire format uses protocol version 1; use matching Strata release versions on both endpoints.
Both sides require the same protocol version, intersect exact namespace/schema-version capabilities, and negotiate the minimum of each resource limit.
Registration freezes before a connection captures its capability snapshot.
No message supplies a class name, executable body, function, or server model.

### Snapshots and updates

`Snapshot` opens a complete session or resynchronizes its current revision, including typed presentation, category, visibility, input settings, HUD order, and the latest control sequence.
A connection routes one foreground Screen and multiple HUDs by stable session ID; switching does not allocate a new ID.
`Update` carries a base revision, replacement/removal records, and the next revision.
Every component and active modifier has a unique retained identity; repeated child references, missing children, cycles, excessive depth, and duplicate identities fail validation.
Prebuilt snapshots must also fit the negotiated tree bounds before encoding or invoking client decoders.
The client decodes registered properties and prepares state before replacing its declaration source.
A mismatched base revision requests `Resynchronize` without applying any patch prefix or replaying actions.

### Actions and acknowledgements

`Action` identifies the session, endpoint, exact event schema, and increasing operation sequence.
Each host binds reception to the actual sending player; callers cannot choose another player through a payload.
The server validates the session, endpoint identity and sequence before committing queued state for the next action.
It then checks current availability and the typed decoder, and executes through the shared core input boundary.
Duplicate sequences and retired endpoints never invoke handlers; gaps or invalid values fail the session.
`Acknowledgement` confirms processed operations and their resulting revision.
An acknowledgement ahead of the installed tree requests one snapshot.
Invalid receipts and unsent operation numbers terminate the affected client session without polling local edits.
The client sends `Applied` only after validating and atomically installing a snapshot or update.
The server records its largest confirmed revision, ignores older duplicates, and rejects confirmations for future revisions or another session.
This confirms declaration installation rather than framebuffer presentation or human observation.

### Presentation and input requests

`Control` carries a server-sequenced presentation/input request, and `ControlApplied` confirms native application or a typed rejection.
Only the newest outstanding sequence may change the server handle's applied values; stale replies, snapshots, and replies after close cannot roll them back.
`ControlRequest` carries authenticated client intent for that same session, with its own monotonic sequence.
The owning server handle orders it with server-originated controls.
`ControlReceipt` completes the matching client intent after resulting authoritative controls, including duplicate and no-op intents, without allowing an older receipt to clear a newer request.
Rejected switches retain the applied presentation; terminal close supersedes controls.
`Close` carries a detached typed reason.

## Portable text

The encoder flattens adjacent concatenations, unwraps singleton groups and keeps the innermost directly nested font.
Translation arguments retain their types except that non-finite floats and doubles use the strings `NaN`, `Infinity` or `-Infinity`.
The wire format continues to accept only finite real numbers.
`RemoteTextCodec.encodeOrNull` checks one normalized value against the requested structure, time and byte limits before a caller submits it.
An enclosing declaration or message can still exceed the aggregate budget.
Opaque platform text requires a registered extension.

## Editing and local behavior

Bindings identify the server source, its replacement generation, the last accepted editing sequence, the authoritative value, and the current endpoint.
The client retains native control state by source identity and trusted type token.
It flushes pending edits before a business action and before accepting an incoming update.
An older acknowledgement does not replace a newer local draft; a server replacement generation supersedes pending edits.
Equal confirmed text does not assign the native editor again, preserving its retained editing state.
Views of a shared source use one draft and edit sequence.
Checkbox, slider and cycle actions use the endpoint of the view that received input.
Disabled views and tooltip contents cannot replace a live input endpoint for deferred edits.

Input modifier projections declare their event variants, optional key/button filters, fixed propagation result, and typed server endpoints before input occurs.
The client installs only those subscriptions and checks their filters before sending an event.
The server validates the same variant and filter before invoking its current handler.
Changing a subscription policy retires its endpoints; already queued events for the old policy are acknowledged without calling a replacement handler.
Keyboard notifications preserve the physical key, scan code, and complete modifiers; pointer notifications preserve tree/local coordinates and fractional deltas; text notifications preserve committed Unicode scalars and IME composition details.
Fixed-button capture acquires and releases locally and sends gesture/cancellation notifications through separate endpoints.
An active gesture retains its original button policy until release or cancellation.
Callbacks that choose an `InputResult` or capture policy dynamically from an event still need a registered client implementation.
The client never waits for a server response to obtain a synchronous input result.
Stateful modifier registrations prepare shared native state outside declaration evaluation, alongside component preparation.

## Resources and bounds

### Ordering and timeouts

Each routed fragment has an independent strictly increasing envelope sequence.
The receiver restores order across asynchronous proxy events using a queue bounded by bytes, entries, and gap timeout, and drains a bounded number per owner tick.
Ingress, consecutive-sequence delivery, outgoing transport, and Velocity commands stop their drain at the first empty result or missing next sequence.
An ingress or command arrival after that observation remains queued for a subsequent tick; arrivals before it may still use the remaining budget.
The ingress poll observes emptiness under the queue lock, without a separate emptiness check.
Ending a drain still permits session state cutoffs, gap and assembly checks, negotiation deadlines, and bounded outgoing flush for that tick.
Velocity accepts discovery, backend changes and disconnections independently of the bounded consumer command queue.
For each discovered player, the worker reconciles the current backend before draining commands and again before processing packets if a change was reported during the drain.
A pending disconnect takes precedence even if the first discovery is still waiting for the worker.
It retires the pending discovery or backend change and prevents optional screen factories from running.
Shutdown completes any outstanding connection notifications after host cleanup.
Negotiation, missing sequences and partial assemblies expire with `TimedOut` at the deadline, including when a late fragment arrives before the next tick.
Duplicate sequences are ignored; conflicting queued duplicates fail validation.

### Packet ownership

Public `RemotePacket.decode` detaches its inner fragment, and `RemotePacketStream.offer(Frame, nowMillis)` snapshots arbitrary public frame storage before queue admission.
The common server and shared Fabric owner decoders use the opt-in `RemotePacketAdmission` handle for a fresh private fragment instead.
Only decoding native bytes creates that handle; no public Frame or externally aliased payload can become a transferable handle.
The decoder still copies out of the native envelope, and the asynchronous ingress inbox still snapshots producer input.
After both owner checks pass, the stream consumes the handle before validation and either retains its exclusive array or releases rejected storage without a second queue copy.
Routing that does not select a handle closes it on the decoding owner; consumed or closed handles retain neither the packet nor the owner identity.
Immutable kind/address metadata remains readable, while reuse and consumption or release from another owner fail explicitly.
Queue byte/entry admission, duplicate and incarnation rules, gap deadlines, ordered delivery and terminal cleanup remain shared with the public copying overload.

### Connection and session limits

The native packet bound includes the fixed envelope; negotiated fragment limits reserve its bytes.
The binary value codec uses explicit tags, big-endian numeric fields, strict UTF-8, and bounded byte/collection lengths.
Limits include frame/message bytes, aggregate values, structural depth, declaration count, queued bytes, fragment assembly time, and reconstruction time.
HUD capacity is negotiated per connection, with a default of 16.
Retained node and outgoing queue budgets cover all sessions on the connection.
The service checks the candidate node total before admitting each snapshot or update and stages all its fragments before charging the queue.
An oversized declaration closes only the projecting session with `ResourceLimit` and publishes no partial update.
Other sessions keep their queued work.
If a screen never admitted its first snapshot, its close notification is optional when the queue is full.
A transport failure, including a queue too full for a required close after a snapshot was admitted, can still retire the connection.
Hidden HUDs continue receiving updates.
Extension decoders and factories must be nonblocking; work-budget checks surround trusted callbacks and traversal rather than interrupting a running callback.
Fragment assembly accepts one ordered message at a time and rejects interleaving, replayed fragments, invalid offsets, and expired assemblies.
Closing a session removes its unsent messages.
If a fragment group has already started, an ordered zero-length cancellation frame releases the peer's partial buffer before the typed close notification; it never delivers incomplete application data or interrupts another session's transfer.
Ordinary sends, including business operations, close the connection on queue exhaustion.
Only declaration admission can reject an update before committing its frames and still send a session close.

### Images and inventory

Images transfer either resource identifiers or detached pixel bytes.
CPU Canvas projects the committed source revision and image.
Native Canvas references an installed renderer schema.
A local host reserves the destination of a server-only `RemoteCanvas.source` and leaves it transparent.
A peer missing the renderer schema receives no properties and the projecting session ends with `UnsupportedType`.
Tiled images retain only the standard bounded working set on the server, transfer its current ready/empty cells with a source generation, and reconstruct the standard tile renderer on the client.
Each client tile source replaces its complete current set; source replacement and terminal cleanup release pixels and subscribers.
Native Slot transactions additionally require the same captured client menu identity.
Container lifecycle changes retire affected Slot HUDs and ordinary remote Screens; unrelated HUDs retain their state.

### Closing client state

Client presentation-state close is an irreversible admission cutoff.
Creation and value-update callbacks cannot recursively prepare an entry; retirement callbacks have no admission window, and polling cannot start preparation.
A fresh value returned after its factory closed the store is released instead of admitted, and terminal close is never restored to an idle phase.
Close clears both authoritative entries and derived editable membership before ordered release callbacks; duplicate values under distinct keys preserve per-key release and polling behavior.
If a retirement callback fails before terminal close, remaining entries stay owned and pollable in their original order, with the original primary failure preserved.
See [remote editable membership](../development/performance.md#remote-editable-membership) for its current-state bound and release contract.

## Extensions and ownership

An extension chooses a namespaced `ProjectionType` and positive schema version.
Its declaration projection supplies detached properties and typed `ProjectionAction` or `ProjectionBinding` endpoints.
Use `RemoteRegistry.canRegister(type)` on the registry owner before installing an optional extension.
It checks exact duplicates across roles, modifiers and components without freezing registration.
Reading `types` or validating a remote tree freezes it.
`RemoteRegistry.element`, `modifier`, and `statefulModifier` register trusted decoders and client factories; custom semantics roles register an explicit role projection type.

### State and endpoint identity

Client preparation owns derived values in `RemoteClientStates`, keyed by remote identity plus a trusted `RemoteStateKey`.
On the server each source identity in the next projection counts once, including identities retained from the prior projection.
Projecting one identity with conflicting schemas is rejected as `UnsupportedType` before invoking the incompatible reader.
Each action still occupies its own endpoint.
Exhausting an endpoint, generation, revision or transport identity space reports `ResourceLimit` before reuse.
A client control request that cannot obtain another sequence returns `UiRejection.Capacity` and preserves any pending receipt.
The negotiated collection limit covers distinct typed keys in the incoming declaration, independently of the previous declaration.
Preparing the same pair twice reuses one value and applies both updates in order.
Preparation prunes omitted entries before adding fresh entries to the active set.
On failure the store releases unpublished values first, then session cleanup releases surviving values in their original admission order.
An excessive declaration reports `ResourceLimit` and receives no applied acknowledgement.
The client session also retains decoded factory captures for the current tree only.
Their keys are retained component/modifier identity, exact schema, and immutable wire properties; changed properties or retired identities replace them, and terminal close clears the tree.
This derived presentation cache preserves Canvas source identity across unrelated updates without caching authoritative server models or input values.

### Admission and shutdown

Registrations are optional for local-only components and modifiers.
A remote screen requiring an absent projection or unsupported schema fails explicitly before it can become a supported screen.
Plugin disable, disconnect, screen replacement, native container replacement, decoding failure, handler failure, and resource limits release the corresponding owner references and transfer queues.
Use `RemoteScreenService.tryRegister` to admit a new exact server schema without replacing an existing registration.
`RemoteScreenService.openOrNull` preserves an available definition when the owner, peer, connection or transition budget cannot admit it.
It returns null for those cases and for a previously consumed definition.
Once a handle exists, inspect its status.
An invalid or unsupported title terminates the new handle before foreground replacement and before content evaluation.
Closing the shared service permanently rejects new players, schemas, and definitions before terminal listeners run; definitions rejected before admission remain available to another host.
Connection replacement also respects this cutoff if a disconnection listener closes the service.
Retiring an owner invalidates its pending openings before they can replace a live screen.
A replacement listener can retire the connection or owner, or request another foreground screen.
The superseded opening closes without evaluating its content, and the most recent admitted foreground remains active.
A title-encoding failure closes the admitted handle before error reporting, preserving the original failure if a close listener also throws.
Promoting a HUD to Screen preserves one foreground even when a close listener opens another screen.
A failing error reporter cannot interrupt cleanup of other selected sessions during service shutdown, owner retirement, or container changes.
Common lifecycle/source-cutoff rules remain in [UI sessions](../development/ui-sessions.md); runtime cache admission remains in [performance](../development/performance.md).
The shared host queues at most 64 lifecycle transitions requested during one input handler and drains them inside its execution owner after that handler returns.
A connection replacement and its internal disconnect count as one transition.
An error in a queued transition or its reporter does not discard remaining work or replace an earlier handler failure.
Replacement, close, disconnect, inventory changes, and plugin shutdown therefore cannot reenter an active core input operation; excess transition requests fail explicitly.
