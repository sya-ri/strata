package dev.s7a.strata.integration.docs

import dev.s7a.strata.component.ImageSource
import dev.s7a.strata.integration.docs.example.ReadmePlayer
import dev.s7a.strata.integration.docs.example.actionsPlayersScreen
import dev.s7a.strata.integration.docs.example.areaPlayersScreen
import dev.s7a.strata.integration.docs.example.basicPlayersScreen
import dev.s7a.strata.integration.docs.example.fixedPlayersScreen
import dev.s7a.strata.integration.docs.example.rolesPlayersScreen
import dev.s7a.strata.integration.docs.example.scrollPlayersScreen
import dev.s7a.strata.integration.docs.example.weightedPlayersScreen
import dev.s7a.strata.ui.UiDefinition

/**
 * Immutable storyboard coupling each compiled factory to its exact source, inputs, wheel positions, and timing.
 * Factories transfer fresh definitions to their caller; no host or mutable scroll state is retained here.
 *
 * @property title heading used only in the static walkthrough.
 * @property caption static explanation, deliberately absent from the GIF.
 * @property sourceName compiled example basename.
 * @property durationCentiseconds total chapter duration.
 * @property create creates a fresh caller-owned screen from read-only players and panel pixels on the host thread.
 * @property scrollOffsets logical wheel displacements sampled in order, with no interpolated screen movement.
 */
internal enum class ReadmeDemoStage(
    val title: String,
    val caption: String,
    val sourceName: String,
    val durationCentiseconds: Int,
    val create: (List<ReadmePlayer>, ImageSource) -> UiDefinition,
    val scrollOffsets: List<Int> = listOf(0),
) {
    Basic("Start with a row", "Each row is only as wide as the player head, name and padding require.", "BasicPlayersExample", 200, ::basicPlayersScreen),

    Roles("Show each player's role", "Stack the role below the name in a Column. The longer line sets the width.", "RolesPlayersExample", 250, ::rolesPlayersScreen),

    Actions("Add an Invite button", "The button follows the wider of the two labels. Compare Explorer and Miner.", "ActionsPlayersExample", 250, ::actionsPlayersScreen),

    Fixed("Fix the list width", "Each row now fills the same width, but the buttons still follow the text.", "FixedPlayersExample", 250, ::fixedPlayersScreen),

    Weighted("Give text the remaining space", "A weight of 1 lets the text column fill the gap between the head and the button.", "WeightedPlayersExample", 250, ::weightedPlayersScreen),

    Area("Add a scroll area", "ScrollArea clips the eight rows to the height of the panel.", "AreaPlayersExample", 150, ::areaPlayersScreen),

    AreaBottom("Scroll without a bar", "Scroll to the last player with the mouse wheel. The panel stays in place.", "AreaPlayersExample", 75, ::areaPlayersScreen, listOf(208)),

    Bar("Add a linked scrollbar", "The list and scrollbar share a ScrollState. At the last row, the thumb sits at the bottom.", "ScrollPlayersExample", 150, ::scrollPlayersScreen, listOf(208)),

    BarTop("Return to the first player", "When Alex returns to the top, the thumb reaches the top of its track.", "ScrollPlayersExample", 125, ::scrollPlayersScreen, listOf(168, 126, 84, 42, 0)),

    BarBottom("Check the bottom edge", "Once Sunny reaches the bottom of the panel, another wheel step leaves the list and thumb in place.", "ScrollPlayersExample", 225, ::scrollPlayersScreen, listOf(42, 84, 126, 168, 208, 208)),
}
