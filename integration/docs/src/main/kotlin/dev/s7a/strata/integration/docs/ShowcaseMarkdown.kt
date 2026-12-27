package dev.s7a.strata.integration.docs

/**
 * Produces deterministic Markdown for the component catalog and README preview.
 */
internal object ShowcaseMarkdown {
    /**
     * Builds the generated component document in catalog order.
     *
     * @param sections rendered component sections.
     * @return UTF-8-ready LF Markdown with one terminal newline.
     */
    internal fun components(
        sections: List<ShowcaseOutput.Section>,
    ): String =
        markdown(
            """<!-- Generated file. Do not edit. -->

# Component catalog

The tables link to a Kotlin example for each component and its API reference.
For layouts that combine several controls, see the [complete screen examples](../examples/screens.md).

## Choose a component

${ShowcaseComponentGuide.comparison(sections)}

## Rendered examples

Each image shows the result of the Kotlin code below it.
Menu and container backgrounds are modifiers on layout components.

${sections.joinToString("\n\n") { section -> section.section.trimEnd('\n') }}

## Image verification

Each PNG shows the full frame of its `UiDefinition` at the listed GUI scale.
The headless renderer draws it from Minecraft assets without starting Minecraft or creating a GPU context.
It preserves the original size and captures animations at time zero.
The separate in-game check accepts a complete frame from any supported animation phase.

The [headless render receipt](../components/headless-render.properties) records source, asset, viewport and image hashes.
The [native parity receipt](../evidence/minecraft-26.3-parity.properties) records comparisons with the running game.
[Documentation maintenance](../development/documentation.md) explains how to regenerate and check the images.
""",
        )

    /**
     * Links the README to the full gallery and component catalog.
     *
     * @return UTF-8-ready LF Markdown with one terminal newline.
     */
    internal fun rootReadme(): String =
        markdown(
            """<!-- Generated file. Do not edit. -->

- [Design a screen that fits Minecraft](docs/guides/screen-design.md)
- [Component catalog with Kotlin examples](docs/reference/components.md)
- [Complete screens](docs/examples/screens.md), including a confirmation dialog and a synchronized inventory
""",
        )

    /**
     * Builds one component section containing its image, source, modifier guidance, parent-scope guidance, and tree.
     *
     * @param spec typed catalog metadata.
     * @param source extracted compiled-example source.
     * @return UTF-8-ready LF Markdown with one terminal newline.
     */
    internal fun section(
        spec: ComponentScenario,
        source: String,
    ): String {
        val physical = spec.viewportMetadata.physicalSize
        val renderSentence =
            "${physical.width} by ${physical.height} PNG, ${spec.viewport.width} by ${spec.viewport.height} logical viewport at GUI scale ${spec.scale}. [Image verification](#image-verification)."
        return markdown(
            """<a id="${spec.component.slug}"></a>

## ${spec.component.apiMethodName}

![${spec.component.apiMethodName} example](../components/${spec.component.slug}.png)

${ComponentDocumentationCatalog.summary(spec.component)}

[API reference](${ShowcaseComponentGuide.apiUrl(spec.component)})

```kotlin
$source
```

### Modifiers

${ComponentDocumentationCatalog.modifierGuidance(spec.component)}

### Parent scope

${ComponentDocumentationCatalog.parentScopeGuidance(spec.component)}

<details><summary>Component tree</summary>

```text
${tree(spec.tree)}
```

</details>

$renderSentence
""",
        )
    }

    /**
     * Renders a logical tree for the overview and page metadata blocks.
     *
     * @param value typed logical tree.
     * @return deterministic ASCII tree text.
     */
    internal fun tree(value: ShowcaseTree): String = tree(value, "", true)

    /**
     * Renders ordered logical component roots after platform-neutral scaffolding is omitted.
     *
     * @param values ordered typed component roots.
     * @return deterministic ASCII forest text.
     */
    internal fun forest(values: List<ShowcaseTree>): String = values.mapIndexed { index, value -> tree(value, "", index == values.lastIndex) }.joinToString("\n")

    private fun tree(
        value: ShowcaseTree,
        prefix: String,
        last: Boolean,
    ): String {
        val lines = ArrayList<String>()
        val branch = if (last) "`-" else "|-"
        lines += "$prefix$branch ${value.component.apiMethodName}${details(value.details)}"
        value.children.forEachIndexed { index, child ->
            val childLast = index == value.children.lastIndex
            val childPrefix = prefix + if (last) "  " else "| "
            lines += tree(child, childPrefix, childLast)
        }
        return lines.joinToString("\n")
    }

    private fun details(details: List<ShowcaseTreeDetail>): String = if (details.isEmpty()) "" else " [${details.joinToString(", ") { detail -> ShowcaseDetailMarkdown.text(detail) }}]"

    private fun markdown(value: String): String = value.replace("\r\n", "\n").replace('\r', '\n').trimEnd('\n') + "\n"
}
