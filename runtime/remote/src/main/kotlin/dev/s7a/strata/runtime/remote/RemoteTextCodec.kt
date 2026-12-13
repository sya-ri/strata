package dev.s7a.strata.runtime.remote

import dev.s7a.strata.projection.ProjectionFields
import dev.s7a.strata.projection.ProjectionValue
import dev.s7a.strata.resource.ResourceId
import dev.s7a.strata.text.TranslationFallback
import dev.s7a.strata.text.UiText
import dev.s7a.strata.text.UiTextArgument
import java.nio.charset.CharacterCodingException

/**
 * Portable unresolved text preserving translation arguments and resource-pack font selection.
 * Opaque platform payloads require an explicit application extension and are rejected here.
 */
public object RemoteTextCodec {
    private val defaultLimits = RemoteLimits()

    /**
     * Encodes portable text after flattening concatenations and redundant font wrappers.
     * Non-finite numeric arguments use their printable string form on the wire.
     * Unsupported payloads and excessive normalized structure report a [RemoteProtocolException].
     */
    public fun encode(text: UiText): ProjectionValue = if (text is UiText.Literal) fields(TextKind.Literal, ProjectionValue.Text(text.value)) else Encoder(defaultLimits).encode(text, 0)

    /**
     * Returns a detached value only if it fits the standalone value codec under [limits].
     * The surrounding declaration and message still have independent aggregate admission checks.
     */
    public fun encodeOrNull(
        text: UiText,
        limits: RemoteLimits = defaultLimits,
    ): ProjectionValue? =
        try {
            val encoded = Encoder(limits).encode(text, 0)
            RemoteValueCodec(limits).encode(encoded)
            encoded
        } catch (_: IllegalArgumentException) {
            null
        } catch (_: CharacterCodingException) {
            null
        }

    /**
     * Decodes a complete portable text value, rejecting malformed or unsupported variants.
     */
    public fun decode(value: ProjectionValue): UiText = decode(value, 0)

    /**
     * One traversal budget covers all wrappers, concatenated parts and translation arguments.
     */
    private class Encoder(
        private val limits: RemoteLimits,
    ) {
        private val budget = RemoteWorkBudget(limits)

        /**
         * Only irreducible text boundaries consume recursion depth.
         */
        fun encode(
            original: UiText,
            depth: Int,
        ): ProjectionValue {
            if (64 <= depth) excessive()
            return when (val text = compact(original)) {
                is UiText.Literal -> {
                    fields(TextKind.Literal, ProjectionValue.Text(text.value))
                }

                is UiText.WithFont -> {
                    fields(TextKind.Font, ProjectionValue.Text(text.font.namespace), ProjectionValue.Text(text.font.path), encode(text.text, depth + 1))
                }

                is UiText.Concatenated -> {
                    fields(TextKind.Concatenation, ProjectionValue.Sequence(parts(text, depth + 1)))
                }

                is UiText.Translated -> {
                    if (limits.collectionEntries < text.arguments.size) excessive()
                    val fallback =
                        when (val policy = text.fallback) {
                            TranslationFallback.UseKey -> ProjectionValue.Absent
                            is TranslationFallback.Literal -> ProjectionValue.Text(policy.value)
                        }
                    val arguments =
                        text.arguments.map {
                            budget.visit()
                            argument(it, depth + 1)
                        }
                    fields(TextKind.Translation, ProjectionValue.Text(text.key), fallback, ProjectionValue.Sequence(arguments))
                }

                is UiText.Platform -> {
                    throw RemoteProtocolException(RemoteFailure.UnsupportedType, "Opaque platform text needs an installed remote text extension.")
                }
            }
        }

        private fun compact(original: UiText): UiText {
            var text = original
            var font: ResourceId? = null
            while (true) {
                budget.visit()
                val next =
                    when (text) {
                        is UiText.WithFont -> {
                            font = text.font
                            text.text
                        }

                        is UiText.Concatenated -> {
                            text.parts.singleOrNull()
                        }

                        else -> {
                            null
                        }
                    }
                text = next ?: break
            }
            return if (font == null) text else UiText.WithFont(text, font)
        }

        private fun parts(
            text: UiText.Concatenated,
            depth: Int,
        ): List<ProjectionValue> {
            val result = ArrayList<ProjectionValue>()
            val pending = ArrayDeque<Iterator<UiText>>()
            pending.addLast(text.parts.iterator())
            while (pending.isNotEmpty()) {
                val iterator = pending.last()
                if (iterator.hasNext().not()) {
                    pending.removeLast()
                    continue
                }
                val next = iterator.next()
                if (next is UiText.Concatenated) {
                    budget.visit()
                    pending.addLast(next.parts.iterator())
                } else {
                    if (limits.collectionEntries <= result.size) excessive()
                    result += encode(next, depth)
                }
            }
            return result
        }

        private fun excessive(): Nothing = throw RemoteProtocolException(RemoteFailure.ResourceLimit, "Portable text exceeds its structural budget.")

        private fun number(
            kind: ArgumentKind,
            value: Double,
        ): ProjectionValue = if (value.isFinite()) fields(kind, ProjectionValue.Real(value)) else fields(ArgumentKind.String, ProjectionValue.Text(value.toString()))

        private fun argument(
            value: UiTextArgument,
            depth: Int,
        ): ProjectionValue =
            when (value) {
                is UiTextArgument.Text -> fields(ArgumentKind.Text, encode(value.value, depth))
                is UiTextArgument.StringValue -> fields(ArgumentKind.String, ProjectionValue.Text(value.value))
                is UiTextArgument.IntValue -> fields(ArgumentKind.Int, ProjectionValue.Integer(value.value.toLong()))
                is UiTextArgument.LongValue -> fields(ArgumentKind.Long, ProjectionValue.Integer(value.value))
                is UiTextArgument.FloatValue -> number(ArgumentKind.Float, value.value.toDouble())
                is UiTextArgument.DoubleValue -> number(ArgumentKind.Double, value.value)
                is UiTextArgument.BooleanValue -> fields(ArgumentKind.Boolean, ProjectionValue.Flag(value.value))
            }
    }

