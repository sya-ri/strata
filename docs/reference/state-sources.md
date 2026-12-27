# External state sources

A `StateSource<T>` lets a screen observe values published by another owner, such as a background save task.
The contract lives in `api` and requires neither coroutines nor a runtime implementation.
For values owned by the UI thread, use [local state](../guides/screens-and-state.md#own-component-state).

## Revisioned snapshots

`StateRevision` is a non-negative `Long` value with total numeric ordering, including zero and `Long.MAX_VALUE`.
Once a source publishes `Long.MAX_VALUE`, it cannot publish a later snapshot and must fail without mutating its current observation or notifying observers.
`StateSnapshot<T>` pairs a source-assigned revision with its value.
The snapshot is immutable, but it holds the original value without copying it.
Changing a published list in place would change what an earlier reader sees, so publish values that stay stable.
Snapshot equality compares both fields using Kotlin value equality.

For each subscription, callback revisions must strictly increase from the initial snapshot onward.
Within one source, equal revisions identify the same observation across all subscriptions.
A source cannot reuse a revision for a different value or wrap after `Long.MAX_VALUE`.
Consumers can reject stale observations by comparing revisions from the same source instance, even if the values themselves have no natural order.

## Atomic subscription

The covariant interface `StateSource<out T>` has one operation, `subscribe(observer)`.
It registers the observer and captures the latest snapshot at a single linearization point.
The returned `StateSubscription<T>` exposes that snapshot as `initialSnapshot`.
This prevents a change from slipping between reading the current value and registering the observer.
Multiple callers can subscribe concurrently.
If `subscribe` fails before its linearization point, the caller receives no subscription and no observer callback starts.

The source must deliver every observation published after the subscription's linearization point while the subscription remains open.
An update can reach the observer before `subscribe` returns.
Callbacks can run on any thread, but callbacks for one subscription run in strictly increasing revision order without overlap or re-entry.

An observer must return normally.
If an observer throws, the exception can escape on the delivery thread and the subscription state is then unspecified.
The source owns its state and subscription resources.
The subscriber owns the returned handle.

`StateSubscription.close()` is thread-safe and idempotent.
After `close` returns, a conforming source starts no new callback for that subscription, although a callback already in progress may finish.
A notification whose delivery races `close` may be delivered or suppressed.
Concurrent close callers wait for the one source close action to finish.
If that action fails, every close caller observes the same failure and no successful-closure guarantee is made.

## Use in a screen

Import `dev.s7a.strata.state.map` for `StateSource<T>.map(transform: (T) -> R): StateSource<R>`.
The resulting read-only projection is lazy, accepts nullable values and can feed another projection.
Create it once beside the source, outside callbacks that Strata reevaluates.
Transforms must be deterministic, inexpensive and free of side effects and I/O.

A direct subscription to a projection transforms the initial snapshot and every later delivery.
Callbacks keep their upstream revision order even if they arrive before the initial snapshot returns.
Each result keeps its original revision even if two outputs compare equal.
If `close` races a transform, no new downstream callback can start after `close` succeeds.
A callback already in progress may finish.
If the initial transform fails, the projection releases the upstream subscription and reports cleanup failures as suppressed exceptions.
A later transform or observer failure violates the subscriber contract.

When a screen reads a source and its projections together, the runtime shares one upstream subscription.
It freezes the original inputs for the frame, computes each active projection once per changed committed input and compares outputs with `==`.
The mapper may need to run to detect equality.
An equal result stops the update from reaching downstream projections and controls.

Replacing a source or changing a parent declaration can still trigger another evaluation because the runtime cannot compare what callbacks capture.
It retains only current dependencies and the latest snapshots, releasing them on failure, replacement, final removal or close.

The [save button](../guides/screens-and-state.md) uses a projection of a background task's busy flag.
[Canvas](../guides/canvas.md) and [tiled images](../guides/tiled-images.md) apply the same [frame cutoff](../development/ui-sessions.md#local-and-external-state) to incoming images.
