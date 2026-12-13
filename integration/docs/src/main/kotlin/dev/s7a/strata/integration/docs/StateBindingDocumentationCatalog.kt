package dev.s7a.strata.integration.docs

/**
 * Curated action payload, state, selection, resource-source, and slot-binding types needed for consumer authoring.
 */
internal object StateBindingDocumentationCatalog {
    /**
     * One source-backed public type group rendered into the skill.
     *
     * @property typeName public type or object name.
     * @property sourceFile API source filename.
     * @property purpose ownership and selection guidance.
     * @property packageName public JVM and source package.
     */
    internal data class Entry(
        internal val typeName: String,
        internal val sourceFile: String,
        internal val purpose: String,
        internal val packageName: String = COMPONENT_PACKAGE,
    )

    /**
     * Exact consumer-facing type groups whose declarations are generated into the skill.
     */
    internal val entries: List<Entry> =
        listOf(
            Entry("StateSource", "StateSource.kt", "Read-only external revision source. Pass directly to supported component arguments; retain pure map projections for derived presentation.", "dev.s7a.strata.state"),
            Entry("StateSnapshot", "StateSnapshot.kt", "Atomic revision/value pair for source publishers and ordinary subscribers; extracting its value into a literal does not establish UI observation.", "dev.s7a.strata.state"),
            Entry("StateRevision", "StateRevision.kt", "Source-owned monotonically increasing revision, independent of value equality.", "dev.s7a.strata.state"),
            Entry("StateSubscription", "StateSubscription.kt", "Atomic initial snapshot and idempotent subscription close; ordinary mapped subscriptions preserve all revisions.", "dev.s7a.strata.state"),
            Entry(
                "ListLoadRequest",
                "ListLoadRequest.kt",
                "Immutable positive row demand delivered to leading and trailing virtual-list load handlers.",
                "dev.s7a.strata.action",
            ),
            Entry("CheckboxState", "CheckboxState.kt", "Caller-owned boolean value and owner-thread observation."),
            Entry("CycleButtonState", "CycleButtonState.kt", "Caller-owned unique options and wraparound selection. Use createOrNull for dynamic lists and trySetValue for a possibly stale choice."),
            Entry("SliderState", "SliderState.kt", "Caller-owned finite range, optional steps, normalized fraction, and observation."),
            Entry("TextFieldState", "TextFieldState.kt", "Caller-owned bounded string value and observation."),
            Entry("TextAreaState", "TextAreaState.kt", "Caller-owned canonical LF text with a UTF-16 length limit and a stable owned vertical ScrollState. Immutable descriptions can be reused after detachment; simultaneous attachment with the same state throws IllegalStateException."),
            Entry("TextAreaViewport", "TextAreaViewport.kt", "Typed outer editor viewport from a positive width and visible line count, or an explicit positive IntSize."),
            Entry("TextInputAppearance", "TextInputAppearance.kt", "Default profile frame or immutable custom normal/focused/disabled nine-slice images with caret and composition underline colors. Retain the appearance outside reevaluation; appearance-only replacement repaints without resetting editing or remeasuring."),
            Entry("TextLayout", "TextLayout.kt", "Single-line compatibility or structural multiline wrapping, line limits, overflow, and spacing.", "dev.s7a.strata.text"),
            Entry("TextWrap", "TextWrap.kt", "No soft wrapping, breakable-whitespace preference with scalar fallback, or scalar wrapping.", "dev.s7a.strata.text"),
            Entry("TextOverflow", "TextOverflow.kt", "Clip overflowing display text or append a fitting ellipsis without changing full semantics.", "dev.s7a.strata.text"),
            Entry("ScrollState", "ScrollState.kt", "Shared scroll metrics, mutation, observation, and geometry updates linking a viewport to optional controls."),
            Entry("VirtualListState", "VirtualListState.kt", "Virtual list navigation by index or stable key with its linked scroll state."),
            Entry("SelectionListState", "SelectionListState.kt", "Caller-owned stable-key selection layered over virtual-list navigation."),
            Entry("TabSelectionIndicator", "TabSelectionIndicator.kt", "Reusable selected-state presentation, including underline and one-root custom content."),
            Entry("ImageSource", "ImageSource.kt", "Detached pixels or a resource-pack-resolved image identifier."),
            Entry("CanvasSource", "CanvasSource.kt", "Externally owned image or native-output source. Create CPU inputs with `canvasSource(image)` or `canvasSource(frames)`; each canvas attachment owns only its binding and never closes the source."),
            Entry("PanZoomFit", "PanZoomFit.kt", "Contain or cover policy defining the base scale represented by zoom one."),
            Entry("PanZoomMetrics", "PanZoomMetrics.kt", "Immutable current center, zoom, resolved scale, viewport, content bounds, and fit snapshot."),
            Entry("PanZoomState", "PanZoomState.kt", "Caller-owned owner-thread transform with bounded pan, anchored zoom, coordinate conversion, and independent viewport geometry."),
            Entry("TiledImageCachePolicy", "TiledImageCachePolicy.kt", "Positive per-attachment tile-entry and byte limits plus bounded overscan."),
            Entry("TiledImageLevel", "TiledImageLevel.kt", "Immutable tile pixel extent and content-unit scale for one source resolution level."),
            Entry("TiledImageSource", "TiledImageSource.kt", "Externally owned source generation with immutable bounds, levels, and independently revisioned tile histories."),
            Entry("TiledImageTile", "TiledImageTile.kt", "Empty or immutable ready presentation state for one tile revision."),
            Entry("TiledImageTileId", "TiledImageTileId.kt", "Signed row and column identity within one source-owned resolution level."),
            Entry("PlayerSkinSource", "PlayerSkinSource.kt", "Detached pixels, current player, player name, or UUID resolved by the installed runtime."),
            Entry("SlotBinding", "SlotBinding.kt", "Immutable logical inventory locator retained without a Minecraft type."),
            Entry("Slots", "Slots.kt", "Validated factories for player inventory, logical container storage, and raw active-menu indices."),
        )

    private const val COMPONENT_PACKAGE = "dev.s7a.strata.component"
}
