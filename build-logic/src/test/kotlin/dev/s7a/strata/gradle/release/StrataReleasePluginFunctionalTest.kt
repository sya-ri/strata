package dev.s7a.strata.gradle.release

import groovy.json.JsonOutput
import groovy.json.JsonSlurper
import org.gradle.testkit.runner.GradleRunner
import org.gradle.testkit.runner.TaskOutcome
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path
import java.security.MessageDigest
import java.util.HexFormat

/**
 * Verifies plugin application, lazy target wiring, task dependencies, and generated bundle structure with TestKit.
 */
internal class StrataReleasePluginFunctionalTest {
    @TempDir
    lateinit var projectDirectory: Path

    @Test
    fun `documentation checks all changed project images together without building release artifacts`() {
        prepareFixture()
        Files.writeString(projectDirectory.resolve("build.gradle.kts"), buildScript())
        Files.delete(projectDirectory.resolve("project-body.md"))
        val runner =
            GradleRunner
                .create()
                .withProjectDir(projectDirectory.toFile())
                .withPluginClasspath()
                .withArguments("checkModrinthProjectAssets", "--offline")
        val initial = runner.build()
        assertEquals(TaskOutcome.SUCCESS, initial.task(":checkModrinthProjectAssets")?.outcome)
        assertEquals(listOf(":checkModrinthProjectAssets"), initial.tasks.map { task -> task.path })

        val changed = listOf("icon.png", "docs/components/overview.png", "docs/components/progress.png")
        val hashes = changed.associateWith { path -> write(path, "new-$path").hash() }
        val failed = runner.buildAndFail()
        assertEquals(TaskOutcome.FAILED, failed.task(":checkModrinthProjectAssets")?.outcome)
        hashes.forEach { (path, hash) ->
            assertTrue(failed.output.contains("$path (actual SHA-256 $hash)"), failed.output)
        }
        assertFalse(failed.output.contains("docs/components/inventory.png"))
    }

    @Test
    fun `generates and caches the configured versionless Maven artifact inventory`() {
        prepareFixture()
        Files.writeString(projectDirectory.resolve("build.gradle.kts"), buildScript())

        val first =
            GradleRunner
                .create()
                .withProjectDir(projectDirectory.toFile())
                .withPluginClasspath()
                .withArguments("mavenArtifactInventory", "--build-cache", "--stacktrace")
                .build()
        assertTrue(first.task(":mavenArtifactInventory")?.outcome in setOf(TaskOutcome.SUCCESS, TaskOutcome.FROM_CACHE))
        val inventory = projectDirectory.resolve("build/release/maven-coordinates.txt")
        assertEquals(MAVEN_ARTIFACTS.joinToString(separator = "\n", postfix = "\n"), Files.readString(inventory))

        Files.delete(inventory)
        val cached =
            GradleRunner
                .create()
                .withProjectDir(projectDirectory.toFile())
                .withPluginClasspath()
                .withArguments("mavenArtifactInventory", "--build-cache", "--stacktrace")
                .build()
        assertEquals(TaskOutcome.FROM_CACHE, cached.task(":mavenArtifactInventory")?.outcome)
        assertEquals(MAVEN_ARTIFACTS.joinToString(separator = "\n", postfix = "\n"), Files.readString(inventory))

        val centralTaskGraph =
            GradleRunner
                .create()
                .withProjectDir(projectDirectory.toFile())
                .withPluginClasspath()
                .withArguments("mavenCentralReleasePreflight", "mavenCentralPortalPreflight", "--dry-run", "--stacktrace")
                .build()
        assertTrue(centralTaskGraph.output.contains(":mavenArtifactInventory SKIPPED"))
        assertTrue(
            centralTaskGraph.output.indexOf(":mavenArtifactInventory SKIPPED") <
                centralTaskGraph.output.indexOf(":mavenCentralReleasePreflight SKIPPED"),
        )
        assertTrue(
            centralTaskGraph.output.indexOf(":mavenArtifactInventory SKIPPED") <
                centralTaskGraph.output.indexOf(":mavenCentralPortalPreflight SKIPPED"),
        )
    }

