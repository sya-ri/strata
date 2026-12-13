package dev.s7a.strata.detekt

import org.jetbrains.kotlin.name.FqName
import org.jetbrains.kotlin.name.Name

/**
 * Checks resolved constant strings without loading the application runtime in the Detekt plugin.
 * An explicitly supplied but unknown length does not imply the constructor default.
 */
internal enum class ComponentStringArguments(
    private val declaration: FqName,
) {
    Resource(FqName("dev.s7a.strata.resource.ResourceId")),
    Translation(FqName("dev.s7a.strata.text.UiText.Translated")),
    Field(FqName("dev.s7a.strata.component.TextFieldState")),
    Area(FqName("dev.s7a.strata.component.TextAreaState")),
    ;

    /**
     * Returns one provable error in the explicitly supplied arguments, or null when the data may be valid.
     */
    fun invalid(values: Map<Name, Any?>): String? =
        when (this) {
            Resource -> invalidResource(values)
            Translation -> if ((values[KEY] as? String)?.isBlank() == true) "A translation key cannot be blank." else null
            Field, Area -> invalidEditor(values)
        }

    private fun invalidResource(values: Map<Name, Any?>): String? {
        val namespace = values[NAMESPACE] as? String
        if (namespace != null && PART.matches(namespace).not()) return "Use a nonempty lowercase resource namespace with only digits, ASCII letters, dots, underscores and hyphens."
        val path = values[PATH] as? String
        if (path != null && path.split('/').any { PART.matches(it).not() || DOT_SEGMENT.matches(it) }) return "Use a lowercase resource path without empty or relative segments."
        return null
    }

    private fun invalidEditor(values: Map<Name, Any?>): String? {
        val text = values[INITIAL] as? String ?: return null
        val multipleLines = this == Area
        val normalized = if (multipleLines) text.replace("\r\n", "\n") else text
        val limit =
            if (LENGTH in values) {
                values[LENGTH] as? Int
            } else if (multipleLines) {
                32_767
            } else {
                32
            }
        if (limit != null && limit < normalized.length) return "The initial editor text exceeds its UTF-16 length limit."
        var index = 0
        while (index < normalized.length) {
            val scalar = normalized.codePointAt(index)
            if (unsupported(scalar, multipleLines)) return "The initial editor text contains a character rejected by this editor."
            index += Character.charCount(scalar)
        }
        return null
    }

    private fun unsupported(
        scalar: Int,
        multipleLines: Boolean,
    ): Boolean =
        when (scalar) {
            0x0A, 0x0B, 0x0C, 0x0D, 0x85, 0x2028, 0x2029 -> multipleLines.not()
            in 0xD800..0xDFFF, 0x7F, 0xA7 -> true
            else -> scalar < 0x20
        }

    /**
     * Matches fully resolved constructors, including imported aliases.
     */
    internal companion object {
        private val PART = Regex("[a-z0-9_.-]+")
        private val DOT_SEGMENT = Regex("[.]{1,2}")
        private val NAMESPACE = Name.identifier("namespace")
        private val PATH = Name.identifier("path")
        private val KEY = Name.identifier("key")
        private val INITIAL = Name.identifier("initialValue")
        private val LENGTH = Name.identifier("maxLength")

        /**
         * Constant string policies indexed by resolved constructor identity.
         */
        val declarations: Map<FqName, ComponentStringArguments> = entries.associateBy { it.declaration }
    }
}
