package dev.s7a.strata.gradle.release

import org.gradle.api.Project
import org.gradle.api.tasks.bundling.AbstractArchiveTask
import java.util.zip.ZipFile

/**
 * Keeps Dokka's offline links stable while packaging one copy of each used asset in Maven documentation.
 * Only the publication JARs use these copy rules. The generated site and documentation sources stay intact.
 */
internal object DokkaPublicationAssets {
    private val textExtensions = setOf("html", "js", "css", "json")

    private val replacements =
        mapOf(
            "jquery/jquery-ui.min.js" to "jquery/jquery-ui.js",
            "jquery/jquery-ui.min.css" to "jquery/jquery-ui.css",
        )

    private val unused =
        setOf(
            "jquery/external/jquery/jquery.js",
            "jquery/jquery-ui.structure.css",
            "jquery/jquery-ui.structure.min.css",
            "ui-kit/fonts/inter-latin-400-italic.woff",
            "ui-kit/fonts/inter-latin-400-italic.woff2",
        )

    private val checkedAssets =
        buildSet {
            addAll(unused)
            addAll(replacements.keys)
            addAll(replacements.values)
        }

    /**
     * Vanniktech prefixes the task name with the publication target on multiplatform projects.
     */
    internal fun configure(project: Project) {
        project.tasks
            .withType(AbstractArchiveTask::class.java)
            .matching { it.name.endsWith("dokkaJavadocJar", ignoreCase = true) }
            .configureEach {
                exclude(unused + replacements.values)
                filesMatching(replacements.keys) {
                    path = replacements.getValue(path)
                }
                val archive = archiveFile
                doLast {
                    ZipFile(archive.get().asFile).use(::verifyLinks)
                }
            }
    }

    private fun verifyLinks(zip: ZipFile) {
        // A template upgrade can start using an omitted resource or stop supplying a minified equivalent.
        val absent = checkedAssets.filter { zip.getEntry(it) == null }
        val references =
            absent.associateWith { asset ->
                val path = Regex.escape(asset.substringAfter('/'))
                Regex("$path(?![a-zA-Z0-9_.-])")
            }
        for (entry in zip.entries()) {
            if (entry.name.substringAfterLast('.') !in textExtensions) continue
            val text =
                zip
                    .getInputStream(entry)
                    .bufferedReader()
                    .use { it.readText() }
                    .replace("\\/", "/")
            for ((asset, link) in references) {
                check(link.containsMatchIn(text).not()) {
                    "Dokka page ${entry.name} references $asset missing from ${zip.name}."
                }
            }
        }
    }
}
