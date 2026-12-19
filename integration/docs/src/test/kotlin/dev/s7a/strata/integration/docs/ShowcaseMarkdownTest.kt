package dev.s7a.strata.integration.docs

import dev.s7a.strata.geometry.DoubleOffset
import dev.s7a.strata.layout.Alignment
import dev.s7a.strata.layout.Arrangement
import dev.s7a.strata.layout.HorizontalAlignment
import dev.s7a.strata.layout.VerticalAlignment
import dev.s7a.strata.render.ArgbColor
import dev.s7a.strata.text.TextLayout
import dev.s7a.strata.text.TextOverflow
import dev.s7a.strata.text.TextWrap
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * Verifies byte-exact generated Markdown structure, typed guidance, and tree rendering.
 */
internal class ShowcaseMarkdownTest {
    @Test
    fun catalogComparesEveryComponentAndScreensKeepTheOverviewSource() {
        val overview = ShowcaseOutput.Overview("import sample\ninternal fun overview() {}", "|- Text\n`- Button", byteArrayOf(1))
        val sections =
            ShowcaseScenarioCatalog.components.map { scenario ->
                ShowcaseOutput.Section(
                    scenario.component,
                    ShowcaseMarkdown.section(scenario, "import sample\ninternal fun example() {}"),
                    byteArrayOf(scenario.component.ordinal.toByte()),
                )
            }
        val screens =
            ShowcaseScenarioCatalog.screens.map { scenario ->
                ShowcaseOutput.Screen(
                    scenario.screen,
                    ShowcaseScreenMarkdown.section(scenario, "import sample\ninternal fun screen() {}"),
                    byteArrayOf(scenario.screen.ordinal.toByte()),
                )
            }
        val document = ShowcaseMarkdown.components(sections)
        val screenDocument = ShowcaseScreenMarkdown.document(overview, screens)
        assertTrue(document.startsWith("<!-- Generated file. Do not edit. -->\n\n# Component catalog\n"))
        assertTrue(document.contains("[complete screen examples](../examples/screens.md)"))
        assertTrue(document.contains("### Layout"))
        assertTrue(document.contains("### Text and editing"))
        assertTrue(document.contains("### Scrolling and lists"))
        assertTrue(document.contains(overview.source).not())
        assertTrue(document.contains("without starting Minecraft or creating a GPU context"))
        assertTrue(document.contains("(../components/headless-render.properties)"))
        assertTrue(document.contains("(../evidence/minecraft-26.3-parity.properties)"))
        assertEquals(1, "<!-- Generated file. Do not edit. -->".toRegex().findAll(document).count())
        DocumentedComponent.entries.forEach { component ->
            assertTrue(document.contains("<a id=\"${component.slug}\"></a>"))
            val rowPrefix = "| [${component.apiMethodName}](#${component.slug}) |"
            assertEquals(1, document.lineSequence().count { line -> line.startsWith(rowPrefix) })
            assertTrue(document.contains("https://gh.s7a.dev/strata/api/dev.s7a.strata.component/-${component.slug}.html)"))
        }
        assertTrue(screenDocument.contains(overview.source))
        assertTrue(screenDocument.contains(overview.tree))
        assertTrue(screenDocument.contains("[component catalog](../reference/components.md)"))
        DocumentedScreen.entries.forEach { screen ->
            val anchor = "<a id=\"screen-${screen.slug}\"></a>"
            assertTrue(document.contains(anchor).not())
            assertTrue(screenDocument.contains(anchor))
        }
    }

    @Test
    fun rootPreviewLinksToTheCatalogWithoutDuplicatingExampleSource() {
        val root = ShowcaseMarkdown.rootReadme()
        assertTrue(root.contains("## Two screens built from components"))
        listOf(DocumentedScreen.IndustrialController, DocumentedScreen.PowerMilestones).forEach { screen ->
            assertTrue(root.contains("(docs/components/screen-${screen.slug}.png)"))
            assertTrue(root.contains("(docs/examples/screens.md#screen-${screen.slug})"))
        }
        assertTrue(root.contains("(docs/guides/screen-design.md)"))
        assertTrue(root.contains("```kotlin").not())
        assertTrue(root.contains("GameTest").not())
        assertTrue(root.contains("(docs/reference/components.md)"))
    }