    @Test
    fun `explicit Maven artifact inventory bypasses generation`() {
        prepareFixture()
        Files.writeString(projectDirectory.resolve("build.gradle.kts"), buildScript(explicitMavenInventory = true))
        Files.writeString(
            projectDirectory.resolve("maven-coordinates.txt"),
            MAVEN_ARTIFACTS.joinToString(separator = "\n", postfix = "\n"),
        )

        val result =
            GradleRunner
                .create()
                .withProjectDir(projectDirectory.toFile())
                .withPluginClasspath()
                .withArguments("mavenCentralReleasePreflight", "mavenCentralPortalPreflight", "--dry-run", "--stacktrace")
                .build()

        assertFalse(result.output.contains(":mavenArtifactInventory"))
        assertTrue(result.output.contains(":mavenCentralReleasePreflight SKIPPED"))
        assertTrue(result.output.contains(":mavenCentralPortalPreflight SKIPPED"))
    }

    @Test
    fun `manifest task wires every lazy verified target and canonical output`() {
        prepareFixture()
        Files.writeString(projectDirectory.resolve("build.gradle.kts"), buildScript())

        val result =
            GradleRunner
                .create()
                .withProjectDir(projectDirectory.toFile())
                .withPluginClasspath()
                .withArguments("githubReleaseBundle", "-x", "mavenCentralReleaseVerify", "--stacktrace")
                .build()

        GAME_VERSIONS.indices.forEach { index ->
            assertTrue(result.task(":verify$index")?.outcome in setOf(TaskOutcome.SUCCESS, TaskOutcome.UP_TO_DATE))
        }
        assertEquals(TaskOutcome.SUCCESS, result.task(":modrinthReleaseManifest")?.outcome)
        assertEquals(TaskOutcome.SUCCESS, result.task(":githubReleaseBundle")?.outcome)
        val manifestFile = projectDirectory.resolve("build/release/modrinth/manifest.json").toFile()
        assertTrue(manifestFile.isFile)
        val manifest = readManifest()
        assertManifestText(manifest, RELEASE_NOTES, PROJECT_BODY)
        val artifacts = manifest["artifacts"] as List<*>
        assertEquals(GAME_VERSIONS.size, artifacts.size)
        artifacts.forEach { value ->
            val artifact = value as Map<*, *>
            assertTrue((artifact["sha256"] as String).matches(Regex("[0-9a-f]{64}")))
            assertTrue((artifact["sha512"] as String).matches(Regex("[0-9a-f]{128}")))
            assertEquals(artifact["fileName"], artifact["githubAssetName"])
            assertTrue((artifact["mavenCoordinate"] as String).startsWith("dev.s7a.strata:"))
        }
        val githubAssets =
            projectDirectory
                .resolve("build/release/github")
                .toFile()
                .listFiles()
                .orEmpty()
        assertEquals(GAME_VERSIONS.size * ASSETS_PER_TARGET + CHECKSUM_ASSET_COUNT, githubAssets.size)
        assertEquals(GAME_VERSIONS.size, githubAssets.count { file -> file.name.endsWith(".jar") })
        assertEquals(GAME_VERSIONS.size, githubAssets.count { file -> file.name.endsWith(".jar.asc") })
        githubAssets.filter { file -> file.name.endsWith(".jar.asc") }.forEach { file ->
            assertTrue(file.readText().startsWith("central-signature-"))
        }
        val checksums = projectDirectory.resolve("build/release/github/SHA256SUMS").toFile().toURI()
        assertTrue(0L < githubAssets.single { file -> file.toURI() == checksums }.length())

        val staleReceipt = projectDirectory.resolve("build/release/modrinth-receipts/preflight.json")
        Files.createDirectories(staleReceipt.parent)
        Files.writeString(staleReceipt, "stale success evidence")
        val failedResult =
            GradleRunner
                .create()
                .withProjectDir(projectDirectory.toFile())
                .withPluginClasspath()
                .withEnvironment(System.getenv() - "MODRINTH_TOKEN")
                .withArguments("modrinthReleasePreflight", "--stacktrace")
                .buildAndFail()
        assertEquals(TaskOutcome.UP_TO_DATE, failedResult.task(":modrinthReleaseManifest")?.outcome)
        assertTrue(failedResult.output.contains("MODRINTH_TOKEN is required"))
        assertFalse(Files.exists(staleReceipt))
    }

