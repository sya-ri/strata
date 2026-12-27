package dev.s7a.strata.integration.docs

import java.net.URI
import java.nio.charset.StandardCharsets
import java.nio.file.FileVisitResult
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Path
import java.nio.file.SimpleFileVisitor
import java.nio.file.StandardOpenOption
import java.nio.file.attribute.BasicFileAttributes

/**
 * Inventories public API and demo links against the Dokka tree before Pages assembly.
 */
internal object PagesPublicUrlInventory {
    /**
     * Writes one relative-URL-per-line inventory from repository links and staged Dokka entrypoints.
     *
     * @param args repository root, staged Pages root, and output file.
     */
    @JvmStatic
    fun main(args: Array<String>) {
        require(args.size == 3) { "Pages URL inventory requires repository, staged-site, and output paths." }
        write(Path.of(args[0]), Path.of(args[1]), Path.of(args[2]))
    }

    /**
     * Writes the exact deterministic inventory with LF encoding and one terminal newline.
     *
     * @param projectRoot trusted repository root.
     * @param siteRoot staged Dokka root, including demos and older releases.
     * @param outputFile inventory destination inside [siteRoot].
     */
    internal fun write(
        projectRoot: Path,
        siteRoot: Path,
        outputFile: Path,
    ) {
        val site = siteRoot.toAbsolutePath().normalize()
        val output = outputFile.toAbsolutePath().normalize()
        require(output.startsWith(site)) { "Pages URL inventory must remain inside the staged site." }
        ShowcasePaths.requireSafeSegments(output, "Pages URL inventory")
        val content = expected(projectRoot, site).joinToString(separator = "\n", postfix = "\n")
        Files.writeString(
            output,
            content,
            StandardCharsets.UTF_8,
            StandardOpenOption.CREATE,
            StandardOpenOption.TRUNCATE_EXISTING,
            StandardOpenOption.WRITE,
        )
    }

    /**
     * Computes required public relative URLs from checked source literals and the Dokka root's HTML links.
     *
     * Reads current output synchronously and includes directly advertised snapshot files without traversing their contents.
     * Rejects leftover reader-guide output and links that advertise Markdown as Pages documents.
     *
     * @param projectRoot trusted repository root.
     * @param siteRoot staged Dokka root, including demos and older releases.
     * @return sorted unique paths relative to the staging root, beginning with `/`.
     */
    internal fun expected(
        projectRoot: Path,
        siteRoot: Path,
    ): List<String> {
        val project = projectRoot.toAbsolutePath().normalize()
        val site = siteRoot.toAbsolutePath().normalize()
        ShowcasePaths.requireDirectory(project, "Pages source repository")
        ShowcasePaths.requireDirectory(site, "staged Pages root")
        require(Files.exists(site.resolve(GUIDE_DIRECTORY), LinkOption.NOFOLLOW_LINKS).not()) {
            "Legacy Pages guide output remains; clean generated output and regenerate the Dokka API site."
        }
        return buildSet {
            add("/")
            add("/index.html")
            add("/source-receipt.json")
            add("/source-revision.txt")
            addAll(hardCodedPublicPaths(project))
            addAll(PagesStagingChecker.rootEntrypointPaths(site))
            addAll(WebDemoInventory.paths(site))
        }.sorted()
    }

    /**
     * Maps one public relative URL to its staged file path.
     *
     * @param publicPath path beginning with `/`, without a query or fragment.
     * @return contained relative file path, with directory URLs mapped to `index.html`.
     */
    internal fun stagedRelativePath(publicPath: String): String {
        require(publicPath.startsWith('/')) { "Pages public path must begin with '/': $publicPath" }
        require(publicPath.contains('?').not() && publicPath.contains('#').not()) {
            "Pages public path must not contain a query or fragment: $publicPath"
        }
        val relative = publicPath.removePrefix("/")
        val normalized = Path.of(relative).normalize()
        val snapshotTarget = normalized.startsWith(RELEASES_DIRECTORY) && 2 < normalized.nameCount
        require(snapshotTarget || publicPath.endsWith(MARKDOWN_SUFFIX, ignoreCase = true).not()) {
            "Reader Markdown must link to GitHub, not a Pages document: $publicPath"
        }
        return if (relative.isEmpty() || relative.endsWith('/')) "$relative$INDEX_FILE" else relative
    }

