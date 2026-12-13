package dev.s7a.strata.text

/**
 * Bounded diagnostic preview. Shared text may expand to exponentially more output than its stored nodes.
 * Rendering, equality and hashing never depend on this representation.
 */
internal class UiTextDescription {
    private val output = StringBuilder()
    private var remaining = 4096

    /**
     * Builds one description, keeping normal labels in their original data-class format.
     */
    fun describe(text: UiText): String {
        append(text, 0)
        return output.toString()
    }

    private fun append(
        text: UiText,
        depth: Int,
    ) {
        remaining--
        if (remaining < 0 || 32 <= depth) {
            output.append("…")
            return
        }
        when (text) {
            is UiText.Literal, is UiText.Platform -> {
                output.append(text)
            }

            is UiText.WithFont -> {
                output.append("WithFont(text=")
                append(text.text, depth + 1)
                output.append(", font=").append(text.font).append(")")
            }

            is UiText.Concatenated -> {
                output.append("Concatenated(parts=")
                appendList(text.parts) { append(it, depth + 1) }
                output.append(")")
            }

            is UiText.Translated -> {
                output.append("Translated(key=").append(text.key).append(", arguments=")
                appendList(text.arguments) { appendArgument(it, depth + 1) }
                output.append(", fallback=").append(text.fallback).append(")")
            }
        }
    }

    private fun appendArgument(
        argument: UiTextArgument,
        depth: Int,
    ) {
        if (argument is UiTextArgument.Text) {
            output.append("Text(value=")
            append(argument.value, depth)
            output.append(")")
        } else {
            remaining--
            output.append(argument)
        }
    }

    private inline fun <T> appendList(
        values: List<T>,
        appendValue: (T) -> Unit,
    ) {
        output.append("[")
        for ((index, value) in values.withIndex()) {
            if (0 < index) output.append(", ")
            if (remaining <= 0 || 65_536 <= output.length) {
                output.append("…")
                break
            }
            appendValue(value)
        }
        output.append("]")
    }
}
