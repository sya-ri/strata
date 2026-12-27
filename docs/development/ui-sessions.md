# UI sessions

This is the internal session contract for runtime implementers.
`runtime:core` coordinates retained trees, local state, revisioned sources, input, and coroutine work so adapters share one lifecycle and failure model.
Application authors use [UiDefinition and component state](../guides/screens-and-state.md); the local delegates and coroutine generations described here are not a public screen-definition API.

| Investigating | Relevant contract |
| --- | --- |
| Open, switch or close | [Presentation](#public-presentation-controls), [adapter bridge](#runtime-adapter-bridge) and [ownership](#ownership-and-lifecycle) |
| Missed or repeated updates | [State reads](#local-and-external-state), [observed regions](#retained-observed-regions) and [frame order](#frames-and-input) |
| Work arriving after detachment | [Coroutine generations](#coroutine-generations) and [cleanup failures](#task-and-cleanup-failures) |

## Public presentation controls

The public `dev.s7a.strata.ui.UiSession` is a stable event/control handle; the retained engine below owns content independently of native wrappers.
`RuntimeUiController` sequences desired controls, records only acknowledged application, defers operations to its outer transaction boundary, and releases driver/cleanup captures before terminal notifications.
A driver must explicitly acknowledge or reject its submitted sequence after native installation; returning from a driver is not application evidence.
Older replies cannot replace newer pending state, and close supersedes uncommitted controls.
The outermost event submits at most 64 changes, including any synchronous requests from the driver.
Beyond that limit, requests for a different configuration return `UiRejection.Capacity` and leave the last submission eligible for acknowledgement.
The next event gets a fresh budget.
Control identities never wrap, so exhausting the sequence space requires a fresh session for further changes.
Closing remains available in either case.

`Node.bindRuntime` supplies each retained node's event receiver together with its invalidation owner.
Modifier descriptions and projection handlers carry receiver function types, never a captured declaration scope or process-wide current UI.
Binding remains available during cleanup notifications, but the owning handle is already terminal when the session closes.
Standalone trees and engines supply an unpresented receiver that supports deferred close and rejects native presentation/input operations.

Minecraft keeps one retained host and exchanges only its foreground/HUD attachment; native wrapper removal detaches without closing that host.
If attachment fails before native initialization, the adapter prepares native screen events before terminal cleanup removes the wrapper.
After a local Fabric presentation is acknowledged, a host callback exception that closes its controller with `UiCloseReason.Failed` is logged at the screen boundary after cleanup.
The client can keep rendering unrelated HUDs.
Installation failures, unmanaged screens, errors outside the failed controller transaction and fatal errors still propagate to the caller.
Screen/HUD switching clears focus, capture, and native key ownership before installing the next presentation.
HUD visibility uses category, then native screen kind, then the definition default; hidden content retains source/remote updates.
The adapter owns version-specific HUD, mouse, and native gameplay hooks; the public runtime has no Fabric API dependency.
`RuntimeUiInput` bounds held state by the adapter's mapping set and releases it on input-session, policy, editing, focus, and terminal boundaries.
When acquiring input directly from active gameplay, the Fabric adapter captures effective movement, jump, sneak, and sprint bindings before native resets and adopts the permitted held state only after successful installation for the same owner.
Adoption restores held state without replaying presses, queued clicks, or toggle transitions; attack, use, and discrete actions are never inherited.
Entering an editor, changing policy or owner, losing window focus, closing, and world or connection teardown release adopted state through the ordinary input gate.
Leaving an editor or restoring permission does not revive that state, and replacing another screen never inherits its input.

Remote controls are ordered by the owning Fabric, Paper, Folia, or Velocity session and confirmed after the client applies native presentation.
See the [remote protocol](../reference/remote-protocol.md) for application versus declaration acknowledgements and connection-wide budgets.

## Retained observed regions

Observe, direct-source components, and observed activation modifiers use one ObservedSourceRegistry in the session-owned UiTree.
The registry indexes sources by reference identity and retains each live source's committed, pending, and captured snapshots plus its subscription carrier, and the current source list of each observing node.
Source callbacks only enqueue revisions through the existing UiSessionBinding implementation.
Every binding is captured before any value comparison or node notification; all values are committed before observing nodes are notified.
DerivedStateSource exposes a pure upstream edge to this registry; ordinary mapped subscriptions remain independent adapters outside a UI tree.
After root snapshots commit, the registry walks only affected projection edges, computes each retained projection once for its input, and stops at equal results.
An identity-indexed consumer set coalesces repeated arguments, original/derived inputs, and multiple changed dependencies into one committed value tuple per affected node.
Unrelated consumers receive no tuple or callback.
Observation resources remain with retained nodes through session detachment.
Removing a node immediately removes its observation ownership, while a frame temporarily retains its last source binding until replacement nodes have been synchronized.
Readmission of the same source instance reuses that binding's committed and pending snapshots, even when its last former owner changed key, kind, or parent structure.
Sources still unreferenced at successful frame or attachment completion are closed before the operation returns, including cached-frame returns.
Standalone tree pipeline operations use the same temporary retention boundary and release unused bindings before returning.
Terminal failure or close releases all bindings; cleanup failures preserve the existing primary and suppressed-exception contract.
Deferred source cleanup follows the order in which final references were removed, and same-operation readmission cancels that source's pending release.

StateObserverNode is a privileged capability rather than a concrete-component branch in core.
The reconciler synchronizes its final source list immediately before deferred child materialization and visits parents before descendants.
Updating a DynamicChildrenNode description preserves its existing child set until dynamic reconciliation; an empty immutable description is not a request to dispose retained dynamic children.
Observe caches only its current derived child list and rebuilds it after a committed value or parent callback change.
Repeated geometry passes reuse that list, and identity-equal descriptions skip redundant reconciliation callbacks.
DeferredContentNode exposes pending evaluation separately from phase dirtiness, so evaluation runs before frame-cache selection without forcing measure or layout.
Actual reconciled child differences determine pipeline invalidation.
Transparent direct-source regions retain modifiers on the real primitive, forwarding parent data through ParentDataDelegateNode rather than moving focus or action ownership to a wrapper.
If a screen callback emits zero or multiple roots or rejects a built-in argument during construction, the session keeps its last admitted root or starts with an inert spacer.
The retained declaration and its callbacks advance together.
Direct construction still reports an illegal argument.
The session recognizes only `InvalidUiDeclarationException`, raised before resource acquisition or retained mutation.
Ordinary exceptions from application code, state ownership checks or extension callbacks follow the failure path.
Reads in the rejected evaluation still schedule later updates.
Multiple roots in an observed or optional region omit its content, and invalid list rows and state-backed children use an inert spacer.
This recovery is limited to built-in declaration rejection before retained mutation.
An observed region owns a fresh content scope per evaluation and at most one logical child, retaining input nodes through ordinary type and key matching.

Performance collection stays outside the production session; see [measurement boundaries](render-monitoring.md).
Collection remains absent by default; enabled collectors count actual callback execution and retain only detached interval evidence after terminal failure.

## Runtime adapter bridge

`dev.s7a.strata.runtime.spi` provides a public but opt-in runtime adapter bridge for platform runtimes that need to drive this session.
It is not an application screen-definition API and does not expose coroutines, state declarations, source bindings, `UiSession`, session state, or task-failure decision types.
`attach`, `detach`, `frame`, pointer input, focused keyboard and text input, input reset, and `close` are synchronous calls that must already run on the construction execution owner described below.
The synchronous bridge exposes no task-launching or dispatcher facility.
Its content lambda is evaluated during the first attach and reevaluated before a subsequent frame when an observed caller-owned state changes; reconciliation preserves matching retained nodes until terminal failure or close.
Each successful frame owns defensive read-only snapshots of size, drawing commands, and semantics, and all input is ignored until the first successful frame commits.
The session and adapter return the same `RuntimeUiFrame` value; only the session owns its cache and invalidation, so the adapter needs no wrapper cache or parallel cleanup state.
After that first frame, consecutive pointer, keyboard, and text events may arrive without another frame between them.
Before each event, the session resolves only pending retained measurement and layout using the last committed constraints; clean geometry invokes no measure or layout callbacks.
Dirty measurement also refreshes the retained dynamic children needed by virtual viewports.
Queued source revisions and session content evaluation advance through `frame` or the declaration-only projection boundary.
Animation timestamps, paint, semantics, and frame snapshots advance only through `frame`.
Timed frames first advance pointer-owned kinetic scrolling through the input boundary, before applying the frame's observation cutoff.
This lets scroll-driven row loading follow ordinary input ownership while keeping `FrameTimeNode` presentation callbacks free of session mutation.
Tap replay resolves retained geometry between its synthetic press and release; a removed or replaced initial hit cancels activation.
A future resize is not visible until its frame commits, and a pre-input geometry failure prevents event dispatch and follows the existing poison and cleanup contract.
This shared behavior applies to Minecraft hosts in both headless tests and Fabric event bursts; low-level `UiTree` users still explicitly measure and lay out dirty geometry before dispatch.
The bridge delegates exact primary-failure identity, suppression order, lifecycle transitions, and cleanup-once behavior to the retained session.
`projectDeclarations` uses the same frame operation, source cutoff, state-read tracking, deferred evaluation, and reconciliation while skipping measurement, layout, paint, and semantics.
It prepares declaration-specific derived metadata and bounded dynamic children, then exposes callback-local retained IDs and descriptions to a projection adapter.
`dispatchAction` runs an already authenticated and decoded remote handler through the input operation without requiring a rendered frame; it does not perform transport validation itself.
Both operations preserve the ordinary no-state-mutation-during-declaration rule and terminal failure cleanup.
It retains the content lambda while created, attached, or detached and releases it before cleanup callbacks after terminal failure or close.
Session detach retains the active `UiTree` and its node ownership; it cancels pointer capture and clears active hover and focused ownership before clearing the committed-frame marker, without rerunning node attach or detach lifecycle callbacks until terminal close.
`SessionAttachmentNode` adds a separate resource lifetime for retained nodes whose observations cannot remain active while detached.
After reconciliation, attachment resumes these nodes in effective parent-first order; the callback tolerates resources already acquired by ordinary `LifecycleNode.attach`.
Session detach suspends every such node in reverse-sibling descendant-first order even before the first successful frame, while retaining node identity and externally owned sources.
Suspension clears active references before fallible cleanup, and terminal lifecycle cleanup remains safe after an earlier suspension.
The opt-in `resetInputState` bridge gives native window-blur and input-reset handlers the same capture, hover, and focus cleanup without detaching the session or invalidating its committed frame.

The core session exclusively owns the screen callback across reactive evaluations and clears application captures before terminal node cleanup.
The Minecraft host retains a separate content-free evaluator so profile, font, and image resources remain available through reevaluation and detachment, then releases them after the retained tree.

## Ownership and lifecycle

A session captures the execution owner that creates it.
Normally this is its physical construction thread, preserving the existing thread-confinement contract.
A region-scheduled runtime can explicitly enter the opt-in `RuntimeExecutionOwner` before creating state and sessions.
Every later lifecycle operation, state access, frame, input dispatch, and terminal cleanup must enter that same owner.
It permits serial migration between physical threads, rejects concurrent entry before user code, and restores the caller's context even after failure.
Different owners remain isolated even when they share one physical thread.
`RuntimeExecutionOwner.current()` returns an opaque `ExecutionOwnerId`; compare captured identities with value equality.
The physical-thread fallback retains one distinct identity per JVM thread or JavaScript agent, independently of host thread equality.
The adapter must separately validate native region ownership; entering a UI owner does not grant platform access.
Synchronous evaluation contexts remain thread-local, and asynchronous tasks do not inherit the owner implicitly.
The synchronous runtime bridge uses this ownership rule; coroutine dispatch still checks physical-thread execution and is not a region-scheduling API.
Revisioned source callbacks are the exception: they may arrive on any thread, only replace a lock-protected pending snapshot, and never execute session work.

The lifecycle is:

| State | Retained ownership | Active task generation | Legal next transition |
| --- | --- | --- | --- |
| `Created` | declarations and subscriptions | no | attach or close |
| `Attached` | tree, declarations, and subscriptions | yes | detach, fail, or close |
| `Detached` | tree, declarations, and subscriptions | no | attach or close |
| `Failed(cause)` | cleanup already attempted | no | close |
| `Closed` | none | no | none |

The subscriptions retained in `Detached` are session-declared bindings; attachment-scoped node bindings suspend independently through `SessionAttachmentNode`.
Invalid transitions fail before changing the lifecycle.
An unrecoverable content, retained-tree, pipeline, or task failure records the exact primary `Throwable` in `Failed` and attempts cleanup.
Closing a failed session changes only the lifecycle to `Closed`, because failure cleanup has already run.
Repeated close after `Closed` is an execution-owner-confined no-op.

## Local and external state

### Caller-owned reactive state

`mutableStateOf(initialValue)` creates an owner-confined `MutableState<T>` with a read-only `State<T>` view.
Create it outside the `UiDefinition` content callback so reevaluation does not reset its value.
The retained session tracks reads of `value` during content evaluation, including reads in ordinary Kotlin `if`, `when`, loops, and called composition functions.
Unequal assignments mark every observing session dirty, and the next frame reevaluates content once before reconciliation.
Equal assignments do not invalidate content, and multiple writes before a frame are coalesced.
Each successful evaluation replaces its dependencies with exactly the states read by that evaluation, so values used only by an inactive branch no longer trigger rebuilds.
State read exclusively in an event callback is not a content dependency.
Deferred `Observe` regions own separate dependency sets and refresh without reevaluating an otherwise clean root.
Cached region access preserves those dependencies; a successful callback replaces them, and removal releases them before node cleanup.
Regions in one session share one mutation guard even when several regions and the root read the same state.
The value getters of existing `CheckboxState`, `CycleButtonState`, `SliderState`, `TextFieldState`, and `TextAreaState` participate in the same tracking, so conditions based on those values also rebuild their screen.
Their retained component subscriptions remain independent and continue to receive distinct normalized value changes.

The caller owns state independently of a screen.
Detach retains content dependencies so changes made while detached are observed on reattachment; close or terminal failure releases all dependencies without disposing caller-owned state.
Removing a branch follows ordinary retained-node cleanup and key identity rules; values that must survive removal belong outside that branch's node lifetime.
State access is rejected from another thread or from arbitrary value-equality code.
Writes during content evaluation, frame phases, lifecycle operations and terminal cleanup fail before changing the value, including writes to values the screen has never read.
The synchronous pointer capture cancellation event is a narrow exception.
After capture clears, its owner may reset caller-owned observable gesture state even during removal, input reset, detach, close or failure.
A surviving session consumes changes at the next cutoff.
Terminal sessions have released their state dependencies and cannot resume or expose closed bindings.
The event ends before hover, focus, detach or disposal callbacks run, including when cancellation throws.
Input callbacks may write state, and throwing equality preserves the previous value and the original exception.

### Session-owned declarations

Local state and external source bindings are declared only in `Created`, before content evaluation begins.
Their delegates may be read in `Created`, `Attached`, and `Detached`.
A changed local value marks content dirty; assigning an equal value does not.
Mutating an already-retained mutable value in place cannot be detected and therefore does not invalidate content.

Local writes are accepted outside an active session operation, from pointer callbacks including cancellation while attached, and from the current task-failure handler.
They are rejected during attach, content evaluation, reconciliation, lifecycle callbacks, frame pipelines, detach, binding establishment, and cleanup.
This keeps declarative measure, layout, paint, and semantics work free from state mutation while preserving event-driven updates.

Value equality can execute arbitrary application code.
The session guards local and bound-value comparisons so equality cannot recursively access delegates, declare state, bind a source, or re-enter lifecycle work.
A throwing comparison leaves local state and its dirty marker unchanged and releases the comparison guard.
A source may still publish a later revision from equality; that callback only enqueues the revision for the next cutoff.

Each source subscription returns an initial snapshot from the same linearization point that installs its observer.
Callbacks that race or precede the return from `subscribe` are merged with that snapshot by revision.
The execution owner first captures every session binding and every retained `FrameCutoffNode`, then commits the captured observations before content reconciliation.
Capture cannot invoke caller value equality or publish observations; commit evaluates session-bound value equality after releasing the binding lock.
A callback arriving after the cutoff remains pending for the following frame.
Each participating binding retains at most one transaction-local captured observation between these two phases, in addition to its committed and latest pending state.
Sources newly attached or replaced during reconciliation may paint their subscription's initial snapshot, but later callbacks wait for the next frame cutoff.

Public source consumers follow the same cutoff and attachment contracts; see [Canvas](../guides/canvas.md#cpu-sources) for the externally owned image-source case.

## Frames and input

Attach creates a retained tree when necessary, activates one task generation, applies pending source values, rebuilds dirty content once, and resumes attachment-scoped resources.
A frame applies another source cutoff, rebuilds dirty content at most once, then measures, lays out, paints, and collects semantics in order.
Its size, drawing commands, and semantics entries are defensive read-only snapshots.

Pointer, keyboard, committed-character, and preedit input are ignored until one complete frame has committed.
Afterward it targets the most recently committed tree.
State changed by an input callback becomes visible to retained UI behavior after the next successful frame.
Focused keyboard handlers receive each event before traversal, so only an ignored Tab `Press` moves focus; Shift reverses the cyclic parent-before-child and declared sibling paint order, while other modifier bits leave its direction unchanged.
Candidates must accept focus and intersect the root viewport plus every ancestor child clip, excluding clipped VirtualList overscan rows.
A placed current owner remains focused while clip-hidden and continues receiving ordinary focused input, but explicit Tab moves to a visible candidate.
Removing or unmaterializing that owner clears focus without stable-key reacquisition; the next forward or reverse Tab starts at the first or last currently eligible owner.
The first accepting placed `initialFocus` request in logical tree order applies after layout whenever the tree has no owner, including a newly opened screen or reattachment after focus-clearing detach; focus never transfers from a replaced screen into its successor.
Every Enter or Space `Press` that reaches a focused `onActivate` node, including repeats, invokes its action, while its false enabled overload contributes no pointer, keyboard, focus, or action reference.
Detach cancels active pointer capture, emits exit for active pointer-hover observers, clears focused ownership, invalidates the committed-frame marker, and retains the tree and state.
Captured input follows the [Element SPI](../reference/element-spi.md#paint-input-and-semantics); session detach and input reset cancel it even while nodes remain retained.
Input reset runs on the execution owner and preserves committed pixels and retained ownership.
Only the capture cancellation event may update pending state during reset.
Hover exit and focus loss retain the usual cleanup restrictions.
Capture, hover, and focus cleanup are all attempted when an earlier callback throws; the original failure remains primary and distinct later failures are suppressed in observation order.

## Coroutine generations

The session exposes one stable screen-scope facade internally, but each attachment supplies it with a fresh `SupervisorJob` generation.
Created, detached, failed, and closed contexts contain an already-cancelled job, so launches in those states never start their body.
Detach, failure, and close mark the current generation stale before cancelling its job.
Stale cancellation code cannot read or write session state or launch into a later generation.

The attachment token is also its coroutine context element.
On JVM it implements `ThreadContextElement`, so coroutine machinery installs and restores the generation even when execution moves through worker dispatchers.
On JavaScript the owner dispatcher installs the token only while running one synchronous continuation segment, then restores the caller's token in a `finally` block.
Failure delivery uses the same scoped installation on both targets.
Ordinary synchronous evaluation contexts do not propagate across suspension or asynchronous callbacks.

The caller supplies a runtime-owned dispatcher that always queues work onto the session's construction thread.
The dispatcher must not run a submitted block inline and must remain serviced while cancellation finalizers can resume.
Detach and close request cancellation but do not synchronously join arbitrary child work.
The current internal contract therefore requires a dispatcher whose lifetime is owned by the surrounding runtime rather than by one screen.

The supported off-thread pattern starts in the screen scope and uses `withContext` for the worker section.
Continuation after `withContext` returns through the generation dispatcher to the owner thread.
Passing another dispatcher directly to `launch` replaces the generation dispatcher for that coroutine body, so session state access from that worker fails owner-thread validation.
Replacing the scope job or exception handler is outside the session contract because it would bypass lifecycle ownership or failure policy.

## Task and cleanup failures

A `SupervisorJob` isolates sibling tasks.
Non-cancellation root failures are queued to the owner thread and passed to the configured typed decision handler.
`Continue` consumes the failure and keeps the current generation alive.
`FailSession` poisons a still-current session, cancels the generation, and cleans its resources.

A failure handler runs as a serialized session operation.
It may read and update current local state, but lifecycle reentry and new declarations are rejected.
If the handler throws, the task failure remains primary and a distinct handler failure is suppressed on it.

A failure may become stale while its owner-thread delivery is waiting in the dispatcher.
The handler still observes it under the stale generation, so it cannot access a reattached or closed session.
Stale `Continue` consumes the failure without mutation.
Stale `FailSession`, or a stale throwing handler, surfaces the task failure from the owner-dispatcher runnable without changing or cleaning the current session.

Terminal cleanup first closes source subscriptions in declaration order and then closes the retained tree.
Bindings discard committed, captured, and pending observations before closing subscriptions, so retained source callbacks cannot keep those values alive.
It attempts every resource exactly once even when callbacks fail.
The original failure instance remains primary, and later distinct handler, subscription, detach, and dispose failures are suppressed in observation order.