    @Test
    fun allComponentSectionsMatchExactTypedFixturesAndSectionOrder() {
        val source = "import sample\ninternal fun example() {}"
        val sections =
            ShowcaseScenarioCatalog.components.associate { scenario ->
                scenario.component to ShowcaseMarkdown.section(scenario, source)
            }
        assertTrue(sections.getValue(DocumentedComponent.Slot).contains("back-item-front highlight order"))
        assertTrue(sections.getValue(DocumentedComponent.Text).contains("Unicode literals and composed text"))
        assertTrue(sections.getValue(DocumentedComponent.Text).contains("`UiText.withFont`"))
        assertTrue(sections.getValue(DocumentedComponent.Text).contains("`TextLayout.Multiline`"))
        assertTrue(sections.getValue(DocumentedComponent.TextField).contains("200 by 20 Minecraft EditBox sprites"))
        assertTrue(sections.getValue(DocumentedComponent.TextField).contains("positive UTF-16 maximum length"))
        assertTrue(sections.getValue(DocumentedComponent.TextField).contains("does not reproduce Minecraft's native IME popup"))
        val textArea = sections.getValue(DocumentedComponent.TextArea)
        listOf("note editing and message drafts", "fixed 9-pixel logical line box", "Scrollbar(state.scrollState)", "SemanticsRole.TextArea", "Semantics.value").forEach { contract ->
            assertTrue(textArea.contains(contract))
        }
        assertTrue(sections.getValue(DocumentedComponent.PlayerHead).contains("face-then-hat"))
        assertTrue(sections.getValue(DocumentedComponent.Grid).contains("incomplete final row"))
        assertTrue(sections.getValue(DocumentedComponent.FlowRow).contains("wraps an ordered sibling sequence at the available width"))
        assertTrue(sections.getValue(DocumentedComponent.FlowRow).contains("`FlowRowScope.align`"))
        assertTrue(sections.getValue(DocumentedComponent.FlowRow).contains("without synthetic Row parents"))
        assertTrue(sections.getValue(DocumentedComponent.Tab).contains("external selection semantics"))
        assertTrue(sections.getValue(DocumentedComponent.Stack).contains("not a generic div-like container"))
        val tiledImage = sections.getValue(DocumentedComponent.TiledImage)
        listOf("independently revisioned immutable tiles", "`PanZoomState`", "`panZoom(state)`", "`TiledImageScope.atContentPosition`").forEach { contract ->
            assertTrue(tiledImage.contains(contract))
        }
        val button = sections.getValue(DocumentedComponent.Button)
        listOf("onActivate", "onPointerEvent", "onPress", "onRelease", "onMove", "onDrag", "onScroll", "onHover").forEach { action ->
            assertTrue(button.contains("`$action`"))
        }
        assertTrue(button.contains("owns no implicit focus or activation"))
        sections.values.forEach { value ->
            assertTrue(value.contains("[Image verification](#image-verification)"))
            assertTrue(value.contains(source))
            assertTrue(value.startsWith("<a id=\""))
            assertTrue(value.contains("\n\n## "))
            assertTrue(value.contains("\n\n<details><summary>Component tree</summary>\n"))
            assertTrue(value.endsWith("\n"))
            assertTrue(value.endsWith("\n\n").not())
            assertTrue(value.contains('\r').not())
        }
    }

    @Test
    fun textImagesDescribeLogicalViewportsAndActualPhysicalDensity() {
        val expectedDimensions =
            mapOf(
                DocumentedComponent.Text to ("384 by 176 PNG" to "192 by 88 logical viewport at GUI scale 2"),
                DocumentedComponent.TextField to ("432 by 128 PNG" to "216 by 64 logical viewport at GUI scale 2"),
                DocumentedComponent.TextArea to ("452 by 160 PNG" to "226 by 80 logical viewport at GUI scale 2"),
            )
        expectedDimensions.forEach { (component, dimensions) ->
            val scenario = ShowcaseScenarioCatalog.components.single { entry -> entry.component == component }
            val section = ShowcaseMarkdown.section(scenario, "internal fun example() {}")
            assertTrue(section.contains(dimensions.first))
            assertTrue(section.contains(dimensions.second))
        }
    }

    @Test
    fun allCompleteScreenSectionsStateEvidenceAndPrimitiveBoundaryTruthfully() {
        val sections =
            ShowcaseScenarioCatalog.screens.associate { scenario ->
                scenario.screen to ShowcaseScreenMarkdown.section(scenario, "import sample\ninternal fun screen() {}")
            }

        assertTrue(sections.getValue(DocumentedScreen.SocialInteractions).contains("exact ARGB equality between the native Minecraft screen"))
        assertTrue(sections.getValue(DocumentedScreen.SocialInteractions).contains("without introducing a purpose-specific SocialEntry component"))
        assertTrue(sections.getValue(DocumentedScreen.SynchronizedInventory).contains("loaded Fabric client/server GameTest"))
        assertTrue(sections.getValue(DocumentedScreen.SynchronizedInventory).contains("current compiled-source hash"))
        assertTrue(sections.getValue(DocumentedScreen.SynchronizedInventory).contains("(../evidence/minecraft-26.3-inventory.properties)"))
        assertTrue(sections.getValue(DocumentedScreen.SynchronizedInventory).contains("does not start a server"))
        assertTrue(sections.getValue(DocumentedScreen.SynchronizedInventory).contains("ender-chest, furnace, or custom inventory"))
        assertTrue(sections.getValue(DocumentedScreen.IndustrialController).contains("resource-pack-aware Mod controller"))
        assertTrue(sections.getValue(DocumentedScreen.PowerMilestones).contains("`progressGraph` stays private to this example"))
        assertTrue(sections.getValue(DocumentedScreen.PowerMilestones).contains("remain reusable primitives"))
        sections.forEach { (screen, value) ->
            assertTrue(value.contains("![${screen.title} screen showcase](../components/screen-${screen.slug}.png)"))
            assertTrue(value.contains("<details><summary>Compiled screen</summary>"))
            assertTrue(value.contains("<details><summary>Image verification</summary>"))
            assertTrue(value.endsWith("\n"))
        }
    }

