# Retained components

A custom `Element` and `Node` are useful when ordinary composition cannot express a component's measurement, drawing, input or lifetime.
For a CPU image or a native renderer, check the standard `Canvas` source first.
Use the public signatures from the project's Strata version and the [Element SPI](https://github.com/sya-ri/strata/blob/master/docs/reference/element-spi.md) and [Modifier SPI](https://github.com/sya-ri/strata/blob/master/docs/reference/modifier-spi.md) contracts.

## Description and node

Keep an immutable `Element` description and one stable singleton `ElementType` for each logical primitive kind.
Emit the description through `UiScope.element`; create a fresh `Node` in the token's creation hook and update the retained node in its previous/current hook.
No central registry or runtime implementation imports are needed.
Copy caller-owned mutable collections into the description; do not let later mutation change an already accepted frame.
Expose presentation values, stable keys, a root modifier, and typed events rather than an entire application controller.

Use `MeasureNode`, `PaintNode`, input, semantics, and lifecycle capabilities only when the primitive owns those behaviors.
`MeasureNode.measure` returns a non-negative size constrained by the supplied `Constraints`.
A node that measures children must also lay them out; each direct child is measured and placed at most once per pass.
`PaintNode.paint` emits the complete local display list through `PaintScope`; drawing uses local coordinates and the runtime applies accumulated translation, scaling, and clips.
Do not retain callback scopes or issue platform rendering calls from portable paint code.

## Retention and updates

Return a `DirtyMask` for the work a property change requires.
A width change affects measurement. A color change can repaint the existing node without remeasuring it.
If the accessible value also changes, invalidate semantics.
For input that changes state inside the node, use protected invalidation on the owning UI thread.

For a long waveform, limit work to the visible samples when you can preserve the required detail.
If you cache derived data, specify its key, invalidation rule, bound and lifetime.

External notifications can arrive on any thread.
Enqueue revisions and let the UI owner update the node and schedule drawing.
Follow the session cutoff rules for observations owned by the primitive.
Acquire resources on attachment and release them on detach or disposal, as appropriate.
Leave externally supplied sources with their caller.

Start a captured gesture only after capture succeeds and handle cancellation.
Support keyboard input and supply unresolved semantics for interactive content.

## Verify the contract

Compile the component with `strata-api` as its only Strata dependency.
The [external primitive fixture](https://github.com/sya-ri/strata/blob/master/integration/api/src/test/kotlin/dev/s7a/strata/integration/external/ExternalElement.kt) and its [node](https://github.com/sya-ri/strata/blob/master/integration/api/src/test/kotlin/dev/s7a/strata/integration/external/ExternalNode.kt) show the public hooks.

- For a reusable component, exercise two independent compositions.
- Test constrained and zero-size measurement, clips, scaling, local input coordinates and semantics.
- Check that equal properties reuse the node. Then change a property, replace the node, detach and reattach it, and verify final cleanup.

Keep runtime instrumentation in a separate test harness.
