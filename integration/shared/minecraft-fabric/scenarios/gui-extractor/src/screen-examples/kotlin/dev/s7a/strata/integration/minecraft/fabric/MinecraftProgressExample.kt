package dev.s7a.strata.integration.minecraft.fabric

// showcase-source-begin:progress-screen
import dev.s7a.strata.component.Button
import dev.s7a.strata.component.Column
import dev.s7a.strata.component.Image
import dev.s7a.strata.component.ImageScale
import dev.s7a.strata.component.ImageSource
import dev.s7a.strata.component.Row
import dev.s7a.strata.component.Spacer
import dev.s7a.strata.component.Stack
import dev.s7a.strata.component.Text
import dev.s7a.strata.component.TextStyle
import dev.s7a.strata.component.UiScope
import dev.s7a.strata.geometry.IntRect
import dev.s7a.strata.layout.Alignment
import dev.s7a.strata.layout.Arrangement
import dev.s7a.strata.layout.HorizontalAlignment
import dev.s7a.strata.layout.VerticalAlignment
import dev.s7a.strata.modifier.Modifier
import dev.s7a.strata.modifier.background
import dev.s7a.strata.modifier.fillMaxSize
import dev.s7a.strata.modifier.imageBackground
import dev.s7a.strata.modifier.menuBackground
import dev.s7a.strata.modifier.onActivate
import dev.s7a.strata.modifier.padding
import dev.s7a.strata.modifier.semantics
import dev.s7a.strata.modifier.size
import dev.s7a.strata.modifier.tooltip
import dev.s7a.strata.render.ArgbColor
import dev.s7a.strata.resource.ResourceId
import dev.s7a.strata.semantics.Semantics
import dev.s7a.strata.text.UiText
import dev.s7a.strata.ui.UiDefinition

/**
 * Shows two completed milestones and one remaining goal in the active pack's task frames.
 * The resource pack supplies the window, stone and task frames. The application supplies its own symbols.
 */
internal fun createProgressScreenDefinition(
    window: ImageSource = advancementWindow,
    background: ImageSource = advancementBackground,
    obtained: ImageSource = obtainedTaskFrame,
    unobtained: ImageSource = unobtainedTaskFrame,
    symbols: ImageSource = powerSymbols,
    modifier: Modifier = Modifier,
): UiDefinition =
    UiDefinition("Power milestones") {
        Stack(modifier.fillMaxSize().menuBackground(), contentAlignment = Alignment.Center) {
            Column(spacing = 6, horizontalAlignment = HorizontalAlignment.Center) {
                Stack(modifier = Modifier.size(252, 140)) {
                    Image(window, sourceRegion = IntRect(0, 0, 252, 140))
                    Column(
                        modifier = Modifier.padding(left = 9, top = 6, right = 9, bottom = 9),
                        spacing = 4,
                        horizontalAlignment = HorizontalAlignment.Center,
                    ) {
                        Text("Power milestones", style = TextStyle.ContainerLabel)
                        progressGraph(background, obtained, unobtained, symbols)
                    }
                }
                Button("Done", width = 200, modifier = Modifier.onActivate { close() })
            }
        }
    }

private fun UiScope.progressGraph(
    background: ImageSource,
    obtained: ImageSource,
    unobtained: ImageSource,
    symbols: ImageSource,
) {
    Column(
        modifier = Modifier.size(234, 113).imageBackground(background, ImageScale.Tile),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = HorizontalAlignment.Center,
        spacing = 5,
    ) {
        Row(verticalAlignment = VerticalAlignment.Center) {
            milestones.forEachIndexed { index, goal ->
                if (0 < index) connection()
                val status = if (goal.completed) "Completed" else "Incomplete"
                val info = Semantics(label = UiText.Literal(goal.name), value = UiText.Literal(status))
                Stack(Modifier.size(26, 26).tooltip(status).semantics(info), contentAlignment = Alignment.Center) {
                    Image(if (goal.completed) obtained else unobtained)
                    Image(symbols, goal.icon)
                }
            }
        }
        Row {
            milestones.forEach { goal ->
                Stack(Modifier.size(74, 12), contentAlignment = Alignment.Center) {
                    Text(goal.name)
                }
            }
        }
    }
}

// Each 26-pixel frame and 48-pixel connector advances by one label width.
private fun UiScope.connection() {
    Spacer(
        Modifier
            .size(48, 4)
            .background(ArgbColor(0xFF000000.toInt()))
            .padding(top = 1, bottom = 1)
            .background(ArgbColor(0xFFFFFFFF.toInt())),
    )
}

private class Milestone(
    val name: String,
    val icon: IntRect,
    val completed: Boolean,
)

private val milestones =
    listOf(
        Milestone("Generator", IntRect(0, 0, 16, 16), completed = true),
        Milestone("Battery", IntRect(16, 0, 32, 16), completed = true),
        Milestone("Automation", IntRect(32, 0, 48, 16), completed = false),
    )

private val advancementWindow = ImageSource.Resource(ResourceId("minecraft", "textures/gui/advancements/window.png"))
private val advancementBackground = ImageSource.Resource(ResourceId("minecraft", "textures/gui/advancements/backgrounds/stone.png"))
private val obtainedTaskFrame = ImageSource.Resource(ResourceId("minecraft", "textures/gui/sprites/advancements/task_frame_obtained.png"))
private val unobtainedTaskFrame = ImageSource.Resource(ResourceId("minecraft", "textures/gui/sprites/advancements/task_frame_unobtained.png"))
private val powerSymbols = ImageSource.Resource(ResourceId("strata_test", "textures/gui/power_symbols.png"))
// showcase-source-end:progress-screen
