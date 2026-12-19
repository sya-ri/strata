package dev.s7a.strata.integration.minecraft.fabric

// showcase-source-begin:overview
import dev.s7a.strata.component.Button
import dev.s7a.strata.component.Column
import dev.s7a.strata.component.Row
import dev.s7a.strata.component.Stack
import dev.s7a.strata.component.Text
import dev.s7a.strata.layout.Alignment
import dev.s7a.strata.layout.HorizontalAlignment
import dev.s7a.strata.modifier.Modifier
import dev.s7a.strata.modifier.fillMaxWidth
import dev.s7a.strata.modifier.menuBackground
import dev.s7a.strata.modifier.onActivate
import dev.s7a.strata.modifier.size
import dev.s7a.strata.ui.UiDefinition

/**
 * Builds the deterministic Minecraft ConfirmScreen content used by the Fabric and headless parity paths.
 *
 * @param onReturn runs only for an affirmative answer.
 * @return one-shot screen definition reproducing the native title, message, and button-row geometry.
 */
internal fun createConfirmScreenDefinition(onReturn: () -> Unit = {}): UiDefinition =
    UiDefinition("Walk to camp?") {
        Stack(
            modifier = Modifier.size(320, 180).menuBackground(),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                spacing = 24,
                horizontalAlignment = HorizontalAlignment.Center,
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    spacing = 8,
                    horizontalAlignment = HorizontalAlignment.Center,
                ) {
                    Text("Walk to camp?")
                    Text("Your boat will stay at the dock.")
                }
                Row(spacing = 4) {
                    Button(
                        "Yes",
                        modifier =
                            Modifier.onActivate {
                                onReturn()
                                close()
                            },
                    )
                    Button(
                        "No",
                        modifier = Modifier.onActivate { close() },
                    )
                }
            }
        }
    }
// showcase-source-end:overview