    @Test
    fun `manifest cache identity preserves ordered target artifact hashes lazily`() {
        prepareFixture()
        Files.writeString(projectDirectory.resolve("build.gradle.kts"), buildScript())

        val lazyConfiguration =
            GradleRunner
                .create()
                .withProjectDir(projectDirectory.toFile())
                .withPluginClasspath()
                .withArguments("help", "-PfailArtifactResolution=true", "--stacktrace")
                .build()
        assertEquals(TaskOutcome.SUCCESS, lazyConfiguration.task(":help")?.outcome)

        val first = runManifestWithBuildCache()
        assertEquals(TaskOutcome.SUCCESS, first.task(":modrinthReleaseManifest")?.outcome)
        val initialHashes = manifestArtifactHashes()

        Files.writeString(projectDirectory.resolve("build.gradle.kts"), buildScript(swapFirstArtifacts = true))
        projectDirectory.resolve("build/release/modrinth").toFile().deleteRecursively()
        val swapped = runManifestWithBuildCache()
        assertEquals(TaskOutcome.SUCCESS, swapped.task(":modrinthReleaseManifest")?.outcome)
        val swappedHashes = manifestArtifactHashes()
        assertEquals(initialHashes.getValue(GAME_VERSIONS[1]), swappedHashes.getValue(GAME_VERSIONS[0]))
        assertEquals(initialHashes.getValue(GAME_VERSIONS[0]), swappedHashes.getValue(GAME_VERSIONS[1]))

        projectDirectory.resolve("build/release/modrinth").toFile().deleteRecursively()
        val repeated = runManifestWithBuildCache()
        assertEquals(TaskOutcome.FROM_CACHE, repeated.task(":modrinthReleaseManifest")?.outcome)
        assertManifestTextInputsInvalidateCache(swappedHashes)

        val githubFirst = runGithubWithBuildCache()
        assertEquals(TaskOutcome.SUCCESS, githubFirst.task(":githubReleaseBundle")?.outcome)
        projectDirectory.resolve("build/release/github").toFile().deleteRecursively()
        val githubCached = runGithubWithBuildCache()
        assertEquals(TaskOutcome.FROM_CACHE, githubCached.task(":githubReleaseBundle")?.outcome)

        val canonicalArtifact =
            projectDirectory.resolve(
                "build/release/modrinth/artifacts/strata-runtime-minecraft-fabric-${GAME_VERSIONS[0]}-0.1.1.jar",
            )
        val mutatedArtifact = Files.readAllBytes(canonicalArtifact)
        mutatedArtifact[0] = (mutatedArtifact[0] + 1).toByte()
        Files.write(canonicalArtifact, mutatedArtifact)
        projectDirectory.resolve("build/release/github").toFile().deleteRecursively()
        val mutation =
            GradleRunner
                .create()
                .withProjectDir(projectDirectory.toFile())
                .withPluginClasspath()
                .withArguments(
                    "githubReleaseBundle",
                    "-x",
                    "mavenCentralReleaseVerify",
                    "-x",
                    "modrinthReleaseManifest",
                    "--build-cache",
                    "--stacktrace",
                ).buildAndFail()
        assertEquals(TaskOutcome.FAILED, mutation.task(":githubReleaseBundle")?.outcome)
        assertTrue(mutation.output.contains("differs from manifest SHA-256"))
    }

    private fun prepareFixture() {
        Files.writeString(
            projectDirectory.resolve("settings.gradle.kts"),
            """
            rootProject.name = "release-fixture"
            buildCache {
                local {
                    directory = file(".test-build-cache")
                }
            }
            """.trimIndent() + "\n",
        )
        val icon = write("icon.png", "icon")
        val gallery =
            listOf("overview", "inventory", "progress").map { id ->
                id to write("docs/components/$id.png", "gallery-$id")
            }
        write("release-notes.md", RELEASE_NOTES.replace("\n", "\r\n") + " \t\r\n")
        write("project-body.md", PROJECT_BODY.replace("\n", "\r\n") + " \t\r\n")
        write("project.json", projectMetadata(icon, gallery))
        GAME_VERSIONS.forEachIndexed { index, gameVersion ->
            write("inputs/$gameVersion.jar", "artifact-$index-$gameVersion")
            write(
                "build/release/maven-central/signatures/strata-runtime-minecraft-fabric-$gameVersion-0.1.1.jar.asc",
                "central-signature-$index-$gameVersion",
            )
            write("inputs/local-$gameVersion.jar.asc", "different-local-signature-$index-$gameVersion")
        }
    }

