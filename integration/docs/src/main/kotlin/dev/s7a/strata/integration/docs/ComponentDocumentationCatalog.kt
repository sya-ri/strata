package dev.s7a.strata.integration.docs

/**
 * Keeps the comparison table, component examples and authoring skill in sync.
 */
internal object ComponentDocumentationCatalog {
    /**
     * [purpose] is the short table entry. The other fields accompany the example and the API signatures.
     */
    internal class Entry(
        internal val purpose: String,
        internal val summary: String,
        internal val modifierGuidance: String,
        internal val parentScopeGuidance: String,
    )

    /**
     * Every component in the public API inventory needs all four descriptions.
     */
    @Suppress("CyclomaticComplexMethod")
    internal operator fun get(component: DocumentedComponent): Entry =
        when (component) {
            DocumentedComponent.Observe -> observe
            DocumentedComponent.Row -> row
            DocumentedComponent.FlowRow -> flowRow
            DocumentedComponent.Column -> column
            DocumentedComponent.Stack -> stack
            DocumentedComponent.Grid -> grid
            DocumentedComponent.Spacer -> spacer
            DocumentedComponent.Slot -> slot
            DocumentedComponent.Text -> text
            DocumentedComponent.TextField -> textField
            DocumentedComponent.TextArea -> textArea
            DocumentedComponent.Button -> button
            DocumentedComponent.Checkbox -> checkbox
            DocumentedComponent.CycleButton -> cycleButton
            DocumentedComponent.Slider -> slider
            DocumentedComponent.Tab -> tab
            DocumentedComponent.ScrollArea -> scrollArea
            DocumentedComponent.Scrollbar -> scrollbar
            DocumentedComponent.VirtualList -> virtualList
            DocumentedComponent.SelectionList -> selectionList
            DocumentedComponent.Image -> image
            DocumentedComponent.Canvas -> canvas
            DocumentedComponent.TiledImage -> tiledImage
            DocumentedComponent.PlayerHead -> playerHead
            DocumentedComponent.LoadingIndicator -> loadingIndicator
            DocumentedComponent.ProgressBar -> progressBar
        }

    private val observe =
        Entry(
            purpose = "Update part of a screen when one of its state sources changes.",
            summary = "`Observe` updates one region when any of up to 22 typed `StateSource` values change. Use it to add or remove a child or change its layout or style. Compatible nodes with stable keys survive an update.",
            modifierGuidance = "Observe is one child of its containing layout. Apply weight, alignment, sizing, and event modifiers to the region itself. Use an inner Row or Column for multiple children. A callback with zero or multiple roots leaves an empty region that still obeys incoming constraints.",
            parentScopeGuidance = "The callback runs on the execution owner and may emit zero or one root. Create editing and navigation state outside the callback so updates preserve it.",
        )

    private val row =
        Entry(
            purpose = "Place controls side by side on one line.",
            summary = "`Row` lays out its children from left to right. Set the gaps and vertical alignment for the whole row, then override alignment on individual children.",
            modifierGuidance = "Size, pad or paint the entire row with a modifier. Use `spacing` and `horizontalArrangement` to position children. Attach an input modifier to the row if the whole row should respond.",
            parentScopeGuidance = "Direct children can use `RowScope.align` for vertical alignment and `weight` to share the remaining width. The scope expires when the callback returns.",
        )

    private val flowRow =
        Entry(
            purpose = "Move controls onto a new line when they no longer fit.",
            summary = "FlowRow wraps an ordered sibling sequence at the available width and arranges each row independently.",
            modifierGuidance = "Use `fillMaxWidth()` to arrange rows across the available width; `horizontalSpacing` and `verticalSpacing` set gaps. `FlowRowScope.align` overrides one child's vertical alignment.",
            parentScopeGuidance = "`FlowRow` evaluates a callback-lifetime `FlowRowScope` and exposes only vertical alignment parent data. Wrapping preserves its direct children's retained identity and focus without synthetic Row parents. It has no weight, row-count limit, implicit clipping, or truncation; with unbounded width it produces one row.",
        )

    private val column =
        Entry(
            purpose = "Place controls one below another.",
            summary = "`Column` lays out its children from top to bottom. Set the gaps and horizontal alignment for the whole column, then override alignment on individual children.",
            modifierGuidance = "Apply sizing, padding, background and input modifiers to the column. Use `spacing` and `verticalArrangement` to position children.",
            parentScopeGuidance = "Direct children can use `ColumnScope.align` for horizontal alignment and `weight` to share the remaining height. The scope expires when the callback returns.",
        )

