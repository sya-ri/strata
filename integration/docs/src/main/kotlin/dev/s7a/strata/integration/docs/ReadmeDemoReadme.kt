package dev.s7a.strata.integration.docs

/**
 * Replaces the unique README demo region, rejecting missing or duplicate anchors. File I/O belongs to the caller.
 */
internal object ReadmeDemoReadme {
    private const val BEGIN = "<!-- strata-readme-demo:start -->"
    private const val END = "<!-- strata-readme-demo:end -->"

    /**
     * Fixed public entry point linking the animation, static walkthrough, and complete compiled final example.
     */
    val region: String = render("docs/readme-demo/demo.gif", "")

    /**
     * Absolute image and source links for project descriptions outside the GitHub repository.
     */
    val projectRegion: String =
        render(
            "https://raw.githubusercontent.com/sya-ri/strata/master/docs/readme-demo/demo.gif",
            "https://github.com/sya-ri/strata/blob/master/",
        )

    private fun render(
        image: String,
        sourcePrefix: String,
    ): String =
        """
        [![Kotlin layout code beside a scrolling list of player names, roles and Invite buttons]($image)](${sourcePrefix}docs/readme-demo/README.md)

        The [walkthrough](${sourcePrefix}docs/readme-demo/README.md) shows how to align the Invite buttons and link a scrollbar to the list in [ScrollPlayersExample.kt](${sourcePrefix}${ReadmeDemoSource.DIRECTORY}/ScrollPlayersExample.kt).
        """.trimIndent() + "\n"

    /**
     * Replaces the owned interior, preserving the exact prefix and suffix, including line endings.
     */
    fun replace(source: String): String {
        require(source.split(BEGIN).size == 2 && source.split(END).size == 2) { "README demo anchors must be unique." }
        val start = source.indexOf(BEGIN)
        val end = source.indexOf(END)
        require(start < end) { "README demo anchors must be ordered." }
        require((start == 0 || source[start - 1] == '\n') && source[start + BEGIN.length] == '\n') { "README demo begin marker must be standalone." }
        require(source[end - 1] == '\n' && (end + END.length == source.length || source[end + END.length] == '\n')) { "README demo end marker must be standalone." }
        return source.take(start + BEGIN.length) + "\n" + region + source.substring(end)
    }
}
