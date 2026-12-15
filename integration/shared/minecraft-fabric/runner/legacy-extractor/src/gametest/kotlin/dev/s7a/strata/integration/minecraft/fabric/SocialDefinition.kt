package dev.s7a.strata.integration.minecraft.fabric

import dev.s7a.strata.component.ImageSource
import dev.s7a.strata.component.PlayerSkinSource
import dev.s7a.strata.render.DrawImage
import dev.s7a.strata.text.UiText
import dev.s7a.strata.ui.UiDefinition

/**
 * Returns the native labels that must also be present in Strata semantics.
 */
internal fun socialLabels(player: String): Set<UiText> = setOf(UiText.Literal("$player - New World - 1 player"), UiText.Literal(player))

/**
 * Composes the one-player social fixture from the same detached resource inputs.
 */
internal fun socialDefinition(
    panel: DrawImage,
    search: DrawImage,
    skin: DrawImage,
    player: String,
): UiDefinition =
    createSocialScreenDefinition(
        panel = ImageSource.Pixels(panel),
        searchIcon = ImageSource.Pixels(search),
        playerSkin = PlayerSkinSource.Pixels(skin),
        playerName = player,
    )
