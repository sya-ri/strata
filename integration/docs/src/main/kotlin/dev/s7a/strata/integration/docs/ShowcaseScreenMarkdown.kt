package dev.s7a.strata.integration.docs

/**
 * Produces deterministic Markdown that distinguishes fresh CPU renders from explicit native inventory evidence.
 */
internal object ShowcaseScreenMarkdown {
    /**
     * Builds the complete-screen examples separately from the component comparison catalog.
     *
     * @param overview compiled confirmation-screen source and rendered output.
     * @param screens complete application examples in catalog order.
     * @return deterministic LF Markdown linking to unchanged image and evidence locations.
     */
    internal fun document(
        overview: ShowcaseOutput.Overview,
        screens: List<ShowcaseOutput.Screen>,
    ): String =
        """<!-- Generated file. Do not edit. -->

# Complete screen examples

Each preview links to the Kotlin code that produced it.
The [component catalog](../reference/components.md) shows individual controls and their API signatures.

- [Confirmation screen](#confirmation-screen)
${screens.joinToString("\n") { screen -> "- [${screen.title}](#${screen.slug})" }}

## Confirmation screen

The [confirmation dialog](#source-confirmation) uses Minecraft's native layout.
Under **Walk to camp?** the message warns that the boat will stay at the dock.
**Yes** calls `onReturn` and closes the screen. **No** closes it without calling `onReturn`.
The [keyboard focus example](../guides/modifiers.md#keyboard-focus-and-text-input) gives the buttons action names and puts initial focus on **Stay here**.

![Confirmation screen](../components/overview.png)

${screens.joinToString("\n\n") { screen -> preview(screen.screen).trimEnd('\n') }}

## Image verification

The headless renderer draws the confirmation dialog and the other portable screens on the CPU using Minecraft assets.
The [headless render receipt](../components/headless-render.properties) records the inputs and output images.
A separate [in-game check](../evidence/minecraft-26.3-parity.properties) compares pixels with the running Fabric client.
The inventory image comes from a running client and server because its slots need a live container menu.

## Kotlin source

<a id="source-confirmation"></a>

### Confirmation dialog source

```kotlin
${overview.source}
```

The title and message share a nested column above the button row.

```text
${overview.tree}
```

${screens.joinToString("\n\n") { screen -> sourceSection(screen) }}
""".replace("\r\n", "\n").replace('\r', '\n').trimEnd('\n') + "\n"

    /**
     * Keeps each image next to the behavior it illustrates, with a separate anchor for the full Kotlin example.
     */
    internal fun preview(screen: DocumentedScreen): String =
        """<a id="screen-${screen.slug}"></a>

## ${screen.title}

${description(screen)}

![${screen.title}](../components/screen-${screen.slug}.png)

[Kotlin source for ${screen.title}](#source-screen-${screen.slug})

${evidence(screen)}
"""

    private fun sourceSection(screen: ShowcaseOutput.Screen): String =
        """<a id="source-${screen.slug}"></a>

### ${screen.title} source

```kotlin
${screen.source}
```"""

    private fun description(screen: DocumentedScreen): String =
        when (screen) {
            DocumentedScreen.SocialInteractions -> {
                """The search field has focus when the screen opens.
The row below it combines a `PlayerHead` with the player's name in a `Text` label.
This example displays one player. Typing changes the search text but leaves the row in place.
The three tabs and **Done** have empty handlers."""
            }

            DocumentedScreen.SynchronizedInventory -> {
                """The lower 36 slots show the player's inventory and hotbar.
Bindings for the upper grid can point to a chest, ender chest, furnace or custom inventory.
Each `Slot` sends clicks through the active server menu. The arrangement of slots belongs to the example."""
            }

            DocumentedScreen.IndustrialController -> {
                """The arrows lead from fuel to the generator and then to the item being charged.
The bar below the machine shows its reserve. Hover over it for the amount and capacity.
The charge rate appears in the title row.

Resource packs can change the 32-pixel machine picture. Each slot draws its own well, so replacing the artwork leaves the click targets in place.
The [artwork checks](../../integration/docs/artwork/README.md) cover the panel, slots and symbols.

The preview uses fixed readings, empty slots and a black background.
In play, the world shows around the panel and the server menu supplies the items."""
            }

            DocumentedScreen.PowerMilestones -> {
                """The active pack's advancement frames mark two goals as complete and one as unfinished.
Tooltips and accessibility information report the same status.
The lines show task order. They say nothing about whether the player can start a task.

The example keeps `progressGraph` private because it defines the milestones and their order.
Other screens can reuse the images, labels, buttons and pointer actions independently."""
            }
        }

    private fun evidence(screen: DocumentedScreen): String =
        when (screen.verification) {
            DocumentedScreen.Verification.NativeFabricHeadless -> "The in-game test requires identical ARGB pixels in the native Minecraft screen, the Fabric reconstruction and the headless image."
            DocumentedScreen.Verification.LoadedServerFabric -> "A Fabric client/server GameTest captures this image during live inventory checks. Regeneration compares the game version, PNG hash and compiled source hash with the [inventory receipt](../evidence/minecraft-26.3-inventory.properties) without starting a server."
            DocumentedScreen.Verification.FabricHeadless -> "The in-game test compares the Fabric screen and headless image pixel for pixel with the same active resources."
        }
}
