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
${rows.joinToString("\n") { section -> "| [${section.title}](#${section.slug}) | ${ComponentDocumentationCatalog[section.component].purpose} | [Reference](${apiUrl(section.component)}) |" }}"""
        }

    /**
     * Links to the existing Dokka function page containing all public overloads.
     * Fresh Pages staging verifies every expanded URL emitted in the generated catalog.
     *
     * @param component compiled public component identity.
     * @return absolute API documentation URL without an overload-specific fragment.
     */
    internal fun apiUrl(component: DocumentedComponent): String = "https://strata.s7a.dev/api/api/dev.s7a.strata.component/-${component.slug}.html"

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
