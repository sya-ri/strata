package dev.s7a.strata.integration.minecraft.fabric

import com.mojang.blaze3d.platform.InputConstants
import dev.s7a.strata.component.Button
import dev.s7a.strata.component.Slider
import dev.s7a.strata.component.SliderState
import dev.s7a.strata.component.Spacer
import dev.s7a.strata.component.TextField
import dev.s7a.strata.component.TextFieldState
import dev.s7a.strata.geometry.IntSize
import dev.s7a.strata.input.InputResult
import dev.s7a.strata.input.PointerButton
import dev.s7a.strata.input.PointerHoverEvent
import dev.s7a.strata.modifier.Modifier
import dev.s7a.strata.modifier.background
import dev.s7a.strata.modifier.initialFocus
import dev.s7a.strata.modifier.onActivate
import dev.s7a.strata.modifier.onCharacterInput
import dev.s7a.strata.modifier.onHover
import dev.s7a.strata.modifier.onMove
import dev.s7a.strata.modifier.onPreedit
import dev.s7a.strata.modifier.onPress
import dev.s7a.strata.modifier.onRelease
import dev.s7a.strata.modifier.onScroll
import dev.s7a.strata.modifier.size
import dev.s7a.strata.render.ArgbColor
import dev.s7a.strata.runtime.minecraft.fabric.WorldDisplay
import dev.s7a.strata.runtime.minecraft.fabric.WorldDisplayStyle
import dev.s7a.strata.runtime.minecraft.fabric.WorldDisplayStyle.Angle
import dev.s7a.strata.runtime.minecraft.fabric.mixin.lifecycle.FabricUiKeyMappingAccess
import dev.s7a.strata.runtime.minecraft.fabric.open
import dev.s7a.strata.ui.UiDefinition
import dev.s7a.strata.ui.UiSession
import net.minecraft.client.Minecraft
import net.minecraft.world.phys.Vec3
import javax.imageio.ImageIO

/**
 * Drives native callbacks against real panels while leaving the normal gameplay screen installed.
 */
internal object MinecraftWorldInputGameTest {
    private val size = IntSize(80, 20)
    private val north = WorldDisplayStyle(yaw = Angle.Fixed(180f))

    /**
     * Covers overlap, distance, hover, keyboard focus and exclusive activation on the client thread.
     */
    fun run(context: MinecraftCanvasTestContext) {
        val panels = mutableListOf<WorldDisplay>()
        val previous =
            context.onClient {
                val client = Minecraft.getInstance()
                val player = checkNotNull(client.player)
                val saved = Triple(player.yRot, player.xRot, client.options.bobView().get())
                context.setWindowFocused(true)
                client.options.bobView().set(false)
                player.yRot = 0f
                player.xRot = 0f
                saved
            }
        try {
            verifyButtons(context, panels)
            verifyReleases(context, panels)
            verifyCombinedButtons(context, panels)
            verifyOverlayInput(context, panels)
            verifyCrossingPanels(context, panels)
            verifyWalkingAim(context, panels)
            verifyDrag(context, panels)
            verifyEditor(context, panels)
            verifyTerrain(context, panels)
        } finally {
            context.onClient {
                val client = Minecraft.getInstance()
                panels.forEach(WorldDisplay::close)
                client.player?.yRot = previous.first
                client.player?.xRot = previous.second
                client.options.bobView().set(previous.third)
            }
        }
    }

    private fun verifyButtons(
        context: MinecraftCanvasTestContext,
        panels: MutableList<WorldDisplay>,
    ) {
        val hover = mutableListOf<PointerHoverEvent>()
        var clicks = 0
        var scrolls = 0
        val near =
            context.onClient {
                val player = checkNotNull(Minecraft.getInstance().player)
                val eye = player.eyePosition
                val button =
                    UiDefinition {
                        val input = Modifier.onHover { hover.add(it) }.onScroll { scrolls++ }.onActivate { clicks++ }
                        Button("Press", width = 80, modifier = input)
                    }
                val offset = Vec3(0.0, player.eyeHeight.toDouble(), 3.0)
                val panel = button.open(player, size, offset, north, interactionRange = 4.0)
                panels.add(panel)
                val behind = UiDefinition { Spacer(Modifier.size(80, 20)) }
                panels.add(behind.open(eye.add(0.0, 0.0, 5.0), size, north, interactionRange = 6.0))
                val passive = UiDefinition { Spacer(Modifier.size(80, 20)) }
                panels.add(passive.open(eye.add(0.0, 0.0, 2.0), size, north))
                panel
            }
        context.waitTicks(5)
        context.onClient {
            check(hover.lastOrNull() == PointerHoverEvent.Enter) { "Crosshair did not enter the nearer button: $hover" }
            WorldTestInput.click(expectAttack = false)
            check(clicks == 1) { "Expected one world activation, got $clicks" }
            WorldTestInput.scroll(foreignWindow = true)
            check(scrolls == 0) { "An unrelated window scrolled the target." }
            WorldTestInput.scroll()
            check(scrolls == 1) { "Crosshair wheel did not reach the hovered panel." }
            val player = checkNotNull(Minecraft.getInstance().player)
            near.moveTo(player.eyePosition.add(0.0, 0.0, 4.5))
        }
        context.waitTicks(3)
        context.onClient {
            check(hover.lastOrNull() == PointerHoverEvent.Exit) { "Moving beyond reach did not end hover: $hover" }
            WorldTestInput.click(expectAttack = true)
            check(clicks == 1)
            panels.forEach(WorldDisplay::close)
            panels.clear()
        }
    }

