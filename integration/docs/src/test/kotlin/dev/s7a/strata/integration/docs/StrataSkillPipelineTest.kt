package dev.s7a.strata.integration.docs

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path

/**
 * Verifies deterministic public-skill generation from real compiled API and example inputs.
 */
internal class StrataSkillPipelineTest {
    @Test
    fun realInputsProduceAllReferencesAndCompiledOpeningExamples() {
        val root = repositoryRoot()
        val releaseVersion = "9.8.7"
        val launch =
            StrataSkillLaunchArguments.parse(
                arrayOf(
                    root.toString(),
                    root.resolve("integration/docs/build/strata-skill/test").toString(),
                    root.resolve("integration/docs/src/skillExamples/kotlin").toString(),
                    releaseVersion,
                    CompiledApiFixture.classes.toString(),
                ),
            )

        val first = StrataSkillPipeline.prepare(launch)
        val second = StrataSkillPipeline.prepare(launch)

        assertEquals(first, second)
        assertGeneratedPaths(first.keys)
        val readme = first.getValue("README.md")
        assertInlineMenu(readme, launch.exampleSourceRoot)
        val modrinthProject = first.getValue("docs/publication/modrinth-project.md")
        assertDistributionDemos(first)
        val setup = first.getValue("skills/strata/references/setup.md")
        val openExample =
            ShowcaseSources
                .extract(
                    SourceReference("dev/s7a/strata/integration/docs/skill/OpenScreenExample.kt", "skill-open"),
                    launch.exampleSourceRoot,
                ).source
        val fencedExample = "```kotlin\n$openExample\n```"
        assertTrue(openExample.contains("onActivate"))
        assertGeneratedDocumentContracts(readme, modrinthProject, setup, fencedExample, releaseVersion)
        assertInstallationVersion(first.getValue("docs/guides/installation.md"), releaseVersion)
        val components = first.getValue("skills/strata/references/components.md")
        val modifiers = first.getValue("skills/strata/references/modifiers-and-layout.md")
        val patterns = first.getValue("skills/strata/references/patterns.md")
        assertUnicodeFontSetup(patterns, releaseVersion)
        val customComponents = first.getValue("skills/strata/references/custom-components.md")
        assertComponentReferences(components)
        assertModifierReferences(modifiers)
        assertTiledImageReferences(modifiers)
        assertOwnerAwareStateSignatures(modifiers)
        assertPatternReferences(patterns)
        assertTrue(customComponents.contains("https://github.com/sya-ri/strata/blob/master/docs/reference/element-spi.md"))
        assertDocumentationLinks(first)
    }

    private fun assertInlineMenu(
        readme: String,
        sourceRoot: Path,
    ) {
        val path = "dev/s7a/strata/integration/docs/skill/OpenMenuExample.kt"
        val source = ShowcaseSources.extract(SourceReference(path, "readme-menu"), sourceRoot).source
        val menu = readme.substringAfter("<!-- strata-api-open-example:start -->\n```kotlin\n").substringBefore("\n```")
        assertTrue(menu.startsWith("internal fun openMenu()"))
        assertTrue(source.endsWith(menu))
        assertTrue(readme.contains("(integration/docs/src/skillExamples/kotlin/$path)"))
        assertTrue(readme.contains("<details", ignoreCase = true).not())
    }

    private fun assertGeneratedPaths(paths: Set<String>) {
        assertEquals(
            setOf(
                "README.md",
                "docs/guides/installation.md",
                "docs/publication/modrinth-project.md",
                "docs/publication/curseforge-project.md",
                "docs/publication/hangar-project.md",
                "skills/strata/references/setup.md",
                "skills/strata/references/components.md",
                "skills/strata/references/modifiers-and-layout.md",
                "skills/strata/references/patterns.md",
                "skills/strata/references/custom-components.md",
                "skills/strata/references/inventory-style.md",
                "skills/strata/references/artwork.md",
                "skills/strata/references/remote-extensions.md",
            ),
            paths,
        )
    }

    @Test
    fun changingReleaseOnlyRefreshesDependencyBlocks(
        @TempDir directory: Path,
    ) {
        val guide = directory.resolve("docs/guides/installation.md")
        Files.createDirectories(guide.parent)
        val template = Files.readString(repositoryRoot().resolve("docs/guides/installation.md"))
        Files.writeString(guide, "User introduction.\n$template\nUser notes.\n")
        val first = StrataReadmeMarkdown.installation(directory, "8.7.6")
        Files.writeString(guide, first)
        val second = StrataReadmeMarkdown.installation(directory, "9.8.7")

        assertInstallationVersion(second, "9.8.7")
        assertTrue(second.startsWith("User introduction.\n"))
        assertTrue(second.endsWith("\nUser notes.\n"))
        assertEquals(first.replace("8.7.6", "9.8.7"), second)

        Files.writeString(guide, "$second<!-- strata-plugins:start -->\n")
        assertThrows(IllegalArgumentException::class.java) {
            StrataReadmeMarkdown.installation(directory, "9.8.7")
        }
    }