    private val stack =
        Entry(
            purpose = "Layer a label or icon over another element.",
            summary = "`Stack` places children in the same rectangle and draws them in declaration order. Align each overlay on both axes. For a single background behind a row of buttons, apply a background modifier to the row.",
            modifierGuidance = "Size the stack and give it a background with modifiers. Use `StackScope.align` to position an overlay at a corner or in the center.",
            parentScopeGuidance = "`StackScope.align` positions direct overlays, which paint in declaration order.",
        )

    private val grid =
        Entry(
            purpose = "Align repeated content in a fixed number of columns.",
            summary = "`Grid` fills a fixed number of columns one row at a time. The widest child sets each column's width and the tallest child sets each row's height. An incomplete final row needs no placeholders.",
            modifierGuidance = "Apply size, padding and paint to the grid. Set gaps independently for rows and columns, and use `GridScope.align` to position a child inside its cell.",
            parentScopeGuidance = "`GridScope.align` positions a direct child within its measured cell.",
        )

    private val spacer =
        Entry(
            purpose = "Leave a fixed or flexible gap.",
            summary = "A `Spacer` takes up space without drawing content of its own. It can separate groups, connect two milestones or fill the space left over in a row.",
            modifierGuidance = "Give a spacer a size or weight and add a background for a visible separator. For a uniform gap between all children, set the parent's spacing.",
            parentScopeGuidance = "A spacer has no children. Its modifiers determine how much room it takes.",
        )

    private val slot =
        Entry(
            purpose = "Show an inventory slot bound to a typed slot source.",
            summary = "A `Slot` uses Minecraft's 18 by 18 hit region and 24 by 24 back-item-front highlight order. A bound slot reads the current `ItemStack` and sends interactions through the active container menu.",
            modifierGuidance = "A native item needs a live binding and at least 18 by 18 pixels. Smaller or unavailable slots skip native drawing and input. `Slots.playerInventory(index)` selects player storage. `Slots.container(index)` addresses logical storage in a chest, ender chest, furnace or custom menu. Use `Slots.activeMenu(index)` for a raw menu index. The portable overload accepts custom content.",
            parentScopeGuidance = "`Slot` is a member extension on the active `UiScope`. Its optional callback emits at most one 16 by 16 content root, while its bound overload obtains the version platform implicitly and retains no public Minecraft type.",
        )

    private val text =
        Entry(
            purpose = "Display labels, messages, or wrapped read-only text.",
            summary = "Text renders Unicode literals and composed text from the selected resource pack. Use `TextLayout.Multiline` for hard breaks, wrapping, line limits, and overflow.",
            modifierGuidance = "Single-line text clips to its allocation and keeps its complete label. Use `TextLayout.Multiline` to wrap, limit lines or show an ellipsis. `UiText.withFont` selects fonts within composed labels, with inner selections taking precedence. Add `Modifier.tooltip` for a delayed explanation or a component preview; `decorated = false` displays only the content without the standard tooltip surface or inset.",
            parentScopeGuidance = "No children. Fixed and source-backed labels share font and geometry rules; source values commit at frame boundaries.",
        )

    private val textField =
        Entry(
            purpose = "Edit one line of text.",
            summary = "TextField uses the 200 by 20 Minecraft EditBox sprites with Unicode scalar editing and inline IME composition.",
            modifierGuidance = "A focused modifier can consume pointer, keyboard, committed-character, preedit or focus events before the editor handles them. The `font: ResourceId` overload uses the same font for drawing, cursor placement and horizontal scrolling.",
            parentScopeGuidance = "Keep caller-owned `TextFieldState` inside its execution owner with a positive UTF-16 maximum length. Editing uses scalars, not grapheme clusters. Preedit stays separate until committed; it does not reproduce Minecraft's native IME popup.",
        )

    private val textArea =
        Entry(
            purpose = "Edit multiline text inside a scrollable viewport.",
            summary = "TextArea supports note editing and message drafts with multiline scalar navigation, inline IME composition, and independent scrolling.",
            modifierGuidance = "Choose `TextAreaViewport.Size` or `Lines` for a preferred size. Minecraft uses a fixed 9-pixel logical line box with optional spacing and four-pixel frame insets. Editors may share committed text and scroll position while keeping separate cursors and compositions. Link a `Scrollbar(state.scrollState)` independently.",
            parentScopeGuidance = "One attached editor per owner-thread `TextAreaState`; reuse after detach is allowed. State stores LF text and a positive UTF-16 limit. `SemanticsRole.TextArea` and `Semantics.value` expose committed text; selection, clipboard, typed accessibility edit actions, and grapheme editing are unavailable.",
        )

