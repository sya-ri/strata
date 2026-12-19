package dev.s7a.strata.integration.docs.skill

// showcase-source-begin:skill-open
import dev.s7a.strata.component.Button
import dev.s7a.strata.component.Column
import dev.s7a.strata.component.Row
import dev.s7a.strata.component.Text
import dev.s7a.strata.layout.Arrangement
import dev.s7a.strata.layout.HorizontalAlignment
import dev.s7a.strata.modifier.Modifier
import dev.s7a.strata.modifier.fillMaxSize
import dev.s7a.strata.modifier.initialFocus
import dev.s7a.strata.modifier.menuBackground
import dev.s7a.strata.modifier.onActivate
import dev.s7a.strata.ui.UiDefinition

/**
 * Opens a confirmation screen on the installed runtime's owner thread.
 */
internal fun openConfirmationScreen(onConfirm: () -> Unit) {
    UiDefinition("Walk to camp?") {
        Column(
            modifier = Modifier.fillMaxSize().menuBackground(),
            spacing = 16,
            horizontalAlignment = HorizontalAlignment.Center,
            verticalArrangement = Arrangement.Center,
        ) {
            Text("Your boat will stay at the dock.")
            Row(spacing = 4) {
                Button(
                    "Walk to camp",
                    width = 104,
                    modifier =
                        Modifier.onActivate {
                            onConfirm()
                            close()
                        },
                )
                Button("Stay here", width = 104, modifier = Modifier.initialFocus().onActivate { close() })
            }
        }
    }.open()
}
// showcase-source-end:skill-open
