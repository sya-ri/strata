# Remote UI protocol

The [Fabric server](../guides/fabric-server.md), [Paper or Folia plugin](../guides/paper.md) or [Velocity proxy](../guides/velocity.md) declares the UI, runs its handlers and owns the application model and authoritative state.
The client handles layout, rendering, focus, hover, pointer capture, scroll gestures and IME composition.
The optional [declaration projection SPI](declaration-projection.md) describes what the host sends to the client.

`runtime:remote` implements the JVM wire model and sessions without depending on Paper, Velocity or mapped Minecraft classes.

## Connection and messages

The Fabric adapter advertises `strata:ui` through native `minecraft:register`, then sends bounded discovery.
Each available host starts a fresh transport incarnation and sends `Hello`.
The client replies on that same incarnation.
The backend and proxy have separate endpoint identities and independent capability handshakes.

After a server switch, the proxy repeats backend discovery and renews its own transport incarnation.
This prevents discarded packets from leaving sequence gaps on either new connection.
Stale-incarnation frames cannot enter a successor's protocol connection.
Proxy routing admits only authenticated client proxy actions and current-backend server frames.
It handles the native event and submits safe writes itself, preventing later asynchronous listeners from forwarding retired backend traffic.

The wire format uses protocol version 1.
Use matching Strata releases on both endpoints.
Both sides require the same protocol version, intersect exact namespace/schema-version capabilities, and negotiate the minimum of each resource limit.
Registration freezes before a connection captures its capability snapshot.
No message supplies a class name, executable body, function, or server model.

### Snapshots and updates

`Snapshot` opens a complete session or resynchronizes its current revision, including typed presentation, category, visibility, input settings, HUD order, and the latest control sequence.
A connection routes one foreground screen and multiple HUDs by stable session ID.
A presentation switch keeps that ID.

`Update` carries a base revision, replacement and removal records and the next revision.
Every component and active modifier has a unique retained identity.
Validation rejects repeated child references, missing children, cycles, excessive depth and duplicate identities.
Prebuilt snapshots must also fit the negotiated tree bounds before encoding or invoking client decoders.
The client decodes registered properties and prepares state before replacing its declaration source.
A mismatched base revision requests `Resynchronize` without applying any patch prefix or replaying actions.

### Actions and acknowledgements

`Action` identifies the session, endpoint, exact event schema, and increasing operation sequence.
The host obtains the player's identity from the authenticated connection.
The payload cannot select a different player.
The server validates the session, endpoint identity and sequence before committing queued state for the next action.
It then checks current availability and the typed decoder, and executes through the shared core input boundary.
Duplicate sequences and retired endpoints never invoke handlers.
A sequence gap or invalid value ends the session.

`Acknowledgement` confirms processed operations and their resulting revision.
An acknowledgement ahead of the installed tree requests one snapshot.
Invalid receipts and unsent operation numbers terminate the affected client session without polling local edits.

The client sends `Applied` after validating and atomically installing a snapshot or update.
The server records the largest confirmed revision, ignores older duplicates and rejects confirmations for future revisions or another session.
`Applied` cannot tell the server whether a frame has reached the display or a player has seen it.

### Presentation and input requests

`Control` carries a server-sequenced presentation/input request, and `ControlApplied` confirms native application or a typed rejection.
Only the newest outstanding sequence may change the server handle's applied values.
Stale replies, snapshots and replies after close cannot roll them back.

`ControlRequest` carries an authenticated request from the client for that session, with its own increasing sequence.
The server orders it alongside its own requests.
After the resulting authoritative controls, `ControlReceipt` completes the matching request, including a duplicate or no-op request.
An older receipt cannot clear a newer request.
A rejected switch leaves the applied presentation in place.
Closing the session supersedes outstanding controls.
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
A newer local draft survives an older acknowledgement.
A new server replacement generation overrides pending edits.
If the confirmed text is unchanged, the client leaves the native editor and its editing state alone.
Views of a shared source use one draft and edit sequence.
Checkbox, slider and cycle actions use the endpoint of the view that received input.
Disabled views and tooltip contents cannot replace a live input endpoint for deferred edits.

Input modifier projections declare their event variants, optional key/button filters, fixed propagation result, and typed server endpoints before input occurs.
The client installs only those subscriptions and checks their filters before sending an event.
The server validates the same variant and filter before invoking its current handler.
Changing a subscription policy retires its endpoints.
The server acknowledges queued events for the old policy without calling a replacement handler.

