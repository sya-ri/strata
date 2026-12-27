package dev.s7a.strata.integration.docs

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path

/**
 * Verifies Dokka entrypoints, HTML links, source receipts, and legacy-snapshot isolation in temporary staged sites.
 */
internal class PagesStagingCheckerTest {
    @TempDir
    lateinit var temporaryRoot: Path

    @Test
    fun inventoriesEveryDemoAndAssetAndChecksNestedRelativeLinks() {
        val (project, site) = createBaseTrees("web-demos")
        writeDemoFiles(site)
        val inventory = writeInventory(project, site)
        PagesStagingChecker.check(project, site, inventory)
        assertTrue(Files.readAllLines(inventory).containsAll(listOf("/demos/counter/index.html", "/demos/app.js", "/demos/styles.css", "/demos/pages.txt")))
        Files.delete(site.resolve("demos/app.js"))
        assertThrows(IllegalArgumentException::class.java) { PagesStagingChecker.check(project, site, writeInventory(project, site)) }
    }

    @Test
    fun mapsPublicApiAndDemoUrlsBackToTheirStagingDirectories() {
        val (project, site) = createBaseTrees("published-layout")
        writeDemoFiles(site)
        Files.writeString(project.resolve("README.md"), "${PAGES_BASE}api/module.html ${SITE}demos/counter/ ${SITE}guides/installation.html")
        writeStagedFile(
            site,
            "index.html",
            """
            <h1 id="root">API</h1>
            <a href="${SITE}demos/">Demos</a>
            <a href="${SITE}reference/components.html#row">Components</a>
            <a href="/api/runtime/core/index.html#core">Core</a>
            """.trimIndent(),
        )
        writeStagedFile(site, "runtime/core/index.html", "<h1 id='core'>Core</h1><a href='${PAGES_BASE}api/module.html#entry'>API</a>")
        writeStagedFile(site, "api/module.html", "<h1 id='entry'>API module</h1><a href='/demos/'>Demos</a>")
        writeStagedFile(site, "demos/index.html", "<a href='/'>Strata</a><a href='/api/#root'>API</a>")
        val inventory = writeInventory(project, site)
        PagesStagingChecker.check(project, site, inventory)
        val paths = Files.readAllLines(inventory)
        assertTrue(paths.containsAll(listOf("/api/module.html", "/runtime/core/index.html", "/demos/index.html", "/demos/counter/")))
        assertTrue(paths.none { path -> path.startsWith("/guides/") || path.startsWith("/reference/") })
        writeStagedFile(site, "api/module.html", "<h1>Missing anchor</h1>")
        val failure = assertThrows(IllegalArgumentException::class.java) { PagesStagingChecker.check(project, site, inventory) }
        assertTrue(failure.message.orEmpty().contains("#entry"))
    }

    @Test
    fun skipsInstalledNpmPackagesButChecksTheSitesOwnSources() {
        val (project, site) = createBaseTrees("npm")
        val path = "integration/docs/site"
        val link = "${SITE}demos/missing/"
        writeStagedFile(project, "$path/node_modules/library/README.md", link)
        PagesStagingChecker.check(project, site, writeInventory(project, site))
        writeStagedFile(project, "$path/README.md", link)
        val failure = assertThrows(IllegalArgumentException::class.java) { PagesStagingChecker.check(project, site, writeInventory(project, site)) }
        assertTrue(failure.message.orEmpty().contains("/demos/missing/"))
    }

    @Test
    fun rejectsMissingDeclaredDemoAndStaleUnlistedHtml() {
        val (project, site) = createBaseTrees("web-manifest")
        writeDemoFiles(site)
        Files.delete(site.resolve("demos/counter/index.html"))
        assertThrows(IllegalArgumentException::class.java) { writeInventory(project, site) }
        writeDemoFiles(site)
        writeStagedFile(site, "demos/retired/index.html", "<h1>Retired</h1>")
        assertThrows(IllegalArgumentException::class.java) { writeInventory(project, site) }
    }

