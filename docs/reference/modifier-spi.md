# Modifier SPI

A modifier extension attaches behavior to an `Element` through an immutable description and a retained node.
Changing the chain can replace modifier nodes and alter the order in which the runtime visits them.
The component node, its logical parent, children and key stay the same.

The [responsive panel](../guides/layout.md#center-a-responsive-panel) implements custom sizing and clipping.
For a value that belongs to the parent layout, such as weight or alignment, use [parent data](#parent-data).
The [modifier guide](../guides/modifiers.md) covers built-in behavior and the [API reference](https://strata.s7a.dev/api/) lists the declarations.

## Event ownership

UI callbacks use the owning `UiSession` as their receiver while preserving their event parameters and result.
A custom event node obtains that receiver from protected `Node.uiSession` at delivery time and passes it when invoking its handler.
The runtime supplies the session through `bindRuntime` and releases it after disposal.
The `UiScope` expires when the declaration returns, before the event handler runs.
Reusing a modifier description across two trees creates separate event ownership, even when both nodes carry the same callback value.
Closing or switching from an event takes effect after its delivery boundary, and terminal notifications cannot reopen the session.

## Composition and identity

`Modifier` is an interface whose companion object is the empty chain and the starting receiver for modifier extensions.
Use `Modifier.size(...)` to start a chain and `Modifier` alone when no behavior is needed.
Implementations expose a stable read-only ordered snapshot through the runtime bridge and compare by that sequence, including empty-chain equality.
A custom extension uses `ModifierElement` and `ModifierNodeType` without a separate factory overload or registration for the companion receiver.

The first description is the outermost retained node.
The last description is nearest the component.
Modifier positions reconcile by their referential `ModifierNodeType` token.
The runtime updates and reuses the node when its position and token match.
Adding, removing, or reordering descriptions may replace modifier nodes, but never recreates the component node or changes its logical parent and subtree.
Component keys therefore continue to identify the component across modifier edits.

Modifier lifecycle is independent from component lifecycle.
Initial attachment visits modifiers outermost to innermost and then the component.
Live reconciliation cleans removed modifier nodes from innermost to outermost.
Only after the complete incoming tree reconciles successfully does attachment visit new modifier nodes from outermost to innermost.
Removed and replacement lifecycle resources therefore do not overlap.
Final cleanup visits the component subtree and component first, then modifiers from innermost to outermost.

## Parent data

Parent data lets an active modifier provide typed layout metadata to the logical parent that consumes it.
A provider implements `ParentDataModifierNode<D>` with one referential `ParentDataKey<D>` and returns an immutable value of that key's runtime type.
Keys with the same value class remain distinct when they are different key instances.
Changing a provider key or value invalidates measurement, while an equal update may leave the phase clean.

`MeasureScope` and `LayoutScope` expose `childParentData(index, key)` for a direct child.
The runtime scans only that child's consecutive modifier chain from outermost to innermost and stops before the component node.
The innermost provider with the exact key instance wins.
The selected provider is read only after the complete chain has been scanned, so a shadowed outer provider is never invoked.
The component node, its logical children, and their modifier chains are outside the lookup.

A lookup does not measure or place the child.
It follows the enclosing callback scope's owner-thread and lifetime restrictions.
An invalid child index fails before reading a provider.
A selected provider's failure escapes unchanged through the current measure or layout operation.
A value outside the key's runtime type fails with `IllegalArgumentException` at the erased runtime boundary.
Both failures follow the tree's pipeline failure rules.

## Extension guide

An extension defines an immutable `ModifierElement` value and one stable `ModifierNodeType` token.
The token validates descriptions, creates detached `ModifierNode` instances, and updates retained nodes with a `DirtyMask`.
Each creation hook must return a fresh node that has never belonged to a runtime.
The node may implement the phase capability interfaces it owns.
The inherited measure and layout behavior exposes exactly one virtual child, measures it with unchanged constraints, and places it at the origin.
An override may intentionally omit measurement or placement, excluding the component subtree while retaining the modifier's own output.

A node that implements `ChildTransformNode` can return one `ChildTransform` for each placed direct child.
The runtime scales child-local coordinates, then adds the transform offset and child's ordinary integer placement, mapping them as `placement + offset + local * scale`.
Its scale must be finite and positive and its `DoubleOffset` must be finite, while `ChildTransform.Identity` preserves ordinary placement behavior.
Nested child transforms compose through the effective subtree without transforming the providing node's own paint.

Modifier validation runs through the complete incoming `Element` tree before component or modifier mutation.
An invalid description is recoverable and leaves the previous tree available for a valid retry.
Creation, update, lifecycle, and pipeline failures poison the tree.
The original failure identity is preserved while cleanup continues in deterministic order.
Cleanup failures are suppressed on the primary failure and every owned node is attempted once.

Paint visits the outer modifier, the inner modifier and the component in parent-before-child order.
Pointer dispatch visits the component after its logical descendants, then bubbles through inner and outer modifiers.

A pointer handler for specific buttons can implement `PointerButtonFilterNode` and override `acceptsPointerPress` or `acceptsPointerRelease`.
Return false for a button the node will ignore, so an underlying scroll viewport or slider can recognize the gesture.
The runtime can repeat these tests before dispatch, so read the current filter without changing state.
An existing capture still receives its matching release.
Changing primary press or release eligibility during a pending tap or a slider handoff cancels replay, even if the modifier retains its identity.

Hover visits every placed observer, starting with the deepest and latest-painted.
Consuming a move leaves enter and exit notifications intact for overlapping observers.
Within this traversal the runtime SPI `TooltipHoverNode` opts into a single tooltip target per tree.
The first matching target receives true.
Other tooltip anchors receive false on the same move or drag, even while the first target waits for its delay.
Ordinary hover observers and unrelated root overlays keep their own hit and visibility rules.

Keyboard and text input visit only the focused logical component and its effective modifier ancestry.
Semantics follow effective parent-before-child order and remain unresolved until an adapter consumes them.

For pointer capture, a component or modifier node implements `PointerCaptureNode : PointerInputNode`.
Start the gesture in `onPointerCaptureAcquired(button)` and clear it in `onPointerCaptureCancelled(button)`.
The same capture protocol works for custom and built-in nodes without component registration.
Session detachment and platform input reset cancel capture, even though detachment keeps the nodes and skips their lifecycle detach hooks.

The input pipeline clears its reference before invoking the cancellation callback.
If the callback throws, hover, focus and lifecycle cleanup still run under the usual primary-failure and suppression rules.

The third-party integration test suite checks both custom nodes and built-in modifiers against these rules.

## Display-only root content

`RootOverlayModifierElement.content` declares one independently retained root associated with an active modifier.
The engine validates it with the incoming description, reconciles it by ordinary type and key rules, and owns its attachment, source cutoff, state observation, and terminal cleanup in the same session.
The overlay leaves the target's size unchanged.
The modifier's measure and layout scopes still expose exactly one virtual child.

The corresponding modifier node implements `RootOverlayContentNode` and invalidates layout when `overlayVisible` changes.
A visible root is measured with viewport maxima, placed four pixels below the transformed anchor or above it when needed, clamped to the viewport, and painted after ordinary screen content outside ancestor clips.
The viewport and content's own clips still apply.
The content does not inherit the anchor's scale and never participates in input or focus traversal.
Hidden roots stay attached and observe state while skipping measurement and painting.
Removing the modifier cleans its content before the modifier itself, preserving ordinary primary-failure and cleanup-once rules.

Native `PlatformDrawCommand` implementations with interactive widgets must implement `withoutInput()` to return a detached display-only presentation.
Drawing-only payloads can use its default implementation.
Root-content painting applies this policy to every native command, including nested root overlays.
A remote declaration snapshot exposes the auxiliary root separately from logical children.
An unsupported projection capability causes an explicit failure.

## Related contracts

[Element SPI](../reference/element-spi.md) defines the shared node and pipeline obligations.
[UI sessions](../development/ui-sessions.md) explains how session attachment and input reset differ from terminal node cleanup.