    private fun verifyReleases(
        context: MinecraftCanvasTestContext,
        panels: MutableList<WorldDisplay>,
    ) {
        var releases = 0
        context.onClient {
            val eye = checkNotNull(Minecraft.getInstance().player).eyePosition
            val ui = UiDefinition { Spacer(Modifier.size(80, 20).onRelease { releases++ }) }
            panels.add(ui.open(eye.add(0.0, 0.0, 3.0), size, north, interactionRange = 4.0))
        }
        context.waitTicks(3)
        context.onClient {
            WorldTestInput.click(expectAttack = true)
            check(releases == 1) { "A release-only listener lost the matching release." }
            val attack = Minecraft.getInstance().options.keyAttack
            check(attack.isDown.not()) { "Release left a gameplay binding held." }
            panels.forEach(WorldDisplay::close)
            panels.clear()
        }
    }

    private fun verifyCombinedButtons(
        context: MinecraftCanvasTestContext,
        panels: MutableList<WorldDisplay>,
    ) {
        val pressed = mutableListOf<PointerButton>()
        val released = mutableListOf<PointerButton>()
        context.onClient {
            val eye = checkNotNull(Minecraft.getInstance().player).eyePosition
            val ui =
                UiDefinition {
                    Spacer(
                        Modifier
                            .size(80, 20)
                            .onPress { event, _ ->
                                pressed.add(event.button)
                                InputResult.Consumed
                            }.onRelease { event, _ ->
                                released.add(event.button)
                                InputResult.Consumed
                            },
                    )
                }
            panels.add(ui.open(eye.add(0.0, 0.0, 3.0), size, north, interactionRange = 4.0))
        }
        context.waitTicks(3)
        context.onClient {
            val options = Minecraft.getInstance().options
            val attack = options.keyAttack as FabricUiKeyMappingAccess
            val use = options.keyUse as FabricUiKeyMappingAccess
            val attacks = attack.strataClicks()
            val uses = use.strataClicks()
            try {
                WorldTestInput.button(true)
                WorldTestInput.button(true, InputConstants.MOUSE_BUTTON_RIGHT)
                check(attack.strataClicks() == attacks && use.strataClicks() == uses) { "A simultaneous press escaped to gameplay." }
            } finally {
                WorldTestInput.button(false, InputConstants.MOUSE_BUTTON_RIGHT)
                WorldTestInput.button(false)
                attack.strataClicks(attacks)
                use.strataClicks(uses)
            }
            check(pressed == listOf(PointerButton.Primary, PointerButton.Secondary))
            check(released == pressed.reversed()) { "Missing or duplicated release: $released" }
            panels.forEach(WorldDisplay::close)
            panels.clear()
        }
    }

    private fun verifyOverlayInput(
        context: MinecraftCanvasTestContext,
        panels: MutableList<WorldDisplay>,
    ) {
        var overlay = 0
        var ordinary = 0
        context.onClient {
            val eye = checkNotNull(Minecraft.getInstance().player).eyePosition
            val above = UiDefinition { Button("Above", width = 80, modifier = Modifier.onActivate { overlay++ }) }
            val below = UiDefinition { Button("Below", width = 80, modifier = Modifier.onActivate { ordinary++ }) }
            val style = north.copy(seeThrough = true)
            panels.add(above.open(eye.add(0.0, 0.0, 5.0), size, style, interactionRange = 6.0))
            panels.add(below.open(eye.add(0.0, 0.0, 3.0), size, north, interactionRange = 6.0))
            // Its bounds include the crosshair, but the GPU clips the entire plane before the near limit.
            val clipped = UiDefinition { Button("Clipped", width = 80, modifier = Modifier.onActivate { error("A clipped panel accepted input.") }) }
            panels.add(clipped.open(eye.add(0.0, 0.0, 0.01), size, style, interactionRange = 6.0))
            val facingAway = WorldDisplayStyle(seeThrough = true)
            val back = UiDefinition { Spacer(Modifier.size(80, 20)) }
            panels.add(back.open(eye.add(0.0, 0.0, 1.0), size, facingAway, interactionRange = 6.0))
        }
        context.waitTicks(3)
        context.onClient {
            WorldTestInput.click(expectAttack = false)
            check(overlay == 1 && ordinary == 0) { "The visible overlay lost input to a depth-tested panel." }
            panels.first().style = north
            panels.last().style = panels.last().style.copy(seeThrough = false)
        }
        context.waitTicks(3)
        context.onClient {
            WorldTestInput.click(expectAttack = false)
            check(overlay == 1 && ordinary == 1) { "Restoring depth testing did not restore nearest-hit input." }
            panels.forEach(WorldDisplay::close)
            panels.clear()
        }
    }

