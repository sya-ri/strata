<!-- Generated file. Do not edit. -->

# Complete screen examples

These examples combine reusable components into complete screens.
Use them to study layout, state ownership, and the boundary between Strata primitives and application-specific composition.
The [component catalog](../reference/components.md) compares the individual building blocks and links to their API details.

- [Confirmation screen](#confirmation-screen)
- [Social Interactions](#screen-social)
- [Synchronized inventory](#screen-inventory)
- [Industrial controller](#screen-industrial)
- [Power milestones](#screen-progress)

## Confirmation screen

The title asks one question. The message names the consequence of returning.
This example preserves the native confirmation layout and its Yes and No labels.
The [keyboard focus example](../guides/modifiers.md#keyboard-focus-and-text-input) shows the same decision with action names and initial focus on staying.

![Confirmation screen](../components/overview.png)

<details><summary>Compiled screen</summary>

```kotlin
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
```

</details>

<details><summary>Component tree</summary>

```text
`- Stack [Size(width=320, height=180)]
  `- Column [Spacing(value=24)]
    |- Column [Spacing(value=8)]
    | |- Text
    | `- Text
    `- Row [Spacing(value=4)]
      |- Button
      `- Button
```

</details>

<a id="screen-social"></a>

## Social Interactions

A Social Interactions reconstruction composes `Text`, `TextField`, `ScrollArea`, `Scrollbar`, `PlayerHead`, and ordinary layout primitives without introducing a purpose-specific SocialEntry component.

![Social Interactions screen showcase](../components/screen-social.png)

The player row remains example-owned because its mute/report relationship is Social-screen domain state. `PlayerHead`, scrolling, text input, text, buttons, and pointer actions remain reusable standard primitives.

<details><summary>Compiled screen</summary>

```kotlin
import dev.s7a.strata.component.Button
import dev.s7a.strata.component.Column
import dev.s7a.strata.component.Image
import dev.s7a.strata.component.ImageSource
import dev.s7a.strata.component.NineSliceCenterMode
import dev.s7a.strata.component.PlayerHead
import dev.s7a.strata.component.PlayerHeadScale
import dev.s7a.strata.component.PlayerSkinSource
import dev.s7a.strata.component.Row
import dev.s7a.strata.component.Stack
import dev.s7a.strata.component.Tab
import dev.s7a.strata.component.Text
import dev.s7a.strata.component.TextField
import dev.s7a.strata.component.TextFieldState
import dev.s7a.strata.component.TextStyle
import dev.s7a.strata.component.UiScope
import dev.s7a.strata.geometry.Insets
import dev.s7a.strata.geometry.IntSize
import dev.s7a.strata.layout.Alignment
import dev.s7a.strata.layout.Arrangement
import dev.s7a.strata.layout.HorizontalAlignment
import dev.s7a.strata.layout.VerticalAlignment
import dev.s7a.strata.modifier.Modifier
import dev.s7a.strata.modifier.background
import dev.s7a.strata.modifier.imageBackground
import dev.s7a.strata.modifier.initialFocus
import dev.s7a.strata.modifier.menuBackground
import dev.s7a.strata.modifier.onActivate
import dev.s7a.strata.modifier.padding
import dev.s7a.strata.modifier.size
import dev.s7a.strata.render.ArgbColor
import dev.s7a.strata.resource.ResourceId
import dev.s7a.strata.ui.UiDefinition

/**
 * Builds the deterministic one-player Minecraft Social Interactions screen from general-purpose primitives.
 *
 * Social-entry composition remains application code: the public runtime supplies PlayerHead, text, actions, images, fields, layout, and active backgrounds without exposing a purpose-specific SocialEntry component.
 *
 * @param panel active-resource `social_interactions/background` source.
 * @param searchIcon active-resource `icon/search` source.
 * @param playerSkin selected player lookup or detached skin source.
 * @param playerName active local player name shown by the native screen.
 * @return one-shot screen definition reproducing the native screen geometry and draw order.
 */
internal fun createSocialScreenDefinition(
    panel: ImageSource = socialPanel,
    searchIcon: ImageSource = socialSearchIcon,
    playerSkin: PlayerSkinSource = PlayerSkinSource.Name("Player0"),
    playerName: String = "Player0",
): UiDefinition {
    val search = TextFieldState("", maxLength = 16)
    return UiDefinition("Social Interactions") {
        Stack(
            modifier =
                Modifier
                    .size(320, 240)
                    .background(ArgbColor(0xFF000000.toInt()))
                    .menuBackground(),
        ) {
            Stack(
                modifier = Modifier.size(320, 176),
                contentAlignment = Alignment.BottomCenter,
            ) {
                Stack(
                    modifier =
                        Modifier
                            .padding(left = 4)
                            .size(236, 112)
                            .imageBackground(
                                panel,
                                Insets.all(8),
                                NineSliceCenterMode.Tiled,
                            ),
                ) {}
            }
            Column(
                modifier = Modifier.size(222, 234).align(Alignment.TopCenter),
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.padding(top = 12)) {
                    Column(
                        modifier = Modifier.size(222, 32),
                        spacing = 14,
                    ) {
                        Text(
                            "Social Interactions",
                            modifier = Modifier.align(HorizontalAlignment.Center),
                        )
                        Text("$playerName - New World - 1 player")
                    }
                    socialPlayerList(search, searchIcon, playerSkin, playerName)
                }
                Button(
                    "Done",
                    width = 200,
                    modifier = Modifier.align(HorizontalAlignment.Center).onActivate {},
                )
            }
        }
    }
}

/**
 * Composes the example's tabs, search control and one deterministic player row.
 */
private fun UiScope.socialPlayerList(
    search: TextFieldState,
    searchIcon: ImageSource,
    playerSkin: PlayerSkinSource,
    playerName: String,
) {
    Row(modifier = Modifier.padding(left = 1, top = 1), spacing = 1) {
        Tab("All", selected = true, width = 73, modifier = Modifier.onActivate {})
        Tab("Hidden", selected = false, width = 73, modifier = Modifier.onActivate {})
        Tab("Blocked", selected = false, width = 73, modifier = Modifier.onActivate {})
    }
    Row(
        modifier = Modifier.padding(left = 5, top = 9),
        spacing = 3,
        verticalAlignment = VerticalAlignment.Center,
    ) {
        Image(
            searchIcon,
            size = IntSize(12, 12),
            modifier = Modifier.padding(top = 2),
        )
        TextField(
            search,
            size = IntSize(200, 15),
            textStyle = TextStyle.Normal,
            modifier = Modifier.initialFocus(),
        )
    }
    Row(
        modifier =
            Modifier
                .padding(left = 3, top = 3)
                .size(216, 32)
                .background(ArgbColor(0xFF4A4A4A.toInt())),
        spacing = 4,
        verticalAlignment = VerticalAlignment.Center,
    ) {
        PlayerHead(source = playerSkin, scale = PlayerHeadScale(3), modifier = Modifier.padding(left = 4))
        Text(playerName)
    }
}

private val socialPanel = ImageSource.Resource(ResourceId("minecraft", "textures/gui/sprites/social_interactions/background.png"))
private val socialSearchIcon = ImageSource.Resource(ResourceId("minecraft", "textures/gui/sprites/icon/search.png"))
```

</details>

<details><summary>Image verification</summary>

Documentation generation freshly renders this frame on the CPU from explicit Minecraft assets without starting the game or creating a GPU context. An independent loaded Fabric GameTest requires exact ARGB equality between the native Minecraft screen, the Strata Fabric screen, and the headless frame; its [native parity receipt](../evidence/minecraft-26.3-parity.properties) is separate from the [headless generation receipt](../components/headless-render.properties).

</details>

<a id="screen-inventory"></a>

## Synchronized inventory

A loaded multiplayer container screen binds its lower grid to the real player inventory and can bind the upper grid to chest, ender-chest, furnace, or custom server-menu storage.

![Synchronized inventory screen showcase](../components/screen-inventory.png)

`Slot` and `SlotBinding` are reusable primitives. The chest-shaped grouping and server menu decide which player, container, ender-chest, furnace, or custom inventory indices each slot binds.

<details><summary>Compiled screen</summary>

```kotlin
import dev.s7a.strata.component.Column
import dev.s7a.strata.component.Grid
import dev.s7a.strata.component.Slot
import dev.s7a.strata.component.SlotBinding
import dev.s7a.strata.component.Slots
import dev.s7a.strata.component.Stack
import dev.s7a.strata.component.Text
import dev.s7a.strata.component.TextStyle
import dev.s7a.strata.component.UiScope
import dev.s7a.strata.layout.Alignment
import dev.s7a.strata.modifier.Modifier
import dev.s7a.strata.modifier.background
import dev.s7a.strata.modifier.containerBackground
import dev.s7a.strata.modifier.menuBackground
import dev.s7a.strata.modifier.padding
import dev.s7a.strata.modifier.size
import dev.s7a.strata.render.ArgbColor
import dev.s7a.strata.ui.UiDefinition

/**
 * Builds a generic chest-shaped screen whose lower 36 Slots are bound to the active player's inventory.
 *
 * The upper grid remains empty unless [primaryContainerBinding] is supplied by a server-owned container test.
 * The returned definition requires the Fabric version adapter and is not renderable by the portable-only headless host.
 *
 * @param primaryPlayerBinding binding used by the first hotbar cell.
 * @param primaryContainerBinding optional binding used by the first upper Container cell.
 * @return one-shot screen definition used to verify live item rendering and authoritative container input in a loaded client.
 */
internal fun createInventorySlotScreenDefinition(
    primaryPlayerBinding: SlotBinding = Slots.playerInventory(0),
    primaryContainerBinding: SlotBinding? = null,
): UiDefinition =
    UiDefinition("Synchronized inventory") {
        Stack(
            modifier =
                Modifier
                    .size(320, 240)
                    .background(ArgbColor(0xFF000000.toInt()))
                    .menuBackground(),
            contentAlignment = Alignment.Center,
        ) {
            Stack(
                modifier = Modifier.containerBackground(rows = 3),
                contentAlignment = Alignment.Center,
            ) {
                Column(
                    modifier = Modifier.size(162, 156),
                    spacing = 3,
                ) {
                    Column(spacing = 2) {
                        Text(
                            "Chest",
                            style = TextStyle.ContainerLabel,
                            modifier = Modifier.padding(left = 1),
                        )
                        Grid(columns = 9) {
                            repeat(27) { index ->
                                if (index == 0 && primaryContainerBinding != null) {
                                    Slot(bind = primaryContainerBinding)
                                } else {
                                    Slot()
                                }
                            }
                        }
                    }
                    playerInventorySection(primaryPlayerBinding)
                }
            }
        }
    }

/**
 * Composes the player's main inventory and hotbar with the caller's first-cell binding.
 */
private fun UiScope.playerInventorySection(primaryPlayerBinding: SlotBinding) {
    Column {
        Text(
            "Inventory",
            style = TextStyle.ContainerLabel,
            modifier = Modifier.padding(left = 1),
        )
        Grid(columns = 9, modifier = Modifier.padding(top = 1)) {
            repeat(27) { index ->
                Slot(bind = Slots.playerInventory(9 + index))
            }
        }
        Grid(columns = 9, modifier = Modifier.padding(top = 4)) {
            repeat(9) { index ->
                Slot(
                    bind =
                        if (index == 0) {
                            primaryPlayerBinding
                        } else {
                            Slots.playerInventory(index)
                        },
                )
            }
        }
    }
}
```

</details>

<details><summary>Image verification</summary>

This image is explicit native evidence from a loaded Fabric client/server GameTest that performs authoritative inventory interaction. Generation verifies its Minecraft version, PNG hash, and current compiled-source hash against the [native inventory receipt](../evidence/minecraft-26.3-inventory.properties); it does not start a server or replace this bound screen with a portable-only substitute.

</details>

<a id="screen-industrial"></a>

## Industrial controller

A resource-pack-aware Mod controller shows fuel flowing through a generator to the item being charged. The picture occupies a single 32-pixel square. Each recessed well belongs to its slot, so the art cannot move the click target.

![Industrial controller screen showcase](../components/screen-industrial.png)

Follow the arrows from the fuel slot to the machine and on to the charging slot. The bar directly under the machine shows its reserve. Hover for the stored amount and capacity. The rate stays in the title row. The [artwork and shape checks](../../integration/docs/artwork/README.md) cover the panel, slots and symbols. The preview has fixed readings, empty slots and a black framebuffer clear. In play the world remains visible outside the panel. The active server menu owns the real items.

<details><summary>Compiled screen</summary>

```kotlin
import dev.s7a.strata.component.Column
import dev.s7a.strata.component.Grid
import dev.s7a.strata.component.Image
import dev.s7a.strata.component.ImageSource
import dev.s7a.strata.component.NineSliceCenterMode
import dev.s7a.strata.component.ProgressBar
import dev.s7a.strata.component.Row
import dev.s7a.strata.component.Slot
import dev.s7a.strata.component.SlotBinding
import dev.s7a.strata.component.Slots
import dev.s7a.strata.component.Stack
import dev.s7a.strata.component.Text
import dev.s7a.strata.component.TextStyle
import dev.s7a.strata.component.UiScope
import dev.s7a.strata.geometry.Insets
import dev.s7a.strata.geometry.IntRect
import dev.s7a.strata.geometry.IntSize
import dev.s7a.strata.layout.Alignment
import dev.s7a.strata.layout.Arrangement
import dev.s7a.strata.layout.HorizontalAlignment
import dev.s7a.strata.layout.VerticalAlignment
import dev.s7a.strata.modifier.Modifier
import dev.s7a.strata.modifier.fillMaxSize
import dev.s7a.strata.modifier.fillMaxWidth
import dev.s7a.strata.modifier.imageBackground
import dev.s7a.strata.modifier.padding
import dev.s7a.strata.modifier.semantics
import dev.s7a.strata.modifier.size
import dev.s7a.strata.modifier.tooltip
import dev.s7a.strata.modifier.width
import dev.s7a.strata.resource.ResourceId
import dev.s7a.strata.semantics.Semantics
import dev.s7a.strata.text.UiText
import dev.s7a.strata.ui.UiDefinition

/**
 * Shows the flow from fuel to a charged item above the player's inventory.
 *
 * The rate and stored energy illustrate one operating state. Only the active menu owns items.
 * A preview can supply pixels through [image] and null bindings to inspect the empty wells.
 */
internal fun createIndustrialScreenDefinition(
    image: (ResourceId) -> ImageSource = ImageSource::Resource,
    fuelBinding: SlotBinding? = Slots.container(0),
    chargeBinding: SlotBinding? = Slots.container(1),
    playerInventory: (Int) -> SlotBinding? = Slots::playerInventory,
    modifier: Modifier = Modifier,
): UiDefinition {
    val panel = image(ResourceId("strata_test", "textures/gui/machine_panel.png"))
    val slot = image(ResourceId("strata_test", "textures/gui/slot_well.png"))
    val generator = image(ResourceId("strata_test", "textures/gui/coal_generator.png"))
    val symbols = image(ResourceId("strata_test", "textures/gui/power_symbols.png"))
    val arrow = IntRect(50, 3, 62, 12)
    val reserve = "3,072 / 4,096 E"
    return UiDefinition("Coal Generator") {
        Stack(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Column(
                modifier =
                    Modifier
                        .size(176, 166)
                        .imageBackground(panel, Insets.all(4), NineSliceCenterMode.Stretched)
                        .padding(left = 7, top = 6, right = 7, bottom = 7),
            ) {
                val well = Modifier.imageBackground(slot)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Coal Generator", style = TextStyle.ContainerLabel)
                    Text("32 E/t", style = TextStyle.ContainerLabel)
                }
                Column(
                    modifier = Modifier.size(162, 57),
                    horizontalAlignment = HorizontalAlignment.Center,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = VerticalAlignment.Bottom,
                    ) {
                        machineSlot("Fuel", fuelBinding, well)
                        Image(symbols, arrow, modifier = Modifier.padding(bottom = 5))
                        Image(generator, size = IntSize(32, 32))
                        Image(symbols, arrow, modifier = Modifier.padding(bottom = 5))
                        machineSlot("Charge", chargeBinding, well)
                    }
                    ProgressBar(
                        0.75,
                        IntSize(32, 8),
                        modifier =
                            Modifier
                                .tooltip("Stored $reserve")
                                .padding(horizontal = 0, vertical = 4)
                                .semantics(Semantics(label = UiText.Literal("Stored energy"), value = UiText.Literal(reserve))),
                    )
                }
                Text("Inventory", style = TextStyle.ContainerLabel)
                Grid(columns = 9, modifier = Modifier.padding(top = 2)) {
                    repeat(27) { Slot(bind = playerInventory(9 + it), modifier = well) }
                }
                Grid(columns = 9, modifier = Modifier.padding(top = 4)) {
                    repeat(9) { Slot(bind = playerInventory(it), modifier = well) }
                }
            }
        }
    }
}

private fun UiScope.machineSlot(
    label: String,
    binding: SlotBinding?,
    well: Modifier,
) {
    Column(Modifier.width(36), spacing = 2, horizontalAlignment = HorizontalAlignment.Center) {
        Text(label, style = TextStyle.ContainerLabel)
        Slot(bind = binding, modifier = well)
    }
}
```

</details>

<details><summary>Image verification</summary>

Documentation generation freshly renders this frame on the CPU from explicit Minecraft assets without starting the game or creating a GPU context. The independent loaded Fabric gate requires exact ARGB equality between the Strata Fabric screen and the headless frame using active resources; its [native parity receipt](../evidence/minecraft-26.3-parity.properties) remains separate from the [headless generation receipt](../components/headless-render.properties).

</details>

<a id="screen-progress"></a>

## Power milestones

The active pack's advancement frames show two completed goals and one remaining task. Each frame exposes the same status in its tooltip and semantics. The links show order. Completion alone says nothing about access.

![Power milestones screen showcase](../components/screen-progress.png)

`progressGraph` stays private to this example because its milestone names and graph meaning belong to this screen. Images, backgrounds, text, buttons, layout, and pointer actions remain reusable primitives.

<details><summary>Compiled screen</summary>

```kotlin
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
```

</details>

<details><summary>Image verification</summary>

Documentation generation freshly renders this frame on the CPU from explicit Minecraft assets without starting the game or creating a GPU context. The independent loaded Fabric gate requires exact ARGB equality between the Strata Fabric screen and the headless frame using active resources; its [native parity receipt](../evidence/minecraft-26.3-parity.properties) remains separate from the [headless generation receipt](../components/headless-render.properties).

</details>

## Image verification

The confirmation and portable screen examples are freshly rendered by the headless runtime from explicit Minecraft assets.
The [headless render receipt](../components/headless-render.properties) identifies their inputs and output images.
Independent loaded-game comparisons are recorded in the [native parity receipt](../evidence/minecraft-26.3-parity.properties).
The synchronized inventory example uses a native capture because its slots require a running client and server; its section records that distinct evidence.