    private val button =
        Entry(
            purpose = "Show an action and handle it with `onActivate`.",
            summary = "Button renders a label and enabled state. It owns no implicit focus or activation. In Strata, reusable input actions live in modifiers. An enabled Minecraft button uses its highlighted sprite for hover or focus supplied by a modifier such as `onActivate`.",
            modifierGuidance = "Give `onActivate` and the button the same enabled value. The Boolean overload omits the action when false. The source overload follows the committed value. Use `onPointerEvent`, `onPress`, `onRelease`, `onMove`, `onDrag`, `onScroll`, or `onHover` for pointer-specific behavior.",
            parentScopeGuidance = "The screen runtime installs its selected Minecraft profile only for the definition callback. Button has no child scope.",
        )

    private val checkbox =
        Entry(
            purpose = "Turn a setting on or off.",
            summary = "The caller supplies a Boolean state. `Checkbox` draws Minecraft's 20-pixel box and label, handles focused input and reports the checked state to accessibility tools.",
            modifierGuidance = "Use typed checked-change modifiers with caller-owned boolean state.",
            parentScopeGuidance = "No children. Retain `CheckboxState` inside its execution owner.",
        )

    private val cycleButton =
        Entry(
            purpose = "Cycle through a finite set of choices.",
            summary = "`CycleButton` displays one option at a time on a Minecraft button. Players can move forward or backward through the choices with a click, the mouse wheel or the keyboard.",
            modifierGuidance = "Use `onCycle(state)` for a handler tied to this option set. `CycleButtonState.createOrNull` returns null for an empty option set, duplicates or a missing initial choice.",
            parentScopeGuidance = "No children. Labels are snapshotted for the validated option set.",
        )

    private val slider =
        Entry(
            purpose = "Adjust a value within a bounded numeric range.",
            summary = "`Slider` maps the caller's finite numeric range to a Minecraft track and handle. Its state normalizes values and can round them to discrete steps.",
            modifierGuidance = "Use typed value-change modifiers with caller-owned range and step state.",
            parentScopeGuidance = "No children. `SliderState` owns normalization and quantization.",
        )

    private val tab =
        Entry(
            purpose = "Show which page is selected.",
            summary = "`Tab` draws a Minecraft button with external selection semantics. The caller supplies the selected state and can mark it with an underline or custom indicator. Add a modifier for focus and activation.",
            modifierGuidance = "Use `Underline` or `Custom` to mark the selected tab. Add `onActivate(enabled)` for the primary pointer button and for Enter or Space while focused. Use pointer modifiers for individual events.",
            parentScopeGuidance = "`Tab` is a top-level extension on the active `UiScope`. A custom selected indicator appears when it emits exactly one nested root. The application owns selection and event actions.",
        )

    private val scrollArea =
        Entry(
            purpose = "Scroll content that extends beyond its viewport.",
            summary = "`ScrollArea` clips its content and handles the mouse wheel. It draws the Minecraft menu list background and separators. Place a scrollbar separately if needed.",
            modifierGuidance = "Size and position the clipped viewport with modifiers. Give a separate scrollbar the same `ScrollState` to keep the two in sync.",
            parentScopeGuidance = "The `UiScope` callback must emit exactly one content root. The scope expires when the callback returns. Keep the scroll state with the caller, even when there is no scrollbar.",
        )

    private val scrollbar =
        Entry(
            purpose = "Show the current scroll position and let the player drag the thumb.",
            summary = "`Scrollbar` uses a tiled track. The size and position of its thumb reflect the visible fraction of the content and the current scroll offset.",
            modifierGuidance = "Place the bar anywhere in the layout and share its `ScrollState` with the viewport.",
            parentScopeGuidance = "A scrollbar has no children. Disposal stops observation of the caller's `ScrollState`.",
        )

