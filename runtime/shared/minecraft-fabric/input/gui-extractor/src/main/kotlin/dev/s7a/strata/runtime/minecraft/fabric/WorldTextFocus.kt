package dev.s7a.strata.runtime.minecraft.fabric

import net.minecraft.client.Minecraft
import net.minecraft.client.gui.components.events.GuiEventListener

/**
 * Requests native text composition only while a world editor owns focus.
 */
internal object WorldTextFocus : GuiEventListener {
    private var active = false

    override fun isFocused(): Boolean = active

    override fun setFocused(focused: Boolean) {
        if (active == focused) return
        active = focused
        Minecraft.getInstance().onTextInputFocusChange(this, focused)
    }
}
