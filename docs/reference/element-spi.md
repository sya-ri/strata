# Element SPI

The public `api` module lets you compose existing controls or define a primitive with its own retained node.
`runtime:core` manages the node's [lifetime](#ownership-and-lifetime) and [reconciliation](#keys-and-reconciliation).
The [external primitive](#minimal-external-primitive) shows how a node participates in [measurement](#measure-and-layout), [painting and input](#paint-input-and-semantics).

## Two extension levels

If existing controls already provide the measurement, painting, input and semantics you need, combine them in a Kotlin function or `UiScope` extension.
Validate the arguments and emit one root.
An industrial Mod's `energyGauge` or one server's `socialEntry` can be as specific as the application needs.
Strata's generality review applies only to standard built-ins.

When composition cannot express the behavior, define an immutable `Element`, a singleton `ElementType` for that kind and a `Node` implementing the capabilities it needs.
Emit the description with `UiScope.element` inside a screen definition.
External primitives follow the same retention and cleanup rules as built-ins without registration, annotations, generated adapters or a change to core dispatch.

The `integration:api` module compiles both approaches outside Strata's implementation packages.
Its `energyGauge` combines public layout and drawing modifiers.
`ExternalElement` and `ExternalNode` exercise custom measurement, paint, pointer input, semantics, invalidation, reconciliation and lifecycle through the published SPI.

## Ownership and lifetime

An element is a short-lived immutable description.
Copy every mutable child collection in the constructor and keep the values needed to create or update a node.
The tree claims a fresh node immediately after the `ElementType` creation hook returns, while the subtree is still detached.
A node remains bound to that owner through detach and dispose, and disposal retires it permanently.
A creation hook must never return an active or retired node.
Constructors should only initialize ordinary data.
Acquire external resources in `LifecycleNode.attach`, release the attachment in `detach`, and permanently release owned resources in `dispose`.

A path from the root to a leaf may contain at most 256 elements and modifier entries in total.
The same budget applies across overlays and dynamically attached children.
`UiTree.update` rejects excess depth, cycles and duplicate sibling keys before reconciliation.
Screen sessions retain the last admitted root for a structurally invalid update and start with an inert spacer when the first description is invalid.
A structurally invalid dynamic child set contributes no children until its owner supplies a valid set.
These checks cannot protect a consumer callback that recurses before returning its descriptions.

Cleanup marks the entire subtree before the first callback, so invalidation from detach or dispose is rejected.
Subscription callbacks should check the protected `acceptsObservedChanges` flag before updating a retained node.
It becomes false before cancellation can publish to a sibling awaiting disposal.
Release subscriptions during cleanup even when delivery has stopped.

Attachment starts at the parent.
Cleanup starts with descendants and visits later siblings first.
The tree attempts detach at most once after an attach attempt and disposes every claimed node, even one it never reached during attachment.
Cleanup continues after failures and preserves the first failure while suppressing later distinct failures.

A session's transient detach retains its tree and does not call `LifecycleNode.detach`.
Implement `SessionAttachmentNode` when a retained node must suspend observations or native bindings while that session is detached.
New nodes acquire initial resources in `LifecycleNode.attach`, including entries inserted by ordinary reconciliation.
The session invokes `sessionAttached` on initial attachment or reattachment.
Ordinary reconciliation does not trigger it.
This callback resumes suspended resources and leaves an already active binding unchanged.
`sessionDetached` clears owned binding references before cleanup, and reattachment creates a new binding without replacing the node.
Externally supplied sources remain application-owned.
See [UI sessions](../development/ui-sessions.md) for ordering, failure, and retained-tree behavior.

## Stable element tokens

Create one `ElementType` instance per logical primitive kind and retain that instance as a singleton.
The runtime compares tokens by reference.
Two `ElementType` instances identify different kinds even if they name the same element and node classes.
The token validates local properties, creates nodes, updates them from the previous and current properties and checks both class tokens at the runtime boundary.

## Description and dirty phases

The element description must validate its own properties through its `ElementType`.
The tree validates every description and rejects duplicate keyed direct siblings before changing retained nodes.
A property update receives the previous and current descriptions and returns a `DirtyMask` containing only affected phases.
Node-local state changes use the protected invalidation method.
Measurement invalidation reaches ancestors, but does not directly dirty descendants.
Structural changes dirty the affected ancestor pipeline.

A measurement change also invalidates local layout, paint and semantics.
A layout change invalidates local layout, paint and semantics without requiring a new measurement.
Ancestor traversal reaches that node only while it is currently placed.
Layout invalidation does not dirty descendants.
Paint and semantics invalidation affect only their respective local caches.

New nodes begin dirty in every phase.
A clean measurement with equal constraints reuses its size.
A clean paint reuses node-local commands and combines them with the node's current accumulated bounds.
The parent paints before children in declared order.

`FrameCutoffNode` supports external observations without performing retained work from source callbacks.
Any-thread callbacks enqueue only their newest pending revision.
The session captures all participating nodes and declared bindings before committing any captured observation or rebuilding content, so a callback arriving during commit belongs to the next frame.
Timed and untimed frames both apply the cutoff independently of `FrameTimeNode` animation callbacks.
Commit may invalidate only the derived phases affected by the accepted immutable observation.
Canvas uses this capability for CPU frames and keeps its explicit destination size when the source image's dimensions change.

## Measure and layout

`MeasureNode.measure` must return a non-negative `IntSize` inside the supplied `Constraints`.
A clean equal-constraint pass may reuse the retained size without invoking the callback.
A `MeasureScope` exposes only direct children, and each direct child may be measured once per parent pass.
If a node measures a child it must also implement `LayoutNode`.

Use measure, layout, paint and semantics scopes only on the owning `UiTree` thread during the callback.
After the callback returns or throws, the scope expires.
Late or wrong-thread access fails before it can mutate retained state.

`LayoutNode.layout` receives the node's measured size and the measured size of each direct child.
A clean pass may reuse retained placements without invoking the callback.
Each measured child may be placed once using `placeChild`.
Children that were not measured or were not placed are excluded from layout, paint, input, and semantics for that pass.

Placement offsets are integer coordinates.
Accumulated bounds saturate at the integer limits, preserving the non-negative viewport when a full span cannot fit.
A composed transform with an unrepresentable scale or origin collapses until the next valid placement.
Ordinary image crops retain integer coordinates when sampling precision would round an edge outside the source.
Fractional transforms and tile layers round sampling regions inward, omitting a region if no representable extent remains.
A drawing destination that loses its extent at output precision is omitted, and a collapsed clip remains empty until its matching pop.

`ChildTransformNode.childTransform(index)` may supply a finite positive uniform `ChildTransform` for each placed direct child.
The runtime scales child-local coordinates, then adds the transform offset and child's ordinary integer placement, so the mapping is `placement + offset + childLocal * scale`.
`ChildTransform.Identity` retains ordinary placement behavior, and nested child transforms compose through the effective descendant subtree without transforming the providing node's own local paint.
When continuous transformed geometry crosses an `IntRect` boundary, each nonempty rectangle is projected outward by flooring its left and top edges and ceiling its right and bottom edges.
Accumulated node bounds, semantics and focus geometry, and root-overlay anchors all use that enclosing rectangle.
Computing the rounded origin and size separately could give different edges.
Drawing clips retain fractional transformed edges until the backend tests final physical pixel centers.
Rounding a clip outward at logical density would allow descendants to overwrite adjacent regions at higher output densities.
Portable paint destinations retain fractional geometry where their draw-command contract supports it.

Both scopes expose `childParentData(index, key)` for direct children.
A stable `ParentDataKey<D>` identifies a `ParentDataModifierNode<D>` provider.
The [Modifier SPI](modifier-spi.md#parent-data) defines lookup, invalidation, typing and failure rules.

## Paint, input, and semantics

`PaintNode.paint` emits a complete local display list through `PaintScope`.
A clean paint pass reuses that immutable list and maps it through the current accumulated tree transform.
`OverlayPaintNode.paintOverlay` emits a separately cached local display list after all effective descendants.
`ClipChildrenNode` inserts balanced exact tree-coordinate clip commands around effective descendant drawing without clipping the node's own regular or overlay commands.
The runtime returns `DrawCommand` values in regular-paint, clipped-descendant, and overlay-paint order.

A custom backend with an exhaustive `DrawCommand` visitor must implement `SampledImage` and `PushFractionalClip` or reject unsupported commands before drawing.
`PushFractionalClip` intersects with integer and fractional outer clips and must keep its fractional edges.
Both clip variants use the same `PopClip` stack discipline.
The fractional geometry, final-density sampling, tint multiplication, and alpha cutoff of `SampledImage` are distinct from the unchanged integer `BlitImage` contract.
A backend compiled for fewer variants can fail on a new command.
Even ordinary `Text` calls can emit `SampledImage` through the resource-font profile.
See [Source compatibility](#source-compatibility) for the corresponding `UiText.WithFont` visitor contract.

Portable primitive nodes emit only platform-neutral fill and image commands.
An opt-in version adapter can pass an immutable opaque `PlatformDrawCommand` through `PaintScope.drawPlatform`.
Core maps the declared bounds and preserves the payload, clip and draw order for the matching adapter.
An exact integer translation preserves the payload by reference.
For fractional placement or scale, core asks `PlatformDrawCommand.transformed` for an immutable backend-owned snapshot carrying the exact transformed edges, and places that result inside enclosing integer bounds.
The default returns null, leaving only that payload transparent.
Native Canvas requests can use a transformed destination with integral edges and allocate their target for the final logical extent.

A node can narrow its own hit area through `PointerHitTestNode.acceptsPointer`.
Hover, pointer focus, gestures and uncaptured events respect that area independently of child clipping and existing captures.
Inventory nodes use the centered slot area and decline native pointer hits on scaled or fractionally translated placements.
Web text and editors implement this contract using native CSS geometry without replacing their DOM identity.

The Minecraft presenter intersects fractional clips at physical pixel centers.
For opaque payloads it uses the exact integer scissor when available and otherwise keeps only complete logical cells inside the clip.
An empty intersection omits that layer without disturbing surrounding commands.
`RootOverlayPaintNode` receives the node's outward-projected root-coordinate `anchorBounds`, but every command it emits is already in root coordinates and is not scaled or translated again by the node's accumulated child transform.
Nodes without `ClipChildrenNode` preserve valid local and descendant paint overflow.

`SemanticsNode` emits a complete payload through `SemanticsScope`, keeping `UiText` unresolved.
A session frame can add detached `SemanticsOwner` metadata to each entry.
It records a stable tree-local identity, focus eligibility and focus, clipped visible bounds and native presentation insertion positions.
The metadata contains values only and survives frame retention without retaining live nodes or callbacks.
Native adapters synchronize focus with `focusSemantics`, which ignores stale, hidden and nonaccepting owners without activating them.
Direct `UiTree.semantics()` calls return payloads without owner metadata.

`SemanticsEntry` equality and logical copies cover bounds and payload only.
Adapters read native ownership separately.
The runtime-owned `SemanticsEntry` values combine cached local payloads with current accumulated bounds in parent-before-child and local emission order.
A clean semantics pass reuses each retained node's immutable local payload snapshot and combines it with current accumulated bounds.
A dirty bit is cleared before each callback, so node-local invalidation during the callback remains pending for the next pass.

Pointer dispatch happens after layout.
The tree tests exact transformed half-open node bounds and visits reverse paint order, so the deepest and latest-painted node receives the event first.
A delivered pointer position is inverse-mapped through the node's latest accumulated transform and floored on each axis to produce its local logical `IntOffset`.
A drag keeps its tree-coordinate position while the runtime divides its displacement by the receiving node's accumulated scale.
Scroll displacement stays in adapter-normalized wheel units.
Captured positions saturate at the nearest representable integer coordinate and inverse-scaled drag and pan deltas saturate at the largest finite magnitude.

A child can receive an event outside its parent's bounds unless that parent implements `ClipChildrenNode`.
The marker skips the clipped effective descendant subtree for pointer hit testing and hover while retaining ordinary hit testing for the clipping node itself.
An ignored result continues dispatch and a consumed result stops it.
Positive scroll `deltaX` requests motion toward increasing logical x, and positive `deltaY` requests motion toward increasing logical y.
Adapters normalize native signs and units into this finite logical displacement.

`PointerCaptureNode` adds capture to ordinary pointer input without changing `PointerEvent` or `InputResult`.
If capture is free, consuming a press records the node and starting button, then calls `onPointerCaptureAcquired(button)`.
Start gesture state in that callback because another handler or button cannot take over existing capture.
Subsequent Move and matching Drag/Release events go exclusively to that owner, including outside its bounds and ancestor clips.
Coordinates use the latest committed local logical layout without clamping, and an ignored captured callback does not fall through to another control.
Hover, other buttons, and scroll still follow actual hit testing.

A matching release clears capture before the callback.
Removal, replacement, unplacement, session detach, input reset, close or failure clears capture before a single cancellation callback and before disposal.
If acquisition confirmation fails, terminal tree cleanup follows the same cancellation-before-disposal order exactly once.
Cleanup continues if cancellation throws, preserving the primary failure and suppressing independent cleanup failures.
An application or third-party primitive can implement this capability directly or compose [`onCapturedPointerEvent`](../guides/modifiers.md#pointer-input-and-capture).

`DragScrollNode` opts a viewport into deferred tap recognition, vertical content dragging, and kinetic scrolling.
Its `dragScrollOptions` supplies the immutable `ScrollState.dragScroll` policy.
A disabled viewport neither defers presses nor intercepts content drags.
The runtime tracks one pending item until release or drag recognition and cancels the pending tap if the item disappears.
A drag never replays the item's press.
`scrollByDrag` receives viewport-local offset displacement and returns the finite displacement actually consumed, allowing motion to stop at a content boundary.

The runtime compares `dragScrollIdentity` by reference.
Switching a retained viewport to a different navigation state cancels pending taps, drags and momentum.
The same cancellation applies when the viewport is laid out with zero width or height.
Remaining primary drags and the release from a cancelled scroll cannot reach the replacement content.
A fresh primary press starts a new gesture even if the original release was lost.

Exclusive `PointerCaptureNode` descendants retain their direct input protocol.
`HorizontalDragNode` descendants defer their press and capture only when horizontal motion wins.
Explicitly timed kinetic frames run at the session's input boundary before its frame cutoff, preserving ordinary action and row-loading ownership.

## Keys and reconciliation

Keys are scoped to one direct-sibling list.
Two keyed direct siblings with equal values are invalid even when their element types differ.
A keyed description matches only a retained child with the same parent, equal key value, and the same `ElementType` token.
It may move to another index under that parent.
Positional descriptions match only the same absolute sibling index and token.
A keyed/positional change, token change, or parent change replaces the node.

A keyed move within the same parent or a property-only update reuses the node without another attach or detach.
The same key under a new parent creates a new node.
The root follows the same identity and token rules.

## Modifiers

An element may carry an immutable ordered `Modifier` chain.
Each description creates an active `ModifierNode`, and no modifier property is flattened into the component node.
Modifiers form virtual pipeline ancestry without changing logical component children or keyed component identity.
The default modifier node measures its one virtual child with unchanged constraints and places that child at its origin.
Typed parent-data providers remain active modifier capabilities and are read only by the parent scope that consumes them.
See [Modifiers](../reference/modifier-spi.md) for reconciliation, lifecycle, failure behavior, and the third-party extension contract.

## Source compatibility

`UiText` and `DrawCommand` are sealed hierarchies whose exhaustive visitors must handle every current variant, including `UiText.WithFont` and `DrawCommand.SampledImage`.
Adding a variant requires a corresponding branch before recompilation, and a previously compiled visitor can throw when it receives an unknown case even when older constructors, methods, and component overloads remain available.

Text visitors should traverse `WithFont.text` and preserve its inherited font selection, with inner selections taking precedence.
Custom rendering backends must implement fractional `SampledImage` behavior or reject unsupported commands before producing output.
Treating a sampled image as an integer `BlitImage` or silently skipping it changes the image.
The default Fabric resource-font profile can emit sampled images for ordinary existing `Text(...)` calls, so this requirement is not limited to explicitly selected fonts.
Update custom visitors and keep all Strata artifacts on the same version.
The supplied Fabric and headless backends handle both cases.

## Exceptions and threads

The complete new description is validated before reconciliation.
A validation, duplicate-key, or local validation-hook failure leaves an active tree so a corrected description can be retried.
Once mutation or pipeline work begins, an exception escaping creation, update, lifecycle, measurement, layout, paint, input or semantics poisons the tree.
The runtime clears retained ownership, attempts cleanup and rethrows the original failure.
It cannot restore the previous tree.
An exception caught inside a callback does not reach `UiTree` and does not change its state.
Operational methods reject poisoned and closed trees.
`close` becomes `Closed` before callbacks, remains closed after cleanup failure, attempts all descendant-first cleanup, and rethrows the first cleanup failure with later distinct failures suppressed.

Every public `UiTree` operation and every node invalidation runs on the owning `UiTree` thread.
A wrong-thread call fails on the calling thread before it mutates the tree.
It poisons the tree only when an active callback propagates that failure to `UiTree`.
The tree rejects calls that re-enter an operation from an element hook, pipeline callback or lifecycle callback.
The outer operation then follows its usual failure rules.

## Minimal external primitive

[`ExternalElement`](../../integration/api/src/test/kotlin/dev/s7a/strata/integration/external/ExternalElement.kt) declares a stable `TYPE` that maps a size change to `DirtyPhase.Measure`, a color change to `DirtyPhase.Paint` and a label change to `DirtyPhase.Semantics`.
The [integration test](../../integration/api/src/test/kotlin/dev/s7a/strata/integration/external/ExternalPrimitiveIntegrationTest.kt) measures a 4 by 4 root with a 2 by 4 child, checks a primary press at `(1, 1)` and reads both unresolved labels.
Changing the root color repaints it without another attach or detach.

An application can emit the element directly inside `UiDefinition { element(external) }` alongside standard components.
The runtime evaluates that callback synchronously under its installed profile, and the callback scope cannot be used for later or cross-thread emission.
A managed session retains its last admitted root on invalid cardinality, or starts with a spacer when no root has been admitted.
Direct construction with `evaluateComponentTree` rejects zero or multiple roots before retained-tree creation.
Unrelated callback failures propagate unchanged.

Low-level SPI tests can opt into the privileged `evaluateComponentTree` bridge, install its result in a `UiTree` and call `measure` with constraints.
Nodes implementing `ConstrainedChildrenNode` materialize their direct children after the parent and active modifiers resolve their measurement constraints, before any child is measured.
They follow the same validation, keyed reconciliation, attachment and failure contracts as ordinary `DynamicChildrenNode` children.
Ordinary dynamic children materialize before measurement.
Declaration-only projection uses the unconstrained callback.
After measurement, call `layout` before consuming `paint`, `dispatchPointer` or `semantics` output at the platform boundary.