Keyboard notifications preserve the physical key, scan code and all modifiers.
Pointer notifications preserve tree and local coordinates and fractional deltas.
Text notifications preserve committed Unicode scalars and IME composition details.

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
An ingress packet or command arriving after that point waits for a later tick.
An earlier arrival can still use the remaining budget.
The ingress poll observes emptiness under the queue lock, without a separate emptiness check.
Ending a drain still permits session state cutoffs, gap and assembly checks, negotiation deadlines, and bounded outgoing flush for that tick.

Velocity accepts discovery, backend changes and disconnections independently of the bounded consumer command queue.
For each discovered player, the worker reconciles the current backend before draining commands and again before processing packets if a change was reported during the drain.
A pending disconnect takes precedence even if the first discovery is still waiting for the worker.
It retires the pending discovery or backend change and prevents optional screen factories from running.
Shutdown completes any outstanding connection notifications after host cleanup.

Negotiation, missing sequences and partial assemblies expire with `TimedOut` at the deadline, even if a late fragment arrives before the next tick.
The receiver ignores duplicates unless two queued copies conflict, in which case validation fails.

### Packet ownership

Public `RemotePacket.decode` detaches its inner fragment, and `RemotePacketStream.offer(Frame, nowMillis)` snapshots arbitrary public frame storage before queue admission.
The common server and shared Fabric owner decoders use the opt-in `RemotePacketAdmission` handle for a fresh private fragment instead.
Only the native byte decoder can create a transferable handle.
Public frames and externally aliased payloads cannot enter this path.
The decoder still copies out of the native envelope, and the asynchronous ingress inbox still snapshots producer input.

After both owner checks pass, the stream consumes the handle before validation.
It retains the exclusive array or releases rejected storage without a second queue copy.
The decoding owner closes any handle that routing leaves unused.
A consumed or closed handle retains neither the packet nor the owner identity.
Immutable kind/address metadata remains readable, while reuse and consumption or release from another owner fail explicitly.
Queue byte/entry admission, duplicate and incarnation rules, gap deadlines, ordered delivery and terminal cleanup remain shared with the public copying overload.

### Connection and session limits

The native packet bound includes the fixed envelope.
Negotiation reserves those bytes when setting the fragment limit.
The binary value codec uses explicit tags, big-endian numeric fields, strict UTF-8, and bounded byte/collection lengths.
Limits include frame/message bytes, aggregate values, structural depth, declaration count, queued bytes, fragment assembly time, and reconstruction time.

The two endpoints negotiate HUD capacity per connection, with a default of 16.
Retained node and outgoing queue budgets cover all sessions on the connection.
The service checks the candidate node total before admitting each snapshot or update and stages all its fragments before charging the queue.
An oversized declaration closes only the projecting session with `ResourceLimit` and publishes no partial update.
Other sessions keep their queued work.
If a screen never admitted its first snapshot, its close notification is optional when the queue is full.
A transport failure, including a queue too full for a required close after a snapshot was admitted, can still retire the connection.
Hidden HUDs continue receiving updates.

Extension decoders and factories must be nonblocking.
The runtime checks work budgets around trusted callbacks and traversal, but cannot interrupt a running callback.
Fragment assembly accepts one ordered message at a time and rejects interleaving, replayed fragments, invalid offsets, and expired assemblies.

Closing a session removes its unsent messages.
If a fragment group has already started, the sender transmits an ordered zero-length cancellation frame before the typed close notification.
The peer releases the partial buffer without delivering incomplete data or interrupting another session's transfer.
Ordinary sends, including business operations, close the connection on queue exhaustion.
Only declaration admission can reject an update before committing its frames and still send a session close.

### Images and inventory

Images transfer either resource identifiers or detached pixel bytes.
CPU Canvas projects the committed source revision and image.
Native Canvas references an installed renderer schema.
A local host reserves the destination of a server-only `RemoteCanvas.source` and leaves it transparent.
A peer missing the renderer schema receives no properties and the projecting session ends with `UnsupportedType`.

For a tiled image, the server retains only the bounded working set and sends its ready and empty cells with the source generation.
The client reconstructs the standard tile renderer and replaces the entire current set on each tile source.
Replacing the source or closing the session releases pixels and subscribers.

