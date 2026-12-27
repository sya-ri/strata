package dev.s7a.strata.integration.docs

/**
 * Provides exhaustive component-choice guidance for the generated catalog.
 */
internal object ShowcaseComponentGuide {
    /**
     * Groups supplied compiled sections by their UI responsibility without changing their order within a group.
     *
     * @param sections current compiled component sections.
     * @return Markdown comparison tables with links to examples and API details.
     */
    internal fun comparison(sections: List<ShowcaseOutput.Section>): String =
        Group.entries.joinToString("\n\n") { category ->
            val rows = sections.filter { section -> group(section.component) == category }
            """### ${category.title}

| Component | Purpose | API |
| --- | --- | --- |
${rows.joinToString("\n") { section -> "| [${section.title}](#${section.slug}) | ${purpose(section.component)} | [Reference](${apiUrl(section.component)}) |" }}"""
        }

    /**
     * Describes the component's distinct purpose in one short sentence.
     *
     * @param component compiled public component identity.
     * @return reader-facing selection advice without version-specific implementation details.
     */
    @Suppress("CyclomaticComplexMethod")
    internal fun purpose(component: DocumentedComponent): String =
        when (component) {
            DocumentedComponent.Observe -> "Update part of a screen when one of its state sources changes."
            DocumentedComponent.Row -> "Place controls side by side on one line."
            DocumentedComponent.FlowRow -> "Move controls onto a new line when they no longer fit."
            DocumentedComponent.Column -> "Place controls one below another."
            DocumentedComponent.Stack -> "Layer a label or icon over another element."
            DocumentedComponent.Grid -> "Align repeated content in a fixed number of columns."
            DocumentedComponent.Spacer -> "Leave a fixed or flexible gap."
            DocumentedComponent.Text -> "Display labels, messages, or wrapped read-only text."
            DocumentedComponent.TextField -> "Edit one line of text."
            DocumentedComponent.TextArea -> "Edit multiline text inside a scrollable viewport."
            DocumentedComponent.Button -> "Show an action and handle it with `onActivate`."
            DocumentedComponent.Checkbox -> "Turn a setting on or off."
            DocumentedComponent.CycleButton -> "Cycle through a finite set of choices."
            DocumentedComponent.Slider -> "Adjust a value within a bounded numeric range."
            DocumentedComponent.Tab -> "Show which page is selected."
            DocumentedComponent.ScrollArea -> "Scroll content that extends beyond its viewport."
            DocumentedComponent.Scrollbar -> "Show the current scroll position and let the player drag the thumb."
            DocumentedComponent.VirtualList -> "Build the visible rows of a long list and a few nearby rows."
            DocumentedComponent.SelectionList -> "Select entries in a virtualized list."
            DocumentedComponent.Image -> "Display an immutable image or a region of that image."
            DocumentedComponent.Canvas -> "Present frames from an external renderer or image producer."
            DocumentedComponent.TiledImage -> "Navigate large maps or images supplied as independent tiles."
            DocumentedComponent.PlayerHead -> "Display a player's skin face and hat layers."
            DocumentedComponent.Slot -> "Show an inventory slot bound to a typed slot source."
            DocumentedComponent.LoadingIndicator -> "Indicate that work is in progress when the total is unknown."
            DocumentedComponent.ProgressBar -> "Show how much of a task is complete."
        }

    /**
     * Links to the existing Dokka function page containing all public overloads.
     * Fresh Pages staging verifies every expanded URL emitted in the generated catalog.
     *
     * @param component compiled public component identity.
     * @return absolute API documentation URL without an overload-specific fragment.
     */
    internal fun apiUrl(component: DocumentedComponent): String = "https://gh.s7a.dev/strata/api/dev.s7a.strata.component/-${component.slug}.html"

    private fun group(component: DocumentedComponent): Group =
        when (component) {
            DocumentedComponent.Row, DocumentedComponent.FlowRow, DocumentedComponent.Column,
            DocumentedComponent.Stack, DocumentedComponent.Grid, DocumentedComponent.Spacer, DocumentedComponent.Observe,
            -> Group.Layout

            DocumentedComponent.Text, DocumentedComponent.TextField, DocumentedComponent.TextArea -> Group.Text

            DocumentedComponent.Button, DocumentedComponent.Checkbox, DocumentedComponent.CycleButton,
            DocumentedComponent.Slider, DocumentedComponent.Tab,
            -> Group.Controls

            DocumentedComponent.ScrollArea, DocumentedComponent.Scrollbar,
            DocumentedComponent.VirtualList, DocumentedComponent.SelectionList,
            -> Group.Scrolling

            DocumentedComponent.Image, DocumentedComponent.Canvas, DocumentedComponent.TiledImage,
            DocumentedComponent.PlayerHead,
            -> Group.Images

            DocumentedComponent.Slot -> Group.Inventory

            DocumentedComponent.LoadingIndicator, DocumentedComponent.ProgressBar -> Group.Feedback
        }

    private enum class Group(
        val title: String,
    ) {
        Layout("Layout"),
        Text("Text and editing"),
        Controls("Actions and choices"),
        Scrolling("Scrolling and lists"),
        Images("Images and external rendering"),
        Inventory("Inventory"),
        Feedback("Progress feedback"),
    }
}