    private fun decode(
        value: ProjectionValue,
        depth: Int,
    ): UiText {
        require(depth < 64) { "Text nesting exceeds the protocol limit." }
        val fields = ProjectionFields(value)
        val result =
            when (TextKind.entries[fields.int(TextKind.entries.indices)]) {
                TextKind.Literal -> {
                    UiText.Literal(fields.text())
                }

                TextKind.Font -> {
                    val font = ResourceId(fields.text(), fields.text())
                    UiText.WithFont(decode(fields.value(), depth + 1), font)
                }

                TextKind.Concatenation -> {
                    UiText.Concatenated(fields.values().map { decode(it, depth + 1) })
                }

                TextKind.Translation -> {
                    val key = fields.text()
                    val fallback =
                        when (val encoded = fields.value()) {
                            ProjectionValue.Absent -> TranslationFallback.UseKey
                            is ProjectionValue.Text -> TranslationFallback.Literal(encoded.value)
                            else -> error("Invalid translation fallback.")
                        }
                    UiText.Translated(key, fields.values().map { argument(it, depth + 1) }, fallback)
                }
            }
        fields.finish()
        return result
    }

    private fun argument(
        value: ProjectionValue,
        depth: Int,
    ): UiTextArgument {
        val fields = ProjectionFields(value)
        val result =
            when (ArgumentKind.entries[fields.int(ArgumentKind.entries.indices)]) {
                ArgumentKind.Text -> UiTextArgument.Text(decode(fields.value(), depth))
                ArgumentKind.String -> UiTextArgument.StringValue(fields.text())
                ArgumentKind.Int -> UiTextArgument.IntValue(fields.int())
                ArgumentKind.Long -> UiTextArgument.LongValue(fields.long())
                ArgumentKind.Float -> UiTextArgument.FloatValue(fields.real().toFloat().also { require(it.isFinite()) })
                ArgumentKind.Double -> UiTextArgument.DoubleValue(fields.real())
                ArgumentKind.Boolean -> UiTextArgument.BooleanValue(fields.flag())
            }
        fields.finish()
        return result
    }

    private fun fields(
        kind: Enum<*>,
        vararg values: ProjectionValue,
    ): ProjectionValue = ProjectionValue.Sequence(listOf(ProjectionValue.Integer(kind.ordinal.toLong())) + values)

    private enum class TextKind { Literal, Font, Concatenation, Translation }

    private enum class ArgumentKind { Text, String, Int, Long, Float, Double, Boolean }
}
