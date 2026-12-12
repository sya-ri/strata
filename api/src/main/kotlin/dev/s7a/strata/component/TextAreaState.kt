package dev.s7a.strata.component

import dev.s7a.strata.internal.platform.appendScalar
import dev.s7a.strata.internal.platform.scalarAt
import dev.s7a.strata.spi.InternalStrataRuntimeApi

/**
 * Owner-confined mutable text and vertical scroll position for multiline editors.
 *
 * Accepted input is well-formed Unicode with LF line breaks.
 * CRLF, CR, VT, FF, NEL, line separator, and paragraph separator normalize to LF before the UTF-16 length limit is applied.
 * Other C0 controls, DEL, isolated surrogates, and the section-sign formatting marker are rejected without changing state.
 * Views share committed text and scroll position. Each retains its own caret, focus and pending composition.
 * Reads, writes, observation, and subscription release are confined to the construction execution owner.
 *
 * @param initialValue initial text, normalized before storage.
 * @property maxLength positive maximum UTF-16 length of the normalized [TextAreaState.value].
 * @throws IllegalArgumentException when [TextAreaState.maxLength] is not positive or `initialValue` is unsupported or too long after normalization.
 */
public class TextAreaState(
    initialValue: String = "",
    public val maxLength: Int = 32767,
) {
    private val ownedScrollState: ScrollState = ScrollState()
    private val observable: ObservableComponentState<String>

    init {
        require(0 < maxLength) { "TextArea maximum length must be positive." }
        val initial = requireNotNull(acceptedValue(initialValue)) { "Invalid TextArea text or UTF-16 length." }
        observable = ObservableComponentState(initial) {}
    }

    /**
     * Current well-formed Unicode text with canonical LF line breaks.
     *
     * A distinct normalized write synchronously notifies each attached editor.
     * Equivalent newline spellings do not notify again or replace the owned scroll state.
     *
     * @throws IllegalArgumentException when text is unsupported or its normalized UTF-16 length exceeds [TextAreaState.maxLength].
     * @throws IllegalStateException when accessed from another execution owner.
     */
    public var value: String
        get() = observable.get()
        set(value) {
            require(trySetValue(value)) { "Invalid TextArea text or UTF-16 length." }
        }

    /**
     * Validates external text without truncating it.
     * Returns false for unsupported text or excessive normalized UTF-16 length, leaving the document unchanged.
     * Accepted text returns true even when normalization produces the same value.
     * Owner violations and observer failures still propagate.
     */
    public fun trySetValue(value: String): Boolean {
        observable.checkOwner()
        val accepted = acceptedValue(value) ?: return false
        observable.set(accepted)
        return true
    }

    /**
     * Stable owned vertical position shared by the editor and optional external scrollbars.
     *
     * Its lifetime matches this state and it is not replaced by value writes or observer release.
     * Runtime geometry clamps the position after layout; assigning [TextAreaState.value] alone does not reset it.
     *
     * @throws IllegalStateException when accessed from another execution owner.
     */
    public val scrollState: ScrollState
        get() {
            observable.checkOwner()
            return ownedScrollState
        }

    /**
     * Installs one independent retained text observer used by a runtime text-area node.
     *
     * This privileged bridge is not an application event API.
     * The returned release operation is idempotent and confined to the execution owner.
     * Releasing it does not release the caller-owned text or scroll state.
     *
     * @param callback callback invoked synchronously after each distinct normalized write.
     * @return an idempotent subscription release operation.
     * @throws IllegalStateException when called from another execution owner.
     */
    @InternalStrataRuntimeApi
    public fun observe(callback: (String) -> Unit): AutoCloseable = observable.observe(callback)

    private fun acceptedValue(value: String): String? {
        val result = StringBuilder(minOf(value.length, maxLength))
        var offset = 0
        while (offset < value.length) {
            val codePoint = value.scalarAt(offset)
            if (codePoint in 0xD800..0xDFFF) return null
            when (codePoint) {
                0x0A, 0x0B, 0x0C, 0x0D, 0x85, 0x2028, 0x2029 -> {
                    result.append('\n')
                    if (codePoint == 0x0D && offset + 1 < value.length && value[offset + 1] == '\n') offset += 1
                }

                else -> {
                    if (codePoint < 0x20 || codePoint == 0x7F || codePoint == 0xA7) return null
                    result.appendScalar(codePoint)
                }
            }
            if (maxLength < result.length) return null
            offset += (if (codePoint < 0x10000) 1 else 2)
        }
        return result.toString()
    }
}