    @Test
    fun demoLinksRemainContainedInTheirReleaseSnapshot() {
        val (project, site) = createBaseTrees("web-release")
        writeDemoFiles(site)
        writeStagedFile(site, "demos/counter/index.html", "<a href='../../../index.html'>Wrong API root</a>")
        assertThrows(IllegalArgumentException::class.java) { PagesStagingChecker.check(project, site, writeInventory(project, site)) }
    }

    private fun writeDemoFiles(site: Path) {
        writeStagedFile(site, "demos/pages.txt", "index.html\ncounter/index.html\n")
        writeStagedFile(site, "demos/index.html", "<a href='counter/'>Counter</a><a href='../index.html'>API</a>")
        writeStagedFile(site, "demos/counter/index.html", "<a href='../'>Demos</a><a href='../../index.html'>API</a><script src='../app.js'></script><link href='../styles.css' rel='stylesheet'>")
        writeStagedFile(site, "demos/app.js", "window.demo = true;")
        writeStagedFile(site, "demos/styles.css", "body { color: black; }")
    }

    @Test
    fun acceptsDokkaWithoutGuideAndDiscoversNestedModuleEntrypoints() {
        val (project, site) = createBaseTrees("dokka")
        Files.writeString(
            project.resolve("README.md"),
            "$PAGES_BASE ${PAGES_BASE}api/index.html#api",
        )
        writeStagedFile(
            site,
            "index.html",
            """
            <h1 id="main">Strata API</h1>
            <a href="api/index.html#api">API</a>
            <a href="runtime\core/index.html">Core</a>
            <a href="https://github.com/sya-ri/strata/blob/master/docs/components.md">Components</a>
            """.trimIndent(),
        )
        writeStagedFile(
            site,
            "api/index.html",
            """
            <h1 id="api">API</h1><a name="entry"></a><a href="#entry">Entry</a>
            <a href="../index.html#main">Home</a>
            <img src="../images/logo.svg">
            <script src="../scripts/main.js"></script>
            <link href="../styles/main.css?theme=light&amp;version=1" rel="stylesheet">
            """.trimIndent(),
        )
        writeStagedFile(site, "runtime/core/index.html", "<h1>Core</h1><a href='../../index.html#main'>Home</a>")
        writeStagedFile(site, "images/logo.svg", "<svg></svg>")
        writeStagedFile(site, "scripts/main.js", "window.loaded = true;")
        writeStagedFile(site, "styles/main.css", "body { color: black; }")
        val inventory = writeInventory(project, site)

        PagesStagingChecker.check(project, site, inventory)
        assertEquals(
            listOf("/", "/api/index.html", "/index.html", "/runtime/core/index.html", "/source-receipt.json", "/source-revision.txt"),
            Files.readAllLines(inventory),
        )
    }

    @Test
    fun rejectsSourceReceiptWithAnotherRevision() {
        val (project, site) = createBaseTrees("receipt-revision")
        writeSourceEvidence(site, receiptRevision = "v0.1.1")
        val inventory = writeInventory(project, site)

        val failure =
            assertThrows(IllegalArgumentException::class.java) {
                PagesStagingChecker.check(project, site, inventory)
            }
        assertTrue(failure.message.orEmpty().contains("differs from source-revision.txt"))
    }

    @Test
    fun rejectsSourceReceiptWithAbbreviatedCommit() {
        val (project, site) = createBaseTrees("receipt-commit")
        Files.writeString(
            site.resolve("source-receipt.json"),
            "{\"commit\":\"${SOURCE_COMMIT.take(12)}\",\"revision\":\"v0.1.0\"}\n",
        )
        val inventory = writeInventory(project, site)

        val failure =
            assertThrows(IllegalArgumentException::class.java) {
                PagesStagingChecker.check(project, site, inventory)
            }
        assertTrue(failure.message.orEmpty().contains("source receipt is not canonical"))
    }

    @Test
    fun rejectsMissingSourceReceipt() {
        val (project, site) = createBaseTrees("missing-receipt")
        Files.delete(site.resolve("source-receipt.json"))
        val inventory = writeInventory(project, site)

        val failure =
            assertThrows(IllegalArgumentException::class.java) {
                PagesStagingChecker.check(project, site, inventory)
            }
        assertTrue(failure.message.orEmpty().contains("/source-receipt.json"))
    }

