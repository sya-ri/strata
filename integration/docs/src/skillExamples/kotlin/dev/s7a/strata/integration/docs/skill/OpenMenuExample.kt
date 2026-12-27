package dev.s7a.strata.integration.docs.skill

// showcase-source-begin:readme-menu
import dev.s7a.strata.component.Button
import dev.s7a.strata.component.Stack
import dev.s7a.strata.layout.Alignment
import dev.s7a.strata.modifier.Modifier
import dev.s7a.strata.modifier.fillMaxSize
import dev.s7a.strata.modifier.initialFocus
import dev.s7a.strata.modifier.menuBackground
import dev.s7a.strata.modifier.onActivate
import dev.s7a.strata.ui.UiDefinition

/**
 * Call this on the Minecraft client thread to open a menu with one focused button.
 */
internal fun openMenu() {
    UiDefinition("Game menu") {
        Stack(Modifier.fillMaxSize().menuBackground(), contentAlignment = Alignment.Center) {
            Button("Back to game", modifier = Modifier.initialFocus().onActivate { close() })
        }
    }.open()
}
// showcase-source-end:readme-menu