    private fun verifyCrossingPanels(
        context: MinecraftCanvasTestContext,
        panels: MutableList<WorldDisplay>,
    ) {
        var flat = 0
        var tilted = 0
        val cyan = 0xFF00FFFF.toInt()
        val magenta = 0xFFFF00FF.toInt()
        context.onClient {
            val eye = checkNotNull(Minecraft.getInstance().player).eyePosition
            val style = north.copy(affectedByLight = false)
            val straight = UiDefinition { Spacer(Modifier.size(80, 20).background(ArgbColor(cyan)).onPress { flat++ }) }
            val slope = UiDefinition { Spacer(Modifier.size(80, 20).background(ArgbColor(magenta)).onPress { tilted++ }) }
            panels.add(straight.open(eye.add(0.0, 0.0, 3.0), size, style, interactionRange = 6.0))
            // The tilted center is farther away, but its intersection with the crosshair is nearer.
            panels.add(slope.open(eye.add(-0.5, 0.0, 3.25), size, style.copy(yaw = Angle.Fixed(135f)), interactionRange = 6.0))
        }
        for (through in listOf(false, true)) {
            context.onClient { panels.forEach { it.style = it.style.copy(seeThrough = through) } }
            context.waitTicks(3)
            val image = ImageIO.read(context.takeScreenshot("strata-world-crossing-$through", IntSize(640, 480)).toFile())
            val expected = if (through) cyan else magenta
            check((image.getRGB(320, 250) and 0xE0E0E0) == (expected and 0xE0E0E0)) { "Unexpected crossing order with seeThrough=$through." }
            context.onClient {
                WorldTestInput.click(expectAttack = false)
                val expectedFlat = if (through) 1 else 0
                check(flat == expectedFlat && tilted == 1) { "The hidden panel received input with seeThrough=$through." }
            }
        }
        context.onClient {
            panels.forEach(WorldDisplay::close)
            panels.clear()
        }
    }

    private fun verifyWalkingAim(
        context: MinecraftCanvasTestContext,
        panels: MutableList<WorldDisplay>,
    ) {
        val samples = mutableSetOf<Int>()
        context.onClient {
            val client = Minecraft.getInstance()
            val player = checkNotNull(client.player)
            val ui =
                UiDefinition {
                    Spacer(
                        Modifier.size(80, 20).onMove { _, point ->
                            samples.add(point.x)
                            InputResult.Ignored
                        },
                    )
                }
            val offset = Vec3(0.0, player.eyeHeight.toDouble(), 4.5)
            val style = WorldDisplayStyle(blocksPerPixel = 0.0125f, yaw = Angle.FollowCamera)
            panels.add(ui.open(player, size, offset, style, interactionRange = 6.0))
            client.options.bobView().set(true)
            client.options.keyLeft.isDown = true
        }
        try {
            context.waitTicks(14)
            // Yaw stays fixed. The walking transform alone must move the hit across several texels.
            context.onClient { check(3 <= samples.size) { "Crosshair ignored the walking projection: $samples" } }
        } finally {
            context.onClient {
                val options = Minecraft.getInstance().options
                options.keyLeft.isDown = false
                options.bobView().set(false)
                panels.forEach(WorldDisplay::close)
                panels.clear()
            }
        }
        context.waitTicks(8)
    }

    private fun verifyDrag(
        context: MinecraftCanvasTestContext,
        panels: MutableList<WorldDisplay>,
    ) {
        val slider =
            context.onClient {
                val state = SliderState(0.5)
                val definition = UiDefinition { Slider("Drag", state, width = 80) }
                val eye = checkNotNull(Minecraft.getInstance().player).eyePosition
                panels.add(definition.open(eye.add(0.0, 0.0, 3.0), size, north, interactionRange = 4.0))
                state
            }
        context.waitTicks(4)
        try {
            context.onClient {
                WorldTestInput.button(true)
                val eye = checkNotNull(Minecraft.getInstance().player).eyePosition
                panels.single().moveTo(eye.add(1.5, 0.0, 3.0))
            }
            context.waitTicks(3)
            context.onClient { check(0.99 < slider.value) { "Slider lost capture outside the viewport: ${slider.value}" } }
        } finally {
            context.onClient {
                WorldTestInput.button(false)
                panels.forEach(WorldDisplay::close)
                panels.clear()
            }
        }
    }