    @Test
    fun rejectsDirectoryTargetWithoutItsIndex() {
        val (project, site) = createBaseTrees("missing-index")
        Files.writeString(project.resolve("README.md"), "${PAGES_BASE}api/")
        Files.createDirectories(site.resolve("api"))
        val inventory = writeInventory(project, site)

        assertThrows(IllegalArgumentException::class.java) {
            PagesStagingChecker.check(project, site, inventory)
        }
    }

    @Test
    fun rejectsSourceLinksAdvertisingMarkdownOnPages() {
        val (project, site) = createBaseTrees("markdown-source")
        writeStagedFile(site, "text.md", "# Present")

        listOf("text.md", "older/../text.md", "older/%2e%2e/text.md").forEach { target ->
            Files.writeString(project.resolve("README.md"), "$PAGES_BASE$target#present")
            val failure =
                assertThrows(IllegalArgumentException::class.java) {
                    writeInventory(project, site)
                }
            assertTrue(failure.message.orEmpty().contains("Reader Markdown must link to GitHub"))
        }
    }

    @Test
    fun ignoresOldUrlsInNestedWorktreesButChecksTheSameUrlInActiveSources() {
        val (project, site) = createBaseTrees("nested-worktree")
        val oldSource = project.resolve("tools/.worktrees/previous/docs/README.md")
        Files.createDirectories(oldSource.parent)
        val oldLink = "${PAGES_BASE}guide/components.md"
        Files.writeString(oldSource, oldLink)
        val inventory = writeInventory(project, site)

        PagesStagingChecker.check(project, site, inventory)

        Files.writeString(project.resolve("README.md"), oldLink)
        val failure =
            assertThrows(IllegalArgumentException::class.java) {
                writeInventory(project, site)
            }
        assertTrue(failure.message.orEmpty().contains("Reader Markdown must link to GitHub"))
    }

    @Test
    fun rejectsHtmlLinksToMarkdownEvenWhenTheFileExists() {
        val (project, site) = createBaseTrees("markdown-html")
        writeStagedFile(site, "index.html", "<a href='api/index.html'>API</a>")
        writeStagedFile(site, "api/index.html", "<a href='../text.md#present'>Text</a>")
        writeStagedFile(site, "text.md", "# Present")
        val inventory = writeInventory(project, site)

        val failure =
            assertThrows(IllegalArgumentException::class.java) {
                PagesStagingChecker.check(project, site, inventory)
            }
        assertTrue(failure.message.orEmpty().contains("Reader Markdown must link to GitHub"))
    }

    @Test
    fun rejectsHtmlHeadingWithoutAnExplicitAnchor() {
        val (project, site) = createBaseTrees("missing-anchor")
        Files.writeString(site.resolve("index.html"), "<h1>Present</h1><a href='#present'>Missing anchor</a>")
        val inventory = writeInventory(project, site)

        val failure =
            assertThrows(IllegalArgumentException::class.java) {
                PagesStagingChecker.check(project, site, inventory)
            }
        assertTrue(failure.message.orEmpty().contains("#present"))
    }

    @Test
    fun rejectsMissingAssetInALinkedModuleEntrypoint() {
        val (project, site) = createBaseTrees("missing-image")
        writeStagedFile(site, "index.html", "<a href='runtime/core/index.html'>Core</a>")
        writeStagedFile(site, "runtime/core/index.html", "<img src='../../images/missing.png'>")
        val inventory = writeInventory(project, site)

        val failure =
            assertThrows(IllegalArgumentException::class.java) {
                PagesStagingChecker.check(project, site, inventory)
            }
        assertTrue(failure.message.orEmpty().contains("images/missing.png"))
    }