Native Slot transactions additionally require the same captured client menu identity.
Changing containers closes affected slot-bound HUDs and ordinary remote screens.
Unrelated HUDs keep their state.

### Closing client state

Once `RemoteClientStates` closes, it cannot accept another entry or return to idle.
If a factory closes the store and then returns a fresh value, the store releases that value.
Creation and update callbacks cannot recursively prepare entries.
Retirement callbacks and polling cannot start preparation either.

Before invoking release callbacks in order, the store clears its entries and the derived set of editable keys.
If two keys refer to the same value, each key still gets its own release and polling behavior.
If a retirement callback fails before terminal close, remaining entries stay owned and pollable in their original order, with the original primary failure preserved.
See [remote editable membership](../development/performance.md#remote-editable-membership) for its current-state bound and release contract.

## Extensions and ownership

An extension chooses a namespaced `ProjectionType` and positive schema version.
Its declaration projection supplies detached properties and typed `ProjectionAction` or `ProjectionBinding` endpoints.
Use `RemoteRegistry.canRegister(type)` on the registry owner before installing an optional extension.
It checks exact duplicates across roles, modifiers and components without freezing registration.
Reading `types` or validating a remote tree freezes it.
`RemoteRegistry.element`, `modifier` and `statefulModifier` register trusted decoders and client factories.
Custom semantics roles register an explicit role projection type.

### State and endpoint identity

The client stores derived values in `RemoteClientStates`, keyed by remote identity and a trusted `RemoteStateKey`.

On the server each source identity in the next projection counts once, including identities retained from the prior projection.
Projecting one identity with conflicting schemas is rejected as `UnsupportedType` before invoking the incompatible reader.
Each action still occupies its own endpoint.
Exhausting an endpoint, generation, revision or transport identity space reports `ResourceLimit` before reuse.
A client control request that cannot obtain another sequence returns `UiRejection.Capacity` and preserves any pending receipt.

The negotiated collection limit applies to distinct typed keys in the incoming declaration, independently of the previous declaration.
Preparing the same pair twice reuses one value and applies both updates in order.
Preparation prunes omitted entries before adding fresh entries to the active set.
On failure the store releases unpublished values first, then session cleanup releases surviving values in their original admission order.
An excessive declaration reports `ResourceLimit` and receives no applied acknowledgement.

The client retains decoded factory captures only for the current tree.
Each key combines the retained component or modifier identity, exact schema and immutable wire properties.
Changing a property or retiring an identity replaces the capture.
Closing the session clears the tree.
This [presentation cache](../development/performance.md) preserves Canvas source identity across unrelated updates without storing authoritative server models or input values.

### Admission and shutdown

Registrations are optional for local-only components and modifiers.
A remote screen fails to open if a required projection is missing or its schema is unsupported.
Plugin disable, disconnect, screen replacement, native container replacement, decoding failure, handler failure, and resource limits release the corresponding owner references and transfer queues.

`RemoteScreenService.tryRegister` accepts a new exact server schema without replacing an existing registration.
`RemoteScreenService.openOrNull` preserves an available definition when the owner, peer, connection or transition budget cannot admit it.
It returns null for those cases and for a previously consumed definition.
Once a handle exists, inspect its status.
An invalid or unsupported title terminates the new handle before foreground replacement and before content evaluation.

The shared service stops accepting players, schemas and definitions permanently before it calls terminal listeners.
Another host can still use a definition rejected before admission.
Connection replacement also respects this cutoff if a disconnection listener closes the service.

Retiring an owner invalidates its pending openings before they can replace a live screen.
A replacement listener can retire the connection or owner, or request another foreground screen.
The superseded opening closes without evaluating its content, and the most recent admitted foreground remains active.
A title-encoding failure closes the admitted handle before error reporting, preserving the original failure if a close listener also throws.
Promoting a HUD to Screen preserves one foreground even when a close listener opens another screen.
A failing error reporter cannot interrupt cleanup of other selected sessions during service shutdown, owner retirement, or container changes.

The shared host queues at most 64 lifecycle transitions during one input handler.
It processes them on the same execution owner after the handler returns.
A connection replacement and its internal disconnect count as one transition.
An error in a queued transition or its reporter does not discard remaining work or replace an earlier handler failure.
This ordering keeps replacement, close, disconnect, inventory changes and plugin shutdown from re-entering a [session's input operation](../development/ui-sessions.md).
Requests beyond the 64-transition limit fail explicitly.