    /**
     * Maps an absolute or root-relative link to the tree checked before VitePress assembly.
     * Dokka moves under `/api/`, while current demos keep their `/demos/` prefix.
     * External links and reader pages have no file here. The assembled site checks reader links.
     */
    internal fun stagedPath(uri: URI): String? {
        val hasOrigin = uri.isAbsolute || uri.rawAuthority != null
        if (hasOrigin && isPagesOrigin(uri).not()) return null
        val path = uri.path.orEmpty().ifEmpty { "/" }
        val staged =
            when {
                path == API_ROOT -> "/"
                path.startsWith("$API_ROOT/") -> path.removePrefix(API_ROOT)
                path == DEMOS_ROOT -> "$DEMOS_ROOT/"
                path.startsWith("$DEMOS_ROOT/") -> path
                else -> null
            }
        if (staged == null) {
            require(path.endsWith(MARKDOWN_SUFFIX, ignoreCase = true).not()) {
                "Reader Markdown must link to GitHub, not a Pages document: $uri"
            }
            require(path.removePrefix("/").isEmpty() || (hasOrigin && READER_PATH.matches(path))) { "Invalid Pages reader path: $uri" }
            return null
        }
        stagedRelativePath(staged)
        require(UNSAFE_PATH.containsMatchIn(path).not()) { "Staged Pages link escapes the deployed site: $uri" }
        require(path != "$API_ROOT$DEMOS_ROOT" && path.startsWith("$API_ROOT$DEMOS_ROOT/").not()) {
            "Current demos are published under $DEMOS_ROOT/: $uri"
        }
        return staged
    }

    private fun isPagesOrigin(uri: URI): Boolean {
        if (uri.host.equals(PAGES_HOST, ignoreCase = true).not()) return false
        require(uri.scheme == null || DocumentationUriScheme.decode(uri.scheme) == DocumentationUriScheme.HTTPS) {
            "Unexpected Pages scheme: $uri"
        }
        require(uri.userInfo == null && (uri.port == -1 || uri.port == 443)) { "Unexpected Pages authority: $uri" }
        return true
    }

    private fun hardCodedPublicPaths(projectRoot: Path): Set<String> =
        sourceFiles(projectRoot)
            .flatMap { path ->
                PAGES_URL
                    .findAll(Files.readString(path, StandardCharsets.UTF_8))
                    .mapNotNull { match -> stagedPath(URI(match.value)) }
            }.toSet()

    private fun sourceFiles(projectRoot: Path): List<Path> {
        val files = ArrayList<Path>()
        Files.walkFileTree(
            projectRoot,
            object : SimpleFileVisitor<Path>() {
                override fun preVisitDirectory(
                    directory: Path,
                    attributes: BasicFileAttributes,
                ): FileVisitResult {
                    val excluded =
                        directory != projectRoot &&
                            (directory.fileName.toString() in EXCLUDED_DIRECTORIES || Files.isSymbolicLink(directory))
                    return if (excluded) FileVisitResult.SKIP_SUBTREE else FileVisitResult.CONTINUE
                }

                override fun visitFile(
                    file: Path,
                    attributes: BasicFileAttributes,
                ): FileVisitResult {
                    val extension = file.fileName.toString().substringAfterLast('.', missingDelimiterValue = "")
                    if (attributes.isRegularFile && Files.isSymbolicLink(file).not() && extension in CHECKED_EXTENSIONS) {
                        files.add(file)
                    }
                    return FileVisitResult.CONTINUE
                }
            },
        )
        return files.sorted()
    }

    private val CHECKED_EXTENSIONS =
        setOf("gradle", "html", "java", "json", "kt", "kts", "md", "properties", "toml", "txt", "xml", "yaml", "yml")
    private val EXCLUDED_DIRECTORIES = setOf(".git", ".gradle", ".worktrees", "build", "node_modules", "out")
    private val PAGES_URL =
        Regex(
            """https://strata\.s7a\.dev/(?:[A-Za-z0-9._~%+-]+/)*[A-Za-z0-9._~%+-]*(?:#[A-Za-z0-9._~-]+)?(?=[\s"'`),;<>\]}]|$)""",
        )
    private val READER_PATH = Regex("""/(?:[A-Za-z0-9_-]+/)*(?:[A-Za-z0-9_-][A-Za-z0-9._-]*\.html)?""")
    private val UNSAFE_PATH = Regex("""//|\\|/\.\.?(?:/|$)""")
    private const val PAGES_HOST = "strata.s7a.dev"
    private const val API_ROOT = "/api"
    private const val DEMOS_ROOT = "/demos"
    private const val GUIDE_DIRECTORY = "guide"
    private const val RELEASES_DIRECTORY = "older"
    private const val MARKDOWN_SUFFIX = ".md"
    private const val INDEX_FILE = "index.html"
}
