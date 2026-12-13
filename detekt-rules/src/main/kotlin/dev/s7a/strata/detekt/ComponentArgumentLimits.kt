package dev.s7a.strata.detekt

import org.jetbrains.kotlin.name.Name

/**
 * Numeric domains of public entry points, keyed by resolved callable and parameter.
 * Allocated widths and heights can be zero even when the preferred dimensions must be positive.
 */
internal object ComponentArgumentLimits {
    /**
     * A checked constant must belong to the declaration's own domain.
     */
    internal enum class Domain(
        val description: String,
        val accepts: (Double) -> Boolean,
    ) {
        Finite("finite", Double::isFinite),
        Positive("positive and finite", { it.isFinite() && 0.0 < it }),
        NonNegative("non-negative and finite", { it.isFinite() && 0.0 <= it }),
        ZoomStep("finite and greater than one", { it.isFinite() && 1.0 < it }),
        ContainerRows("between one and six", { it in 1.0..6.0 }),
        HeadScale("positive with an eight-pixel extent that fits in Int", { 0.0 < it && it <= Int.MAX_VALUE / 8 }),
        SymmetricInset("non-negative with a doubled extent that fits in Int", { 0.0 <= it && it <= Int.MAX_VALUE / 2 }),
    }

    /**
     * Constants unrelated to these callable and parameter identities are left to the compiler or runtime.
     */
    internal val declarations: Map<String, Map<Name, Domain>> =
        buildMap {
            val spacing = arguments(Domain.NonNegative, "spacing")
            val grid = arguments(Domain.NonNegative, "horizontalSpacing", "verticalSpacing")
            val positiveWidth = arguments(Domain.Positive, "width")
            val list = arguments(Domain.Positive, "rowHeight", "scrollRate")
            val sides = arguments(Domain.NonNegative, "left", "top", "right", "bottom")
            val symmetric = arguments(Domain.SymmetricInset, "horizontal", "vertical", "all", "value")
            val bounds = arguments(Domain.NonNegative, "min", "max", "minWidth", "minHeight", "maxWidth", "maxHeight")
            val dimensions = arguments(Domain.NonNegative, "width", "height")
            val length = arguments(Domain.Positive, "maxLength")
            val lines = arguments(Domain.NonNegative, "lineSpacing")
            for (method in listOf("Button", "CycleButton", "Slider", "Checkbox", "Tab")) put("dev.s7a.strata.component.$method", positiveWidth)
            for (method in listOf("playerInventory", "container", "activeMenu")) put("dev.s7a.strata.component.Slots.$method", arguments(Domain.NonNegative, "index"))
            for (method in listOf("widthIn", "heightIn", "sizeIn")) put("dev.s7a.strata.modifier.$method", bounds)
            for (method in listOf("width", "height", "size")) put("dev.s7a.strata.modifier.$method", dimensions)
            put("dev.s7a.strata.component.Row", spacing)
            put("dev.s7a.strata.component.Column", spacing)
            put("dev.s7a.strata.component.Grid", grid + arguments(Domain.Positive, "columns"))
            put("dev.s7a.strata.component.FlowRow", grid)
            put("dev.s7a.strata.component.RowScope.weight", arguments(Domain.Positive, "weight"))
            put("dev.s7a.strata.component.ColumnScope.weight", arguments(Domain.Positive, "weight"))
            put("dev.s7a.strata.component.VirtualList", list + arguments(Domain.NonNegative, "itemCount"))
            put("dev.s7a.strata.component.VirtualListState", arguments(Domain.NonNegative, "initialIndex"))
            put("dev.s7a.strata.component.SelectionList", list)
            put("dev.s7a.strata.component.ScrollArea", arguments(Domain.Positive, "scrollRate"))
            put("dev.s7a.strata.component.ScrollState", arguments(Domain.NonNegative, "initialOffset"))
            put("dev.s7a.strata.component.SliderState", arguments(Domain.NonNegative, "steps") + arguments(Domain.Finite, "initialValue"))
            put("dev.s7a.strata.component.PlayerHead", arguments(Domain.Positive, "size"))
            put("dev.s7a.strata.component.PlayerHeadScale", arguments(Domain.HeadScale, "factor"))
            put("dev.s7a.strata.component.ProgressBar", arguments(Domain.Finite, "progress"))
            put("dev.s7a.strata.component.TextFieldState", length)
            put("dev.s7a.strata.component.TextAreaState", length)
            put("dev.s7a.strata.component.TextArea", lines)
            put("dev.s7a.strata.component.TextAreaViewport.Lines", positiveWidth + arguments(Domain.Positive, "lines"))
            put("dev.s7a.strata.component.PanZoomState", arguments(Domain.Positive, "initialZoom", "minimumZoom", "maximumZoom"))
            put("dev.s7a.strata.component.TiledImageCachePolicy", arguments(Domain.Positive, "maxEntries", "maxBytes") + arguments(Domain.NonNegative, "overscanTiles"))
            put("dev.s7a.strata.text.TextLayout.Multiline", lines + arguments(Domain.Positive, "maxLines"))
            put("dev.s7a.strata.geometry.IntSize", dimensions)
            put("dev.s7a.strata.geometry.Insets", sides)
            put("dev.s7a.strata.geometry.Insets.Companion.all", symmetric)
            put("dev.s7a.strata.geometry.Insets.Companion.symmetric", symmetric)
            put("dev.s7a.strata.modifier.padding", sides + arguments(Domain.NonNegative, "horizontal", "vertical", "all"))
            put("dev.s7a.strata.modifier.tooltip", arguments(Domain.NonNegative, "delayMillis"))
            put("dev.s7a.strata.modifier.containerBackground", arguments(Domain.ContainerRows, "rows"))
            put("dev.s7a.strata.modifier.panZoom", arguments(Domain.ZoomStep, "zoomStep"))
        }

    private fun arguments(
        domain: Domain,
        vararg parameters: String,
    ): Map<Name, Domain> = parameters.associate { Name.identifier(it) to domain }
}
