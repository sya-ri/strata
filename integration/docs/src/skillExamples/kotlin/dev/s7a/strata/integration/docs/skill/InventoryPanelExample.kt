package dev.s7a.strata.integration.docs.skill

// showcase-source-begin:skill-inventory
import dev.s7a.strata.component.Button
import dev.s7a.strata.component.Column
import dev.s7a.strata.component.ColumnScope
import dev.s7a.strata.component.ImageSource
import dev.s7a.strata.component.NineSliceCenterMode
import dev.s7a.strata.component.Stack
import dev.s7a.strata.component.Text
import dev.s7a.strata.component.TextStyle
import dev.s7a.strata.component.UiScope
import dev.s7a.strata.element.ElementKey
import dev.s7a.strata.geometry.Insets
import dev.s7a.strata.geometry.IntSize
import dev.s7a.strata.layout.Alignment
import dev.s7a.strata.modifier.Modifier
import dev.s7a.strata.modifier.fillMaxSize
import dev.s7a.strata.modifier.imageBackground
import dev.s7a.strata.modifier.onActivate
import dev.s7a.strata.modifier.padding
import dev.s7a.strata.render.createDrawImage
import dev.s7a.strata.ui.UiDefinition

/**
 * Centers a window over the game. The caller handles dismissal.
 */
internal fun storageSummary(onDone: () -> Unit): UiDefinition =
    UiDefinition("Storage") {
        Stack(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            inventoryPanel {
                Text("Storage", style = TextStyle.ContainerLabel)
                Text("12 of 27 slots used", style = TextStyle.ContainerLabel)
                Button("Done", width = 128, modifier = Modifier.onActivate { onDone() })
            }
        }
    }

/**
 * Shares a raised frame and its content inset across local windows.
 */
internal fun UiScope.inventoryPanel(
    modifier: Modifier = Modifier,
    key: ElementKey<*>? = null,
    content: ColumnScope.() -> Unit,
) {
    Column(
        modifier =
            modifier
                .imageBackground(frame, Insets.all(4), NineSliceCenterMode.Stretched)
                .padding(8),
        spacing = 6,
        key = key,
        content = content,
    )
}

// Four fixed pixels on each side leave one uniform sample to stretch.
private val frame =
    run {
        val colors =
            mapOf(
                '.' to 0,
                'K' to 0xFF000000.toInt(),
                'W' to 0xFFFFFFFF.toInt(),
                'F' to 0xFFC6C6C6.toInt(),
                'S' to 0xFF555555.toInt(),
            )
        val rows =
            listOf(
                "..KKKK...",
                ".KWWWWK..",
                "KWWWWWFK.",
                "KWWWFFSSK",
                "KWWFFFSSK",
                "KWWFFSSSK",
                ".KFSSSSSK",
                "..KSSSSK.",
                "...KKKK..",
            )
        ImageSource.Pixels(createDrawImage(IntSize(9, 9)) { x, y -> colors.getValue(rows[y][x]) })
    }
// showcase-source-end:skill-inventory