    private fun assertPatternReferences(patterns: String) {
        assertTrue(patterns.contains("itemCount = { items.size }"))
        assertTrue(patterns.contains("request.suggestedCount"))
        assertTrue(patterns.contains("listState.refresh()"))
        assertTrue(patterns.contains("listState.jumpToKey"))
        assertTrue(patterns.contains("The `Int` and `List` overloads are immutable snapshots."))
    }

    @Test
    fun launcherRejectsNonSemanticReleaseVersion() {
        val root = repositoryRoot()

        assertThrows(IllegalArgumentException::class.java) {
            StrataSkillLaunchArguments.parse(
                arrayOf(
                    root.toString(),
                    root.resolve("integration/docs/build/strata-skill/test").toString(),
                    root.resolve("integration/docs/src/skillExamples/kotlin").toString(),
                    "latest",
                    CompiledApiFixture.classes.toString(),
                ),
            )
        }
    }

    private fun assertDistributionDemos(documents: Map<String, String>) {
        val modrinthProject = documents.getValue("docs/publication/modrinth-project.md")
        val curseforgeProject = documents.getValue("docs/publication/curseforge-project.md")
        val hangarProject = documents.getValue("docs/publication/hangar-project.md")
        assertEquals(modrinthProject.replace("# Strata\n", "# Strata UI\n"), curseforgeProject)
        listOf(modrinthProject, curseforgeProject, hangarProject).forEach { document ->
            assertEquals(1, document.split(ReadmeDemoReadme.projectRegion).size - 1)
            assertTrue(document.indexOf(ReadmeDemoReadme.projectRegion) < document.indexOf("## "))
            assertTrue(document.contains("https://raw.githubusercontent.com/sya-ri/strata/master/docs/readme-demo/demo.gif"))
            assertTrue(document.contains("https://github.com/sya-ri/strata/blob/master/${ReadmeDemoSource.DIRECTORY}/ScrollPlayersExample.kt"))
            assertTrue(document.contains("https://github.com/sya-ri/strata/blob/master/docs/readme-demo/README.md"))
        }
        assertTrue(hangarProject.contains("Paper, Folia, and Velocity"))
        assertTrue(hangarProject.contains("Vanilla clients cannot render Strata screens."))
    }

    private fun assertModifierReferences(modifiers: String) {
        assertTrue(modifiers.contains("Compiled JVM API fingerprints"))
        assertTrue(modifiers.contains("data class ListLoadRequest(public val suggestedCount: Int)"))
        assertTrue(modifiers.contains("TextAreaState"))
        assertTrue(modifiers.contains("TextAreaViewport"))
        assertTrue(modifiers.contains("TextLayout"))
        assertTrue(modifiers.contains("onActivate"))
        assertTrue(modifiers.contains("focused Enter or Space press"))
    }

    private fun assertComponentReferences(components: String) {
        assertTrue(components.contains("fun UiScope.Button"))
        assertTrue(components.contains("fun UiScope.TextArea"))
        assertTrue(components.contains("fun UiScope.TiledImage"))
        assertTrue(components.contains("https://github.com/sya-ri/strata/blob/master/docs/reference/components.md#text-area"))
        assertTrue(components.contains("https://github.com/sya-ri/strata/blob/master/docs/reference/components.md#tiled-image"))
        assertTrue(components.contains("https://github.com/sya-ri/strata/blob/master/docs/reference/components.md#button"))
    }

    private fun assertDocumentationLinks(documents: Map<String, String>) {
        assertTrue(documents.values.none { document -> document.contains("../../../docs/") })
        assertTrue(documents.values.none { document -> document.contains("strata/guide/") })
        val modrinthProject = documents.getValue("docs/publication/modrinth-project.md")
        assertTrue(modrinthProject.contains("[Dokka API reference](https://gh.s7a.dev/strata/)"))
        assertTrue(modrinthProject.contains("[Reader guides on GitHub](https://github.com/sya-ri/strata/blob/master/docs/README.md)"))
    }

    private fun assertTiledImageReferences(modifiers: String) {
        assertTrue(modifiers.contains("PanZoomState"))
        assertTrue(modifiers.contains("TiledImageSource"))
        assertTrue(modifiers.contains("TiledImageScope.atContentPosition"))
    }

    private fun assertOwnerAwareStateSignatures(modifiers: String) {
        assertTrue(
            modifiers.contains(
                "#### `ImageSource.Resource`\n\n```kotlin\ndata class Resource(public val id: ResourceId) : ImageSource\nval id: ResourceId\n```",
            ),
        )
        assertTrue(modifiers.contains("#### `CycleButtonState.Companion`"))
        assertTrue(modifiers.contains("#### `PlayerSkinSource.Name`"))
    }

