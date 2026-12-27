package dev.s7a.strata.runtime.web

import dev.s7a.strata.component.PlayerSkinSource
import dev.s7a.strata.render.DrawImage
import dev.s7a.strata.resource.ResourceId
import dev.s7a.strata.state.StateSource
import dev.s7a.strata.text.TranslationFallback
import dev.s7a.strata.text.UiText

/**
 * Immutable browser resource snapshot borrowed by mounted hosts.
 * Prepare images and fonts before mounting. Missing images are transparent and missing fonts use the host default.
 * The caller owns loaded fonts and skin sources and closes them after all borrowing hosts.
 * Skin lookup must return a stable source for each live lookup; the shared retained engine owns subscriptions.
 * No Minecraft assets, account credentials, resource-pack files or network policy are bundled.
 */
public class WebUiResources private constructor(
    internal val images: Map<ResourceId, DrawImage>,
    internal val fonts: Map<ResourceId, WebFont>,
    public val defaultFont: WebFont?,
    public val skins: ((PlayerSkinSource) -> StateSource<WebPlayerSkin>)?,
    private val textResolver: ((UiText) -> String?)?,
) {
    /**
     * Copies the resource maps while borrowing their immutable images, font handles and optional skin lookup.
     */
    public constructor(
        images: Map<ResourceId, DrawImage> = emptyMap(),
        fonts: Map<ResourceId, WebFont> = emptyMap(),
        defaultFont: WebFont? = null,
        skins: ((PlayerSkinSource) -> StateSource<WebPlayerSkin>)? = null,
    ) : this(images.toMap(), fonts.toMap(), defaultFont, skins, null)

    /**
     * Returns a snapshot using [resolve] for both displayed and accessible translation or platform leaves.
     * The browser agent invokes it synchronously during evaluation or presentation.
     * Keep resolution deterministic and independent of session state. Return null to use the declared fallback.
     * Opaque text without a resolution displays a replacement character. Callback failures propagate.
     */
    public fun withTextResolver(resolve: (UiText) -> String?): WebUiResources = WebUiResources(images, fonts, defaultFont, skins, resolve)

    /**
     * Resolves font-independent text iteratively so deeply nested labels are also safe during DOM presentation.
     */
    internal fun resolveText(text: UiText): String {
        if (text is UiText.Literal) return text.value
        val result = StringBuilder()
        val pending = ArrayDeque<UiText>()
        pending.addLast(text)
        var remaining = 65_536
        while (pending.isNotEmpty()) {
            if (remaining == 0) return "\uFFFD"
            remaining--
            when (val next = pending.removeLast()) {
                is UiText.WithFont -> {
                    pending.addLast(next.text)
                }

                is UiText.Concatenated -> {
                    if (remaining - pending.size < next.parts.size) return "\uFFFD"
                    next.parts.asReversed().forEach(pending::addLast)
                }

                else -> {
                    val part = resolveLeaf(next)
                    if (1_048_576 - result.length < part.length) return "\uFFFD"
                    result.append(part)
                }
            }
        }
        return result.toString()
    }

    private fun resolveLeaf(text: UiText): String =
        when (text) {
            is UiText.Literal -> {
                text.value
            }

            is UiText.Translated -> {
                textResolver?.invoke(text) ?: when (val fallback = text.fallback) {
                    TranslationFallback.UseKey -> text.key
                    is TranslationFallback.Literal -> fallback.value
                }
            }

            is UiText.Platform -> {
                textResolver?.invoke(text) ?: "\uFFFD"
            }

            else -> {
                error("Composite text must be traversed before resolution.")
            }
        }
}
