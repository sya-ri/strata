package dev.s7a.strata.integration.minecraft.fabric

// showcase-source-begin:industrial-screen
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
// showcase-source-end:industrial-screen
