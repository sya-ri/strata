package dev.s7a.strata.integration.minecraft.fabric

import dev.s7a.strata.component.Image
import dev.s7a.strata.component.ImageSource
import dev.s7a.strata.component.NineSliceCenterMode
import dev.s7a.strata.component.Stack
import dev.s7a.strata.component.Text
import dev.s7a.strata.component.TextField
import dev.s7a.strata.component.TextFieldState
import dev.s7a.strata.component.TextStyle
import dev.s7a.strata.component.UiScope
import dev.s7a.strata.geometry.Insets
import dev.s7a.strata.geometry.IntSize
import dev.s7a.strata.layout.Alignment
import dev.s7a.strata.modifier.Modifier
import dev.s7a.strata.modifier.background
import dev.s7a.strata.modifier.imageBackground
import dev.s7a.strata.modifier.menuBackground
import dev.s7a.strata.modifier.padding
import dev.s7a.strata.modifier.size
import dev.s7a.strata.render.ArgbColor
import dev.s7a.strata.render.DrawImage
import dev.s7a.strata.resource.ResourceId
import dev.s7a.strata.runtime.minecraft.fabric.loadMinecraftUiImage
import dev.s7a.strata.text.UiText
import dev.s7a.strata.ui.UiDefinition

/**
 * Returns the native labels that must also be present in Strata semantics.
 */
internal fun socialLabels(player: String): Set<UiText> = setOf(UiText.Literal("Other Players - $player - New World"), UiText.Literal("All (0)"))

/**
 * Composes the one-player social fixture from the same detached resource inputs.
 */
internal fun socialDefinition(
    panel: DrawImage,
    search: DrawImage,
    skin: DrawImage,
    player: String,
): UiDefinition {
    require(skin.size == IntSize(64, 64))
    val title = "Other Players - $player - New World"
    val muted = TextStyle(ArgbColor(0xFFAAAAAA.toInt()))
    val activeTab = socialSprite("friends/tab_selected")
    val otherTab = socialSprite("friends/tab")
    val sortButton = socialSprite("widget/button")
    val sortIcon = socialSprite("friends/sort_presence")
    val separator = socialSprite("friends/list_separator_top")
    return UiDefinition(title) {
        Stack(modifier = Modifier.size(320, 240).background(ArgbColor(0xFF000000.toInt())).menuBackground()) {
            Stack(
                modifier =
                    Modifier
                        .padding(left = 44, top = 64)
                        .size(236, 112)
                        .imageBackground(ImageSource.Pixels(panel), Insets.all(8), NineSliceCenterMode.Tiled),
            ) {}
            Image(ImageSource.Pixels(search), size = IntSize(12, 12), modifier = Modifier.padding(left = 54, top = 76))
            Text(title, modifier = Modifier.padding(left = 66, top = 6))
            socialTab(activeTab, 50, "All (0)", true)
            socialTab(otherTab, 124, "Muted", false)
            socialTab(otherTab, 197, "Blocked", false)
            Stack(
                modifier =
                    Modifier
                        .padding(left = 56, top = 52)
                        .size(20, 20)
                        .imageBackground(sortButton, Insets.all(3), NineSliceCenterMode.Tiled),
            ) {}
            Image(sortIcon, size = IntSize(16, 16), modifier = Modifier.padding(left = 58, top = 54))
            TextField(TextFieldState("", maxLength = 16), size = IntSize(185, 20), modifier = Modifier.padding(left = 79, top = 52))
            Text("Search...", style = TextStyle(ArgbColor(0xFF555555.toInt())), modifier = Modifier.padding(left = 83, top = 58))
            Image(separator, size = IntSize(220, 2), modifier = Modifier.padding(left = 50, top = 77))
            Text("This world is open to multiplayer, but", style = muted, modifier = Modifier.padding(left = 68, top = 142))
            Text("no one else is here yet!", style = muted, modifier = Modifier.padding(left = 100, top = 151))
        }
    }
}

private fun UiScope.socialTab(
    sprite: ImageSource,
    x: Int,
    label: String,
    selected: Boolean,
) {
    val border = if (selected) 1 else 3
    Stack(
        modifier =
            Modifier
                .padding(left = x, top = 19)
                .size(if (selected) 74 else 73, 20)
                .imageBackground(sprite, Insets.all(border), NineSliceCenterMode.Tiled),
    ) {
        Text(label, modifier = Modifier.padding(top = if (selected) 6 else 7).align(Alignment.TopCenter))
        if (selected) Stack(modifier = Modifier.padding(left = 22, top = 18).size(30, 1).background(ArgbColor(-1))) {}
    }
}

private fun socialSprite(name: String): ImageSource = ImageSource.Pixels(loadMinecraftUiImage(ResourceId("minecraft", "textures/gui/sprites/$name.png")))