    private fun runManifestWithBuildCache() =
        GradleRunner
            .create()
            .withProjectDir(projectDirectory.toFile())
            .withPluginClasspath()
            .withArguments("modrinthReleaseManifest", "--build-cache", "--stacktrace")
            .build()

    private fun runGithubWithBuildCache() =
        GradleRunner
            .create()
            .withProjectDir(projectDirectory.toFile())
            .withPluginClasspath()
            .withArguments("githubReleaseBundle", "-x", "mavenCentralReleaseVerify", "--build-cache", "--stacktrace")
            .build()

    private fun assertManifestTextInputsInvalidateCache(artifactHashes: Map<String, String>) {
        val updatedNotes = "$RELEASE_NOTES\nTextField IME preview: にほん 한국 🙂.\n"
        write("release-notes.md", updatedNotes.replace("\n", "\r\n") + " \t\r\n")
        val changedNotes = runManifestWithBuildCache()
        assertEquals(TaskOutcome.SUCCESS, changedNotes.task(":modrinthReleaseManifest")?.outcome)
        assertManifestText(readManifest(), updatedNotes, PROJECT_BODY)

        val updatedBody = "$PROJECT_BODY\nCustom font example: 日本語 한국어 🚀.\n"
        write("project-body.md", updatedBody.replace("\n", "\r\n") + " \t\r\n")
        val changedBody = runManifestWithBuildCache()
        assertEquals(TaskOutcome.SUCCESS, changedBody.task(":modrinthReleaseManifest")?.outcome)
        assertManifestText(readManifest(), updatedNotes, updatedBody)
        assertEquals(artifactHashes, manifestArtifactHashes())
    }

    private fun assertManifestText(
        manifest: Map<*, *>,
        changelog: String,
        body: String,
    ) {
        assertEquals(changelog, manifest["changelog"])
        val project = manifest["project"] as Map<*, *>
        assertEquals(body, project["body"])
    }

    private fun readManifest(): Map<*, *> = JsonSlurper().parse(projectDirectory.resolve("build/release/modrinth/manifest.json").toFile()) as Map<*, *>

    private fun manifestArtifactHashes(): Map<String, String> {
        val manifest = readManifest()
        val artifacts = manifest["artifacts"] as List<*>
        return artifacts.associate { value ->
            val artifact = value as Map<*, *>
            (artifact["gameVersion"] as String) to (artifact["sha256"] as String)
        }
    }

    private fun buildScript(
        swapFirstArtifacts: Boolean = false,
        explicitMavenInventory: Boolean = false,
    ): String =
        buildString {
            appendLine("import dev.s7a.strata.gradle.release.StrataReleaseExtension")
            appendLine("plugins { id(\"dev.s7a.strata.release\") }")
            appendLine("version = \"0.1.1\"")
            GAME_VERSIONS.indices.forEach { index -> appendLine("tasks.register(\"verify$index\")") }
            appendLine("extensions.configure<StrataReleaseExtension> {")
            appendLine("  modrinthProjectId.set(\"project-id\")")
            appendLine("  releaseVersion.set(\"0.1.1\")")
            appendLine("  releaseNotesFile.set(layout.projectDirectory.file(\"release-notes.md\"))")
            appendLine("  modrinthProjectMetadataFile.set(layout.projectDirectory.file(\"project.json\"))")
            appendLine("  modrinthProjectBodyFile.set(layout.projectDirectory.file(\"project-body.md\"))")
            appendLine("  projectAssetFiles.from(\"icon.png\", \"docs/components/overview.png\", \"docs/components/inventory.png\", \"docs/components/progress.png\")")
            if (explicitMavenInventory) {
                appendLine("  mavenCoordinatesFile.set(layout.projectDirectory.file(\"maven-coordinates.txt\"))")
            } else {
                appendLine("  mavenArtifacts.set(listOf(")
                MAVEN_ARTIFACTS.forEach { artifact -> appendLine("    \"$artifact\",") }
                appendLine("  ))")
            }
            GAME_VERSIONS.forEachIndexed { index, gameVersion ->
                val artifactGameVersion =
                    when {
                        swapFirstArtifacts && index == 0 -> GAME_VERSIONS[1]
                        swapFirstArtifacts && index == 1 -> GAME_VERSIONS[0]
                        else -> gameVersion
                    }
                appendLine("  target(")
                appendLine("    gameVersion = \"$gameVersion\",")
                appendLine("    canonicalFileName = \"strata-runtime-minecraft-fabric-$gameVersion-0.1.1.jar\",")
                appendLine("    artifact = providers.provider {")
                appendLine("      check(providers.gradleProperty(\"failArtifactResolution\").orNull != \"true\")")
                appendLine("      layout.projectDirectory.file(\"inputs/$artifactGameVersion.jar\")")
                appendLine("    },")
                appendLine("    verificationTaskPath = \":verify$index\",")
                appendLine("  )")
            }
            appendLine("}")
        }