    private fun verifyTerrain(
        context: MinecraftCanvasTestContext,
        panels: MutableList<WorldDisplay>,
    ) {
        var clicks = 0
        val underground =
            context.onClient {
                panels.forEach(WorldDisplay::close)
                panels.clear()
                val player = checkNotNull(Minecraft.getInstance().player)
                player.xRot = 90f
                val button =
                    UiDefinition {
                        Button(
                            "Close",
                            width = 80,
                            modifier =
                                Modifier.onActivate {
                                    clicks++
                                    close()
                                },
                        )
                    }
                val point = player.eyePosition.add(0.0, -3.0, 0.0)
                val style = north.copy(pitch = Angle.FollowCamera)
                button.open(point, size, style, interactionRange = 4.0).also(panels::add)
            }
        context.waitTicks(5)
        context.onClient {
            WorldTestInput.click(expectAttack = true)
            check(clicks == 0)
            underground.style = underground.style.copy(seeThrough = true)
        }
        context.waitTicks(3)
        context.onClient {
            WorldTestInput.click(expectAttack = false)
            check(clicks == 1)
            check(runCatching { underground.style }.exceptionOrNull() is IllegalStateException)
        }
    }

    private fun verifyEditor(
        context: MinecraftCanvasTestContext,
        panels: MutableList<WorldDisplay>,
    ) {
        var preedit: String? = null
        var screen: UiSession? = null
        val native = context.onClient { TextFieldState() }
        val input =
            Modifier.size(80, 20).onPreedit {
                preedit = it.fullText
                InputResult.Ignored
            }
        val field =
            context.onClient {
                val state = TextFieldState()
                val editor =
                    UiDefinition {
                        val modifier =
                            input.onCharacterInput {
                                if (it.codePoint == 'X'.code) {
                                    screen = UiDefinition { TextField(native, modifier = input.initialFocus()) }.open()
                                    InputResult.Consumed
                                } else {
                                    InputResult.Ignored
                                }
                            }
                        TextField(state, modifier = modifier)
                    }
                val eye = checkNotNull(Minecraft.getInstance().player).eyePosition
                panels.add(editor.open(eye.add(0.0, 0.0, 3.0), size, north, interactionRange = 4.0))
                state
            }
        verifyFocusLoss(context, field) { preedit }
        context.waitTicks(3)
        try {
            context.onClient {
                WorldTestInput.click(expectAttack = false)
                WorldTestInput.type('X'.code)
                checkNotNull(screen)
            }
            context.waitTicks(4)
            context.onClient {
                preedit = null
                WorldTestInput.typeSample { preedit }
                check(native.value.singleOrNull() == '日' && field.value.isEmpty()) { "The native screen did not take over editing." }
            }
        } finally {
            context.onClient { screen?.close() ?: Unit }
        }
        context.waitTicks(3)
        context.onClient {
            WorldTestInput.type('C'.code)
            check(field.value.isEmpty()) { "Dismissing a screen refocused the world editor." }
            WorldTestInput.click(expectAttack = false)
            WorldTestInput.type('D'.code)
            check(field.value.singleOrNull() == 'D') { "The original world panel no longer accepts input." }
        }
    }

    private fun verifyFocusLoss(
        context: MinecraftCanvasTestContext,
        field: TextFieldState,
        preedit: () -> String?,
    ) {
        context.waitTicks(4)
        context.onClient {
            WorldTestInput.click(expectAttack = false)
            WorldTestInput.typeSample(preedit)
            check(field.value.singleOrNull() == '日') { "Character did not reach the world text field." }
            WorldTestInput.key(InputConstants.KEY_BACKSPACE)
            check(field.value.isEmpty()) { "The world editor did not receive Backspace." }
            WorldTestInput.key(InputConstants.KEY_ESCAPE)
            WorldTestInput.type('A'.code)
            check(context.currentScreen() == null && field.value.isEmpty()) { "Escape did not exit editing cleanly." }
        }
        context.waitTicks(3)
        context.onClient {
            WorldTestInput.click(expectAttack = false)
            context.setWindowFocused(false)
            context.setWindowFocused(true)
            WorldTestInput.type('B'.code)
            check(field.value.isEmpty()) { "The world editor kept focus after window focus loss." }
        }
    }
}