    @Test
    fun rejectsInvalidRootRelativeAndSameOriginTargetsBeforeSiteAssembly() {
        val (project, site) = createBaseTrees("host-root-link")
        listOf(
            "http://strata.s7a.dev/api/",
            "https://strata.s7a.dev:8443/demos/",
            "/images/missing.png",
            "/outside/index.html",
            "/guides/installation.md",
            "${SITE}guides/installation.md",
            "${SITE}guides/%2e%2e/outside.html",
            "${PAGES_BASE}../outside.html",
            "${PAGES_BASE}demos/counter/",
            "/demos/%2e%2e/index.html",
            "/api/%2Foutside.html",
        ).forEach { target ->
            Files.writeString(site.resolve("index.html"), "<a href='$target'>Invalid link</a>")
            assertThrows(IllegalArgumentException::class.java) { writeInventory(project, site) }
        }
    }

    @Test
    fun rejectsMissingHtmlLinkTarget() {
        val (project, site) = createBaseTrees("missing-html-link")
        Files.writeString(site.resolve("index.html"), "<a href=\"missing.html\">Missing</a>")
        val inventory = writeInventory(project, site)

        val failure =
            assertThrows(IllegalArgumentException::class.java) {
                PagesStagingChecker.check(project, site, inventory)
            }
        assertTrue(failure.message.orEmpty().contains("missing.html"))
    }

    @Test
    fun rejectsLeftoverCurrentGuideWithRegenerationDiagnostic() {
        val (project, site) = createBaseTrees("leftover-guide")
        writeStagedFile(site, "guide/index.html", "<h1>Old reader guides</h1>")

        val failure =
            assertThrows(IllegalArgumentException::class.java) {
                writeInventory(project, site)
            }
        assertTrue(failure.message.orEmpty().contains("clean generated output and regenerate"))
    }

    @Test
    fun preservesLegacyReleaseSnapshotsWithoutInspectingTheirReaderGuides() {
        val (project, site) = createBaseTrees("legacy-snapshot")
        val legacyContent = "<a href='guide/missing.md#absent'>Legacy reader guide</a>"
        Files.writeString(project.resolve("README.md"), "${PAGES_BASE}older/0.1.0/guide/components.md#row")
        writeStagedFile(site, "index.html", "<a href='older/0.1.0/index.html'>Previous release</a>")
        writeStagedFile(site, "older/0.1.0/index.html", legacyContent)
        writeStagedFile(site, "older/0.1.0/guide/components.md", "# Components")
        val inventory = writeInventory(project, site)

        PagesStagingChecker.check(project, site, inventory)
        assertTrue(Files.readAllLines(inventory).contains("/older/0.1.0/index.html"))
        assertTrue(Files.readAllLines(inventory).contains("/older/0.1.0/guide/components.md"))
        assertEquals(legacyContent, Files.readString(site.resolve("older/0.1.0/index.html")))
    }

    @Test
    fun rejectsMissingDirectlyAdvertisedReleaseTargets() {
        val (project, site) = createBaseTrees("missing-release")
        val target = "older/not-a-version/missing.html"
        listOf(false, true).forEach { advertiseInHtml ->
            Files.writeString(project.resolve("README.md"), if (advertiseInHtml) "# Project" else "$PAGES_BASE$target")
            Files.writeString(site.resolve("index.html"), if (advertiseInHtml) "<a href='$target'>Release</a>" else "<h1>API</h1>")
            val inventory = writeInventory(project, site)

            val failure =
                assertThrows(IllegalArgumentException::class.java) {
                    PagesStagingChecker.check(project, site, inventory)
                }
            assertTrue(failure.message.orEmpty().contains(target))
        }
    }

    @Test
    fun rejectsAdvertisedReleaseWithSymbolicAncestryWhenSupported() {
        val (project, site) = createBaseTrees("symbolic-release")
        val externalSnapshot = Files.createDirectories(temporaryRoot.resolve("external-snapshot"))
        Files.writeString(externalSnapshot.resolve("index.html"), "<h1>External release</h1>")
        Files.createDirectories(site.resolve("older"))
        TestSymbolicLinks.create(site.resolve("older/0.1.0"), externalSnapshot)
        Files.writeString(project.resolve("README.md"), "${PAGES_BASE}older/0.1.0/index.html")
        val inventory = writeInventory(project, site)
        val failure =
            assertThrows(IllegalArgumentException::class.java) {
                PagesStagingChecker.check(project, site, inventory)
            }
        assertTrue(failure.message.orEmpty().contains("symbolic ancestry"))
    }

