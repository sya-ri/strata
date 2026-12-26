package dev.s7a.strata.integration.minecraft.fabric

import dev.s7a.strata.runtime.minecraft.fabric.mixin.lifecycle.FabricUiKeyMappingAccess
import net.minecraft.client.Minecraft

/**
 * Runs a complete primary click on the client thread and restores the native gameplay queue.
 */
internal fun WorldTestInput.click(expectAttack: Boolean) {
    val attack = Minecraft.getInstance().options.keyAttack
    val access = attack as FabricUiKeyMappingAccess
    val previous = access.strataClicks()
    try {
        button(true)
        check((previous < access.strataClicks()) == expectAttack) { "Incorrect gameplay attack routing, expected attack=$expectAttack" }
    } finally {
        button(false)
        access.strataClicks(previous)
    }
}