    private fun projectMetadata(
        icon: ByteArray,
        gallery: List<Pair<String, ByteArray>>,
    ): String =
        JsonOutput.prettyPrint(
            JsonOutput.toJson(
                linkedMapOf(
                    "projectId" to "project-id",
                    "slug" to "strata-ui",
                    "title" to "Strata",
                    "description" to ModrinthManifest.PROJECT_DESCRIPTION,
                    "categories" to listOf("library"),
                    "additionalCategories" to listOf("utility"),
                    "licenseId" to "MIT",
                    "clientSide" to "required",
                    "serverSide" to "optional",
                    "sourceUrl" to ModrinthManifest.SOURCE_URL,
                    "issuesUrl" to ModrinthManifest.ISSUES_URL,
                    "documentationUrl" to ModrinthManifest.DOCUMENTATION_URL,
                    "aiDisclosureNote" to ModrinthManifest.AI_DISCLOSURE_NOTE,
                    "aiDisclosureUses" to listOf("code", "text"),
                    "icon" to mapOf("path" to "icon.png", "sha256" to icon.hash()),
                    "gallery" to
                        gallery.mapIndexed { index, entry ->
                            val (id, bytes) = entry
                            linkedMapOf(
                                "id" to id,
                                "path" to "docs/components/$id.png",
                                "sha256" to bytes.hash(),
                                "featured" to (index == 0),
                                "title" to id.replaceFirstChar(Char::uppercase),
                                "description" to "$id gallery",
                                "ordering" to index,
                            )
                        },
                ),
            ),
        ) + "\n"

    private fun write(
        relativePath: String,
        content: String,
    ): ByteArray {
        val path = projectDirectory.resolve(relativePath)
        Files.createDirectories(path.parent)
        val bytes = content.toByteArray(StandardCharsets.UTF_8)
        Files.write(path, bytes)
        return bytes
    }

    private fun ByteArray.hash(): String = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(this))

    /**
     * Provides versioned release notes for the functional publication fixtures.
     */
    companion object {
        private const val RELEASE_NOTES =
            "# Strata 0.1.1\n\nUnicode text and resource-pack fonts: 日本語 한국어 🙂.\n" +
                "TextField supports scalar editing and delivered IME composition.\n" +
                "Multiline Text and TextArea preserve line breaks and resource-font selection.\n" +
                "The optional CPU font backend renders detached font resources.\n"
        private const val PROJECT_BODY =
            "# Strata\n\nUnicode Text and TextField: 日本語 한국어 🙂.\n" +
                "Resource-pack fonts use the optional CPU font backend without launching Minecraft.\n" +
                "TextArea adds canonical LF editing with a shared vertical ScrollState.\n" +
                "TextField IME composition follows input events supplied by the game.\n"
        private const val ASSETS_PER_TARGET = 2
        private const val CHECKSUM_ASSET_COUNT = 1
        private val GAME_VERSIONS =
            listOf(
                "1.20",
                "26.2",
            )
        private val MAVEN_ARTIFACTS =
            listOf("dev.s7a.strata:strata-api") +
                GAME_VERSIONS.map { gameVersion -> "dev.s7a.strata:strata-runtime-minecraft-fabric-$gameVersion" }
    }
}
