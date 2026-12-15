package dev.s7a.strata.runtime.minecraft.fabric

import net.minecraft.client.input.KeyEvent

/**
 * Creates a non-repeating key event for the native input mapping assertions.
 */
internal fun nativeKeyEvent(
    key: Int,
    scan: Int,
    modifiers: Int,
): KeyEvent = KeyEvent(key, scan, modifiers, false)