    @Test
    fun rejectsEncodedPathTraversalOutsideStagedSite() {
        val (project, site) = createBaseTrees("path-traversal")
        val inventory = writeInventory(project, site)
        Files.writeString(site.parent.resolve("outside.html"), "<h1>Outside</h1>")

        listOf("%2e%2e/outside.html", "older/0.1.0/%2e%2e/%2e%2e/%2e%2e/outside.html").forEach { target ->
            Files.writeString(site.resolve("index.html"), "<a href='$target'>Outside</a>")
            val failure =
                assertThrows(IllegalArgumentException::class.java) {
                    PagesStagingChecker.check(project, site, inventory)
                }
            assertTrue(failure.message.orEmpty().contains("escapes the deployed site"))
        }
    }

    @Test
    fun checksLinkedHtmlAnchorsWithoutRecursivelyCrawlingPackagePages() {
        val (project, site) = createBaseTrees("bounded-html-check")
        writeStagedFile(site, "index.html", "<a href='api/index.html'>API</a>")
        writeStagedFile(site, "api/index.html", "<a href='package.html#types'>Package</a>")
        writeStagedFile(site, "api/package.html", "<h1 id='types'>Types</h1><a href='not-crawled.html'>Child</a>")
        val inventory = writeInventory(project, site)

        PagesStagingChecker.check(project, site, inventory)
        assertTrue(Files.readAllLines(inventory).contains("/api/package.html").not())
    }

    @Test
    fun ignoresTemplatedPagesUrlPrefix() {
        val (project, site) = createBaseTrees("templated-pages-url")
        Files.writeString(project.resolve("README.md"), $$"$${PAGES_BASE}older/${version}/")
        val inventory = writeInventory(project, site)

        PagesStagingChecker.check(project, site, inventory)
        assertTrue(Files.readAllLines(inventory).none { path -> path.startsWith("/older/") })
    }

    @Test
    fun ignoresBashParameterExpansionInPagesUrlPrefix() {
        val (project, site) = createBaseTrees("bash-parameter-pages-url")
        Files.writeString(
            project.resolve("workflow.yml"),
            $$"pages_base=\"$${PAGES_BASE}older/${previous_tag#v}\"",
        )
        val inventory = writeInventory(project, site)

        PagesStagingChecker.check(project, site, inventory)
        assertTrue(Files.readAllLines(inventory).none { path -> path.startsWith("/older/") })
    }

    private fun createBaseTrees(name: String): Pair<Path, Path> {
        val project = Files.createDirectories(temporaryRoot.resolve("$name-project"))
        Files.writeString(project.resolve("README.md"), "# Project")
        val site = Files.createDirectories(temporaryRoot.resolve("$name-site"))
        Files.writeString(site.resolve("index.html"), "<h1 id=\"api\">API</h1>")
        writeSourceEvidence(site)
        return project to site
    }

    private fun writeSourceEvidence(
        site: Path,
        revision: String = "v0.1.0",
        receiptRevision: String = revision,
    ) {
        Files.writeString(site.resolve("source-revision.txt"), "$revision\n")
        Files.writeString(
            site.resolve("source-receipt.json"),
            "{\"commit\":\"$SOURCE_COMMIT\",\"revision\":\"$receiptRevision\"}\n",
        )
    }

    private fun writeInventory(
        project: Path,
        site: Path,
    ): Path =
        site.resolve("pages-public-urls.txt").also { inventory ->
            PagesPublicUrlInventory.write(project, site, inventory)
        }

    private fun writeStagedFile(
        site: Path,
        relative: String,
        content: String,
    ) {
        val file = site.resolve(relative)
        Files.createDirectories(file.parent)
        Files.writeString(file, content)
    }

    private companion object {
        private const val SITE = "https://strata.s7a.dev/"
        private const val PAGES_BASE = "${SITE}api/"
        private const val SOURCE_COMMIT = "0123456789abcdef0123456789abcdef01234567"
    }
}
