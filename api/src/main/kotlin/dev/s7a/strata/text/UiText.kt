package dev.s7a.strata.text

import dev.s7a.strata.internal.requireUiArgument
import dev.s7a.strata.resource.ResourceId

/**
 * Unresolved text retained by the platform-neutral tree.
 *
 * Runtime adapters resolve values only at their platform boundary.
 * Structural equality and hashing support deeply nested and shared compositions.
 * Diagnostic descriptions abbreviate deep or repeated content independently of rendering.
 * Exhaustive visitors must handle every variant, including [WithFont].
 * A visitor compiled against a smaller variant set can fail when it receives an unknown variant even when the older JVM members remain available.
 */
public sealed interface UiText {
    /**
     * A text value that needs no lookup.
     *
     * @property value the literal text.
     */
    public data class Literal(
        public val value: String,
    ) : UiText

    /**
     * Text carrying a resource-pack font identifier without resolving or owning the font resource.
     *
     * The immutable wrapper is safe to retain and share across threads under the wrapped text's ownership contract.
     * Runtime adapters resolve [UiText.WithFont.font] against their pinned resource state when measuring and drawing [UiText.WithFont.text].
     * The font is inherited by the wrapped text; a nested [WithFont] takes precedence over this outer selection.
     *
     * @property text unresolved text to render with the selected font.
     * @property font structural resource identifier of the font definition.
     */
    public data class WithFont(
        public val text: UiText,
        public val font: ResourceId,
    ) : UiText {
        override fun equals(other: Any?): Boolean = other is WithFont && if (text is Literal) text == other.text && font == other.font else UiTextValues.same(this, other)

        override fun hashCode(): Int = if (text is Literal) 31 * text.hashCode() + font.hashCode() else UiTextValues.hash(this)

        override fun toString(): String = UiTextDescription().describe(this)
    }

    /**
     * A translation key with typed arguments and a non-null fallback policy.
     *
     * The argument list is defensively snapshotted.
     * The [TranslationFallback.UseKey] fallback preserves and displays the key when lookup is unavailable.
     *
     * @property key the non-blank translation key.
     * @property arguments immutable typed translation arguments.
     * @property fallback the typed fallback policy.
     */
    public class Translated public constructor(
        public val key: String,
        arguments: List<UiTextArgument> = emptyList(),
        public val fallback: TranslationFallback = TranslationFallback.UseKey,
    ) : UiText {
        public val arguments: List<UiTextArgument> = arguments.toList()

        init {
            requireUiArgument(key.isNotBlank(), "Translation keys must not be blank.")
        }

        /**
         * Creates a translation with a literal fallback.
         *
         * @param key the non-blank translation key.
         * @param fallback the literal fallback text.
         */
        public constructor(key: String, fallback: String) : this(key, emptyList(), TranslationFallback.Literal(fallback))

        /**
         * Creates a translation with typed arguments and a literal fallback.
         *
         * @param key the non-blank translation key.
         * @param arguments the typed translation arguments.
         * @param fallback the literal fallback text.
         */
        public constructor(key: String, arguments: List<UiTextArgument>, fallback: String) :
            this(key, arguments, TranslationFallback.Literal(fallback))

        override fun equals(other: Any?): Boolean {
            if (this === other) return true
            if (other !is Translated || key != other.key || fallback != other.fallback) return false
            return if (arguments.none { it is UiTextArgument.Text }) arguments == other.arguments else UiTextValues.same(this, other)
        }

        override fun hashCode(): Int =
            if (arguments.none { it is UiTextArgument.Text }) {
                31 * (31 * key.hashCode() + arguments.hashCode()) + fallback.hashCode()
            } else {
                UiTextValues.hash(this)
            }

        override fun toString(): String = UiTextDescription().describe(this)
    }

    /**
     * A concatenation whose parts remain individually unresolved.
     *
     * @property parts immutable text snapshots in declaration order.
     */
    public class Concatenated public constructor(
        parts: List<UiText>,
    ) : UiText {
        public val parts: List<UiText> = parts.toList()

        init {
            requireUiArgument(parts.isNotEmpty(), "Concatenated text must contain at least one part.")
        }

        /**
         * Creates a concatenation from vararg parts.
         *
         * @param parts the unresolved text values.
         */
        public constructor(vararg parts: UiText) : this(parts.asList())

        override fun equals(other: Any?): Boolean {
            if (this === other) return true
            if (other !is Concatenated || parts.size != other.parts.size) return false
            return if (parts.all { it is Literal }) parts == other.parts else UiTextValues.same(this, other)
        }

        override fun hashCode(): Int = if (parts.all { it is Literal }) parts.hashCode() else UiTextValues.hash(this)

        override fun toString(): String = UiTextDescription().describe(this)
    }

    /**
     * A typed platform payload retained without interpreting its ownership or namespace.
     *
     * @property payload the opaque platform text value.
     */
    public data class Platform(
        public val payload: PlatformText,
    ) : UiText

    /**
     * Factory methods for retaining text composition.
     */
    public companion object {
        /**
         * Concatenates text values while preserving their unresolved representation.
         *
         * @param parts the values to concatenate.
         * @return a single value retaining each part in order.
         */
        public fun concat(vararg parts: UiText): UiText =
            when (parts.size) {
                0 -> Literal("")
                1 -> parts[0]
                else -> Concatenated(parts.asList())
            }
    }
}