    private val virtualList =
        Entry(
            purpose = "Build the visible rows of a long list and a few nearby rows.",
            summary = "VirtualList retains only visible fixed-height rows plus bounded overscan, supports prepended and appended loading, and can jump by index or stable key.",
            modifierGuidance = "Omit `viewportSize` to fill bounded axes, including height assigned by a Column's `weight`. Unbounded width follows measured rows. Unbounded height and declaration-only remote projection start with one row. An explicit size is a preference within parent constraints.",
            parentScopeGuidance = "Row callbacks run for the visible rows and a bounded number of nearby rows. Give each row a stable key to preserve identity. The caller supplies the data and navigation state.",
        )

    private val selectionList =
        Entry(
            purpose = "Select entries in a virtualized list.",
            summary = "SelectionList adds caller-owned selection and typed change actions to virtual rows.",
            modifierGuidance = "Compose row visuals and use `onSelectionChange(selection)` for a handler tied to the caller-owned selection state.",
            parentScopeGuidance = "Supply one content root per visible row. The list handles presses and exposes the row's selection state.",
        )

    private val image =
        Entry(
            purpose = "Display an immutable image or a region of that image.",
            summary = "Image maps immutable pixels or a resource to the allocated rectangle using nearest sampling. An unavailable image or invalid region leaves the area transparent.",
            modifierGuidance = "Use Image as a child; use `imageBackground` to paint the same resource behind a container.",
            parentScopeGuidance = "An image has no children. It retains a copy of the pixels independent of the mapped Minecraft resource.",
        )

    private val canvas =
        Entry(
            purpose = "Present frames from an external renderer or image producer.",
            summary = "`Canvas` shows CPU frames or native drawing from an external renderer. Your application decodes and draws each frame. Strata places the canvas and manages its attachment to the source.",
            modifierGuidance = "Set a positive logical `size`. Nearest sampling stretches the source to the allocation. A change in pixel dimensions repaints that area without resizing it. Canvas ignores input by default. `onCapturedPointerEvent` forwards unclamped local logical coordinates. Add focus and keyboard modifiers if the application needs them.",
            parentScopeGuidance = "A canvas has no children. Each attachment observes the source and leaves ownership with the caller. Native factories require the matching runtime. Portable capture needs a snapshot with the same generation and extent as the displayed frame.",
        )

    private val tiledImage =
        Entry(
            purpose = "Navigate large maps or images supplied as independent tiles.",
            summary = "TiledImage displays maps, scans, or schematics from independently revisioned immutable tiles, observing only a bounded visible set and coarser fallbacks.",
            modifierGuidance = "Set a positive preferred `size` for the clipped viewport, keep navigation in caller-owned `PanZoomState`, and compose `panZoom(state)` when direct drag and wheel navigation is wanted. `PanZoomFit.Contain` or `Cover` defines zoom one; ordinary paint and semantics modifiers apply to the viewport without changing tile identities.",
            parentScopeGuidance = "`TiledImageScope.atContentPosition` anchors fixed-size children using fixed or source-backed coordinates. Marker movement changes placement without changing tile identities. The source fixes bounds and levels; attachment replacement or detach closes observations, not the source.",
        )

    private val playerHead =
        Entry(
            purpose = "Display a player's skin face and hat layers.",
            summary = "`PlayerHead` uses face-then-hat rendering. `PlayerHeadScale` draws each skin texel at an integer scale. The deprecated size overload can interpolate between texels.",
            modifierGuidance = "Use `PlayerHeadScale(1)` for an 8 by 8 head, or a larger positive factor. Apply ordinary placement modifiers around it.",
            parentScopeGuidance = "`Pixels` retains a detached skin. `CurrentPlayer`, `Name`, and `Uuid` defer asynchronous lookup to attachment, which owns its release.",
        )

    private val loadingIndicator =
        Entry(
            purpose = "Indicate that work is in progress when the total is unknown.",
            summary = "LoadingIndicator displays the profile's discrete loading animation using host frame time.",
            modifierGuidance = "Use layout modifiers for placement. The host clock drives the animation, so the application needs no timer.",
            parentScopeGuidance = "No children. The retained node invalidates only when its animation cell changes.",
        )

    private val progressBar =
        Entry(
            purpose = "Show how much of a task is complete.",
            summary = "`ProgressBar` uses the bundle border and separate partial and completed fills. The nine-slice sprites keep their two-pixel edges. The bar reports read-only progress to accessibility tools.",
            modifierGuidance = "Position the bar with layout modifiers. The active profile supplies the border and the two fill sprites.",
            parentScopeGuidance = "No children. The profile resolves resource-pack sprites before retaining their pixels.",
        )
}
