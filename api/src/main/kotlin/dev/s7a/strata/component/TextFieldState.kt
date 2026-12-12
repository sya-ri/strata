package dev.s7a.strata.component

import dev.s7a.strata.internal.platform.scalarAt
import dev.s7a.strata.spi.InternalStrataRuntimeApi

/**
 * Owner-confined mutable value for single-line text fields.
 *
 * The state accepts well-formed Unicode text excluding C0 controls, DEL, NEL (U+0085), line and paragraph separators (U+2028/U+2029), and the section-sign formatting marker.
 * Views share the committed value. Each retains its own caret, focus and pending composition.
 * Reads, writes, observation, and subscription release are confined to the execution owner that constructs the state.
 *
 * @param initialValue initial well-formed single-line text.
 * @property maxLength positive maximum UTF-16 length accepted by [TextFieldState.value].
 * @throws IllegalArgumentException when [TextFieldState.maxLength] is not positive or `initialValue` is unsupported or too long.
 */
public class TextFieldState(
    initialValue: String = "",
    public val maxLength: Int = 32,
) {
    private val observable: ObservableComponentState<String>

    init {
        require(0 < maxLength) { "TextField maximum length must be positive." }
        val initial = requireNotNull(acceptedValue(initialValue)) { "Invalid TextField text or UTF-16 length." }
        observable = ObservableComponentState(initial) {}
    }

    /**
     * Current well-formed single-line Unicode value.
     *
     * A distinct successful write synchronously notifies each attached editor.
     *
     * @throws IllegalArgumentException when a value contains unsupported text or exceeds [TextFieldState.maxLength].
     * @throws IllegalStateException when accessed from another execution owner.
     */
    public var value: String
        get() = observable.get()
        set(value) {
            require(trySetValue(value)) { "Invalid TextField text or UTF-16 length." }
        }

    /**
     * Validates external text without truncating it.
     * Returns false for unsupported text or excessive UTF-16 length, leaving the document unchanged.
     * Accepted text returns true even when the value is unchanged.
     * Owner violations and observer failures still propagate.
     */
    public fun trySetValue(value: String): Boolean {
        observable.checkOwner()
        val accepted = acceptedValue(value) ?: return false
        observable.set(accepted)
        return true
    }

    /**
     * Installs one independent retained observer used by a runtime text-field node.
     *
     * This privileged bridge is not an application event API.
     * The returned release operation is idempotent and confined to the execution owner.
     *
     * @param callback callback invoked synchronously after each distinct successful write.
     * @return an idempotent subscription release operation.
     * @throws IllegalStateException when called from another execution owner.
     */
    @InternalStrataRuntimeApi
    public fun observe(callback: (String) -> Unit): AutoCloseable = observable.observe(callback)

    private fun acceptedValue(value: String): String? {
        if (maxLength < value.length) return null
        var offset = 0
        while (offset < value.length) {
            val codePoint = value.scalarAt(offset)
            if (codePoint in 0xD800..0xDFFF) return null
            if (isAcceptedCodePoint(codePoint).not()) return null
            offset += (if (codePoint < 0x10000) 1 else 2)
        }
        return value
    }

    private fun isAcceptedCodePoint(codePoint: Int): Boolean =
        when (codePoint) {
            0x7F, 0x85, 0xA7, 0x2028, 0x2029 -> false
            else -> 0x20 <= codePoint
        }
}