    private fun assertExactReleaseVersion(
        document: String,
        releaseVersion: String,
    ) {
        assertTrue(document.contains("dev.s7a.strata:strata-api:$releaseVersion"))
        val adapter = "maven.modrinth:strata-ui:$releaseVersion+mc<minecraft-version>"
        val current = "runtimeOnly(\"$adapter\")"
        val remapped = "modRuntimeOnly(\"$adapter\")"
        assertTrue(document.contains(current))
        assertTrue(document.contains(remapped))
        val currentBlock = document.substringAfter(current).substringBefore("```")
        val remappedBlock = document.substringAfter(remapped).substringBefore("```")
        assertTrue(currentBlock.contains("localRuntime(").not())
        listOf("minecraft-fonts-lwjgl", "headless", "remote").forEach { module ->
            assertTrue(remappedBlock.contains("localRuntime(\"dev.s7a.strata:strata-runtime-$module:$releaseVersion\")"))
        }
        assertTrue(document.contains("https://api.modrinth.com/maven"))
        assertTrue(document.contains("dev.s7a.strata:strata-runtime-minecraft-fabric-").not())
        assertTrue(document.contains("<strata-version>").not())
    }

    private fun assertGeneratedDocumentContracts(
        readme: String,
        modrinthProject: String,
        setup: String,
        fencedExample: String,
        releaseVersion: String,
    ) {
        assertTrue(readme.contains("docs/guides/installation.md"))
        assertTrue(readme.contains(releaseVersion).not())
        assertTrue(readme.contains("maven.modrinth:strata-ui:").not())
        listOf(modrinthProject, setup).forEach { document ->
            assertTrue(document.contains(fencedExample))
            assertExactReleaseVersion(document, releaseVersion)
        }
        val panels = setup.substringAfter("## Fabric world panels", "").substringBefore("\n## ")
        listOf(
            "dev.s7a.strata.runtime.minecraft.fabric.open",
            "modCompileOnly",
            "ui.open(position = center, viewport = size)",
            "ui.open(entity = target, offset = offset, viewport = size)",
            "panel.moveTo(center, durationTicks = 20)",
            "panel.follow(target, offset)",
            "panel.style.copy",
            "WorldDisplayStyle.Angle",
            "default to `Angle.Fixed(0f)`",
            "yaw = Angle.FollowCamera, pitch = Angle.Fixed(15f)",
            "pitch = Angle.FollowCamera",
            "interactionRange",
            "panel.close()",
        ).forEach { example -> assertTrue(panels.contains(example), "Missing world panel guidance for $example") }
        assertTrue(setup.contains("\"strata\": \">=$releaseVersion\""))
    }

    private fun assertInstallationVersion(
        guide: String,
        releaseVersion: String,
    ) {
        assertExactReleaseVersion(guide, releaseVersion)
        assertTrue(guide.contains("\"strata\": \">=$releaseVersion\""))
        listOf("paper", "velocity").forEach { host ->
            assertTrue(guide.contains("strata-runtime-$host-$releaseVersion-plugin.jar"))
            assertTrue(guide.contains("dev.s7a.strata:strata-$host-api:$releaseVersion"))
        }
    }

    private fun assertUnicodeFontSetup(
        document: String,
        releaseVersion: String,
    ) {
        assertTrue(document.contains("makes no other functional change").not())
        assertTrue(document.contains("UiText.withFont"))
        assertTrue(document.contains("An inner font wrapper wins over outer or component selection."))
        assertTrue(document.contains("unknown font IDs produce missing glyphs"))
        assertTrue(document.contains("Unicode scalar"))
        assertTrue(document.contains("UTF-16 code units"))
        assertTrue(document.contains("keep preedit separate until committed"))
        assertTrue(document.contains("Focus loss and terminal cleanup clear composition."))
        assertTrue(document.contains("TextLayout.Multiline"))
        assertTrue(document.contains("TextArea"))
        assertTrue(document.contains("TextField"))
        assertTrue(document.contains("target-specific IME support"))
        assertTrue(document.contains("dev.s7a.strata:strata-runtime-minecraft-fonts-lwjgl:$releaseVersion"))
        assertTrue(document.contains("does not bundle LWJGL, ICU, Gson, or native binaries"))
        assertTrue(document.contains("incompatible native generations must run in separate processes"))
        assertTrue(document.contains("Each host owns and closes its backend and bounded caches"))
        assertTrue(document.contains("https://github.com/sya-ri/strata/blob/master/docs/guides/text.md"))
        assertTrue(document.contains("https://github.com/sya-ri/strata/blob/master/docs/guides/fonts.md#numeric-provider-settings"))
    }

    private fun repositoryRoot(): Path {
        val current = Path.of(System.getProperty("user.dir")).toAbsolutePath().normalize()
        return if (Files.isDirectory(current.resolve("api"))) current else current.resolve("../..").normalize()
    }
}