    @Test
    fun everyTypedTreeDetailRendersWithFixedArgb() {
        val tree =
            ShowcaseTree(
                DocumentedComponent.Text,
                listOf(
                    ShowcaseTreeDetail.FillMaxSize,
                    ShowcaseTreeDetail.Size(7, 9),
                    ShowcaseTreeDetail.Height(11),
                    ShowcaseTreeDetail.MultilineText(TextLayout.Multiline(wrap = TextWrap.Character, maxLines = 3, overflow = TextOverflow.Clip, lineSpacing = 1)),
                    ShowcaseTreeDetail.Padding(2),
                    ShowcaseTreeDetail.Background(ArgbColor(0x80ABCDEF.toInt())),
                    ShowcaseTreeDetail.Weight(1.5f, false),
                    ShowcaseTreeDetail.RowAlign(VerticalAlignment.Bottom),
                    ShowcaseTreeDetail.FlowRowAlign(VerticalAlignment.Center),
                    ShowcaseTreeDetail.ColumnAlign(HorizontalAlignment.End),
                    ShowcaseTreeDetail.StackAlign(Alignment.BottomEnd),
                    ShowcaseTreeDetail.GridAlign(Alignment.CenterStart),
                    ShowcaseTreeDetail.GridColumns(9),
                    ShowcaseTreeDetail.GridSpacing(horizontal = 7, vertical = 8),
                    ShowcaseTreeDetail.FlowRowSpacing(horizontal = 4, vertical = 5),
                    ShowcaseTreeDetail.Spacing(3),
                    ShowcaseTreeDetail.Arrangement(Arrangement.SpaceBetween),
                    ShowcaseTreeDetail.RowDefaultAlignment(VerticalAlignment.Center),
                    ShowcaseTreeDetail.FlowRowDefaultAlignment(VerticalAlignment.Bottom),
                    ShowcaseTreeDetail.ColumnDefaultAlignment(HorizontalAlignment.Center),
                    ShowcaseTreeDetail.StackContentAlignment(Alignment.Center),
                    ShowcaseTreeDetail.GridContentAlignment(Alignment.TopStart),
                    ShowcaseTreeDetail.ScrollRate(9),
                    ShowcaseTreeDetail.SlotHighlightable(true),
                ),
            )
        val rendered = ShowcaseMarkdown.tree(tree)
        listOf(
            "FillMaxSize",
            "Size(width=7, height=9)",
            "Height(value=11)",
            "TextLayout.Multiline(wrap=Character, maxLines=3, overflow=Clip, lineSpacing=1)",
            "Padding(all=2)",
            "Background(color=0x80ABCDEF)",
            "Weight(weight=1.5, fill=false)",
            "RowAlign(alignment=Bottom)",
            "FlowRowAlign(alignment=Center)",
            "ColumnAlign(alignment=End)",
            "StackAlign(alignment=BottomEnd)",
            "GridAlign(alignment=CenterStart)",
            "GridColumns(value=9)",
            "GridSpacing(horizontal=7, vertical=8)",
            "FlowRowSpacing(horizontal=4, vertical=5)",
            "Spacing(value=3)",
            "Arrangement(value=SpaceBetween)",
            "RowDefaultAlignment(alignment=Center)",
            "FlowRowDefaultAlignment(alignment=Bottom)",
            "ColumnDefaultAlignment(alignment=Center)",
            "StackContentAlignment(alignment=Center)",
            "GridContentAlignment(alignment=TopStart)",
            "ScrollRate(value=9)",
            "SlotHighlightable(value=true)",
        ).forEach { detail -> assertTrue(rendered.contains(detail)) }
    }

    @Test
    fun tiledImageContentPositionRendersWithStableCoordinates() {
        val tree =
            ShowcaseTree(
                DocumentedComponent.TiledImage,
                listOf(ShowcaseTreeDetail.TiledImageContentPosition(DoubleOffset(12.5, -4.0), Alignment.Center)),
            )
        assertTrue(ShowcaseMarkdown.tree(tree).contains("TiledImageContentPosition(x=12.5, y=-4.0, alignment=Center)"))
    }

    @Test
    fun buttonSectionRetainsProfileAndModifierGuidance() {
        val buttonScenario = ShowcaseScenarioCatalog.components.single { scenario -> scenario.component == DocumentedComponent.Button }
        val buttonPage = ShowcaseMarkdown.section(buttonScenario, "import sample\ninternal fun button() {}")
        assertTrue(buttonPage.contains("## Button"))
        assertTrue(buttonPage.contains("reusable input actions live in modifiers"))
        assertTrue(buttonPage.contains("highlighted sprite for hover or focus"))
        assertTrue(buttonPage.contains("screen runtime installs its selected Minecraft profile only for the definition callback"))
        assertTrue(buttonPage.indexOf("## Button") < buttonPage.indexOf("![Button headless showcase]"))
    }
}
