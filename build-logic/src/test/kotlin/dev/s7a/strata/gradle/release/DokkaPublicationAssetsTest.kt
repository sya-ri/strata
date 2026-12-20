package dev.s7a.strata.gradle.release

import org.gradle.testkit.runner.GradleRunner
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import java.util.jar.JarFile
import kotlin.io.path.createDirectories
import kotlin.io.path.deleteExisting
import kotlin.io.path.writeText

/**
 * Exercises the archive copy rules with the JVM and multiplatform task names used by the publisher.
 */
internal class DokkaPublicationAssetsTest {
    @TempDir
    lateinit var directory: Path

    private fun prepareLibrary(): Path {
        directory.resolve("settings.gradle").writeText("rootProject.name = 'fixture'\ninclude 'library'")
        directory.resolve("build.gradle").writeText("plugins { id 'dev.s7a.strata.release' }")
        val library = directory.resolve("library").createDirectories()
        library.resolve("build.gradle").writeText(
            """
            plugins { id 'maven-publish' }
            ['dokkaJavadocJar', 'jsDokkaJavadocJar', 'sourcesJar'].each { archive ->
                tasks.register(archive, Jar) {
                    from 'docs'
                    archiveFileName.set(archive + '.jar')
                    destinationDirectory.set(layout.buildDirectory.dir('libs'))
                }
            }
            """.trimIndent(),
        )
        return library
    }

    @Test
    fun `only documentation jars compact bundled assets and all linked files remain available`() {
        val library = prepareLibrary()
        val docs = library.resolve("docs")
        val files =
            mapOf(
                "index.html" to """<link href="jquery/jquery-ui.css"><script src="jquery/jquery-ui.js"></script>""",
                "jquery/jquery-ui.js" to "development script",
                "jquery/jquery-ui.css" to "development style",
                "jquery/jquery-ui.min.js" to "compact script",
                "jquery/jquery-ui.min.css" to "compact style",
                "jquery/jquery-ui.structure.min.css" to "alternative theme",
                "jquery/jquery-ui.structure.css" to "alternative theme",
                "jquery/external/jquery/jquery.js" to "extra copy",
                "jquery/jquery.min.js" to "runtime",
                "ui-kit/fonts/inter-latin-400-italic.woff" to "unused",
                "ui-kit/fonts/inter-latin-400-italic.woff2" to "unused",
                "ui-kit/fonts/inter-latin-400-normal.woff2" to "used",
                "META-INF/LICENSE-strata" to "license",
            )
        files.forEach { (name, content) ->
            val file = docs.resolve(name)
            file.parent.createDirectories()
            file.writeText(content)
        }
        val runner =
            GradleRunner
                .create()
                .withProjectDir(directory.toFile())
                .withPluginClasspath()
                .withArguments(":library:dokkaJavadocJar", ":library:jsDokkaJavadocJar", ":library:sourcesJar", "--offline")
        runner.build()
        val compact =
            mapOf(
                "index.html" to files.getValue("index.html"),
                "jquery/jquery-ui.js" to "compact script",
                "jquery/jquery-ui.css" to "compact style",
                "jquery/jquery.min.js" to "runtime",
                "ui-kit/fonts/inter-latin-400-normal.woff2" to "used",
                "META-INF/LICENSE-strata" to "license",
            )
        val libs = library.resolve("build/libs")
        assertEquals(compact, contents(libs.resolve("dokkaJavadocJar.jar")))
        assertEquals(compact, contents(libs.resolve("jsDokkaJavadocJar.jar")))
        assertEquals(files, contents(libs.resolve("sourcesJar.jar")))
        val theme = docs.resolve("theme.css")
        theme.writeText("src: url(ui-kit/fonts/inter-latin-400-italic.woff2)")
        val linkedFont = runner.buildAndFail()
        assertTrue(linkedFont.output.contains("inter-latin-400-italic.woff2"), linkedFont.output)
        theme.deleteExisting()
        docs.resolve("jquery/jquery-ui.min.js").deleteExisting()
        val missingScript = runner.buildAndFail()
        assertTrue(missingScript.output.contains("references jquery/jquery-ui.js"), missingScript.output)
    }

    private fun contents(archive: Path): Map<String, String> =
        JarFile(archive.toFile()).use { jar ->
            jar
                .entries()
                .asSequence()
                .filter { it.isDirectory.not() && it.name != JarFile.MANIFEST_NAME }
                .associate { entry ->
                    entry.name to jar.getInputStream(entry).bufferedReader().use { it.readText() }
                }
        }
}
