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

These examples combine reusable components into complete screens.
Use them to study layout, state ownership, and the boundary between Strata primitives and application-specific composition.
The [component catalog](../reference/components.md) compares the individual building blocks and links to their API details.

- [Confirmation screen](#confirmation-screen)
${screens.joinToString("\n") { screen -> "- [${screen.title}](#${screen.slug})" }}

## Confirmation screen

The title asks one question. The message names the consequence of returning.
This example preserves the native confirmation layout and its Yes and No labels.
The [keyboard focus example](../guides/modifiers.md#keyboard-focus-and-text-input) shows the same decision with action names and initial focus on staying.

![Confirmation screen](../components/overview.png)

<details><summary>Compiled screen</summary>

```kotlin
${overview.source}
```

</details>

<details><summary>Component tree</summary>

```text
${overview.tree}
```

</details>

${screens.joinToString("\n\n") { screen -> screen.section.trimEnd('\n') }}

## Image verification

The confirmation and portable screen examples are freshly rendered by the headless runtime from explicit Minecraft assets.
The [headless render receipt](../components/headless-render.properties) identifies their inputs and output images.
Independent loaded-game comparisons are recorded in the [native parity receipt](../evidence/minecraft-26.3-parity.properties).
The synchronized inventory example uses a native capture because its slots require a running client and server; its section records that distinct evidence.
""".replace("\r\n", "\n").replace('\r', '\n').trimEnd('\n') + "\n"

    /**
     * Builds one complete-screen section containing its image, compiled source, generation provenance, independent evidence class, and primitive-boundary guidance.
     *
     * @param spec typed screen catalog metadata.
     * @param source extracted compiled-example source.
     * @return UTF-8-ready LF Markdown with one terminal newline.
     */
    internal fun section(
        spec: ScreenScenario,
        source: String,
    ): String =
        """<a id="screen-${spec.screen.slug}"></a>

## ${spec.screen.title}

${summary(spec.screen)}

![${spec.screen.title} screen showcase](../components/screen-${spec.screen.slug}.png)

${primitiveBoundary(spec.screen)}

<details><summary>Compiled screen</summary>

```kotlin
$source
```

</details>

<details><summary>Image verification</summary>

${evidence(spec.screen)}

</details>
""".replace("\r\n", "\n").replace('\r', '\n').trimEnd('\n') + "\n"

    private fun summary(screen: DocumentedScreen): String =
        when (screen) {
            DocumentedScreen.SocialInteractions -> "A Social Interactions reconstruction composes `Text`, `TextField`, `ScrollArea`, `Scrollbar`, `PlayerHead`, and ordinary layout primitives without introducing a purpose-specific SocialEntry component."
            DocumentedScreen.SynchronizedInventory -> "A loaded multiplayer container screen binds its lower grid to the real player inventory and can bind the upper grid to chest, ender-chest, furnace, or custom server-menu storage."
            DocumentedScreen.IndustrialController -> "A resource-pack-aware Mod controller shows fuel flowing through a generator to the item being charged. The picture occupies a single 32-pixel square. Each recessed well belongs to its slot, so the art cannot move the click target."
            DocumentedScreen.PowerMilestones -> "The active pack's advancement frames show two completed goals and one remaining task. Each frame exposes the same status in its tooltip and semantics. The links show order. Completion alone says nothing about access."
        }

    private fun evidence(screen: DocumentedScreen): String =
        when (screen.verification) {
            DocumentedScreen.Verification.NativeFabricHeadless -> "Documentation generation freshly renders this frame on the CPU from explicit Minecraft assets without starting the game or creating a GPU context. An independent loaded Fabric GameTest requires exact ARGB equality between the native Minecraft screen, the Strata Fabric screen, and the headless frame; its [native parity receipt](../evidence/minecraft-26.3-parity.properties) is separate from the [headless generation receipt](../components/headless-render.properties)."
            DocumentedScreen.Verification.LoadedServerFabric -> "This image is explicit native evidence from a loaded Fabric client/server GameTest that performs authoritative inventory interaction. Generation verifies its Minecraft version, PNG hash, and current compiled-source hash against the [native inventory receipt](../evidence/minecraft-26.3-inventory.properties); it does not start a server or replace this bound screen with a portable-only substitute."
            DocumentedScreen.Verification.FabricHeadless -> "Documentation generation freshly renders this frame on the CPU from explicit Minecraft assets without starting the game or creating a GPU context. The independent loaded Fabric gate requires exact ARGB equality between the Strata Fabric screen and the headless frame using active resources; its [native parity receipt](../evidence/minecraft-26.3-parity.properties) remains separate from the [headless generation receipt](../components/headless-render.properties)."
        }

    private fun primitiveBoundary(screen: DocumentedScreen): String =
        when (screen) {
            DocumentedScreen.SocialInteractions -> "The player row remains example-owned because its mute/report relationship is Social-screen domain state. `PlayerHead`, scrolling, text input, text, buttons, and pointer actions remain reusable standard primitives."
            DocumentedScreen.SynchronizedInventory -> "`Slot` and `SlotBinding` are reusable primitives. The chest-shaped grouping and server menu decide which player, container, ender-chest, furnace, or custom inventory indices each slot binds."
            DocumentedScreen.IndustrialController -> "Follow the arrows from the fuel slot to the machine and on to the charging slot. The bar directly under the machine shows its reserve. Hover for the stored amount and capacity. The rate stays in the title row. The [artwork and shape checks](../../integration/docs/artwork/README.md) cover the panel, slots and symbols. The preview has fixed readings, empty slots and a black framebuffer clear. In play the world remains visible outside the panel. The active server menu owns the real items."
            DocumentedScreen.PowerMilestones -> "`progressGraph` stays private to this example because its milestone names and graph meaning belong to this screen. Images, backgrounds, text, buttons, layout, and pointer actions remain reusable primitives."
        }
}
