package dev.s7a.strata.runtime.minecraft.fabric

import dev.s7a.strata.text.TranslationFallback
import dev.s7a.strata.text.UiText
import dev.s7a.strata.text.UiTextArgument
import net.minecraft.network.chat.Component

/**
 * Converts one platform-neutral text value into an independent Minecraft component tree.
 *
 * The conversion is synchronous, retains no [UiText] wrapper or part list, and does not require a loaded client or language manager.
 *
 * @param text unresolved text value.
 * @return an independent native component with replacement text for opaque leaves or oversized graphs.
 */
@JvmSynthetic
internal fun mapMinecraftText(text: UiText): Component {
    // Native component visitors recurse through siblings and translated arguments after this method returns.
    var remaining = 65_536

    fun admits(
        value: UiText,
        depth: Int,
    ): Boolean {
        if (64 < depth || remaining == 0) return false
        remaining--
        return when (value) {
            is UiText.WithFont -> {
                admits(value.text, depth + 1)
            }

            is UiText.Concatenated -> {
                value.parts.all { admits(it, depth + 1) }
            }

            is UiText.Translated -> {
                if (remaining < value.arguments.size) return false
                remaining -= value.arguments.size
                value.arguments.all { it !is UiTextArgument.Text || admits(it.value, depth + 1) }
            }

            else -> {
                true
            }
        }
    }

    return if (admits(text, 0)) mapAdmittedText(text) else Component.literal("\uFFFD")
}

private fun mapAdmittedText(text: UiText): Component =
    when (text) {
        is UiText.Literal -> Component.literal(text.value)
        is UiText.WithFont -> mapFontMinecraftText(text)
        is UiText.Translated -> mapTranslatedMinecraftText(text)
        is UiText.Concatenated -> text.parts.fold(Component.empty()) { result, part -> result.append(mapAdmittedText(part)) }
        is UiText.Platform -> Component.literal("\uFFFD")
    }

private fun mapFontMinecraftText(text: UiText.WithFont): Component {
    val component = mapAdmittedText(text.text).copy()
    return component.setStyle(component.style.applyTo(mapMinecraftFont(text.font)))
}

private fun mapTranslatedMinecraftText(text: UiText.Translated): Component {
    val arguments = text.arguments.map(::mapMinecraftTextArgument).toTypedArray()
    return when (val fallback = text.fallback) {
        TranslationFallback.UseKey -> Component.translatable(text.key, *arguments)
        is TranslationFallback.Literal -> Component.translatableWithFallback(text.key, fallback.value, *arguments)
    }
}

private fun mapMinecraftTextArgument(value: UiTextArgument): Any =
    when (value) {
        is UiTextArgument.Text -> mapAdmittedText(value.value)
        is UiTextArgument.StringValue -> value.value
        is UiTextArgument.IntValue -> value.value
        is UiTextArgument.LongValue -> value.value
        is UiTextArgument.FloatValue -> value.value
        is UiTextArgument.DoubleValue -> value.value
        is UiTextArgument.BooleanValue -> value.value
    }
