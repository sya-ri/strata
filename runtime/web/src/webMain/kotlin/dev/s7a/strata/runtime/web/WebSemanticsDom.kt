package dev.s7a.strata.runtime.web

import dev.s7a.strata.runtime.semantics.SemanticsEntry
import dev.s7a.strata.semantics.Semantics
import dev.s7a.strata.semantics.SemanticsRole
import org.w3c.dom.HTMLElement

/**
 * Projects immutable common semantics without owning behavior or retaining a live node.
 */
internal object WebSemanticsDom {
    /**
     * Combines outer modifier overrides with the native component's semantics for each logical owner.
     */
    fun entries(entries: List<SemanticsEntry>): List<SemanticsEntry> {
        val owners = LinkedHashMap<Long, SemanticsEntry>()
        entries.forEach { entry ->
            val owner = entry.owner ?: return@forEach
            val previous = owners[owner.identity]
            val first = previous?.semantics
            val next = entry.semantics
            owners[owner.identity] =
                if (first == null) {
                    entry
                } else {
                    SemanticsEntry(
                        previous.bounds,
                        Semantics(first.label ?: next.label, first.role ?: next.role, first.value ?: next.value, first.disabled || next.disabled, first.selected ?: next.selected, first.checked ?: next.checked),
                        checkNotNull(previous.owner),
                    )
                }
        }
        return owners.values.toList()
    }

    /**
     * Selects a native element kind for a custom semantic surface.
     */
    fun tag(role: SemanticsRole?): String = if (role == SemanticsRole.Button || role == SemanticsRole.CycleButton) "button" else "span"

    /**
     * Applies role, state and native focus eligibility to an existing presentation or a transparent surface.
     */
    fun update(
        element: HTMLElement,
        entry: SemanticsEntry?,
        proxy: Boolean,
        resources: WebUiResources,
    ) {
        val owner = entry?.let { checkNotNull(it.owner) }
        val value = entry?.semantics
        val focusable = owner?.focusable == true && value?.disabled == false
        element.syncAttribute("data-strata-owner", owner?.identity?.toString())
        element.syncAttribute("role", value?.let { role(it.role) })
        element.syncAttribute("aria-label", value?.label?.let(resources::resolveText))
        element.syncAttribute("aria-valuetext", value?.value?.let(resources::resolveText))
        element.syncAttribute("aria-disabled", value?.disabled?.toString())
        val bounds = owner?.visibleBounds
        element.syncAttribute("aria-hidden", if (bounds?.width == 0 || bounds?.height == 0) "true" else null)
        syncControlState(element, value)
        element.syncAttribute("tabindex", value?.let { if (focusable) "0" else "-1" })
        if (proxy && value != null) {
            val style = element.style
            style.backgroundColor = "transparent"
            style.border = "0"
            style.padding = "0"
            style.color = "transparent"
            style.textShadow = ""
            style.fontSize = "0px"
            style.outline = "none"
            style.boxShadow = "none"
            style.setProperty("pointer-events", if (focusable) "auto" else "none")
        }
    }

    private fun syncControlState(
        element: HTMLElement,
        value: Semantics?,
    ) {
        val selected = value?.selected?.toString()
        val button = value?.role == SemanticsRole.Button
        element.syncAttribute("aria-pressed", if (button) selected else null)
        element.syncAttribute("aria-selected", if (button) null else selected)
        element.syncAttribute("aria-checked", value?.checked?.toString())
        element.syncAttribute("aria-multiline", if (value?.role == SemanticsRole.TextArea) "true" else null)
    }

    private fun role(role: SemanticsRole?): String? =
        when (role) {
            SemanticsRole.Button, SemanticsRole.CycleButton -> "button"
            SemanticsRole.TextField, SemanticsRole.TextArea -> "textbox"
            SemanticsRole.Tab -> "tab"
            SemanticsRole.Checkbox -> "checkbox"
            SemanticsRole.Slider -> "slider"
            SemanticsRole.ProgressBar -> "progressbar"
            SemanticsRole.SelectionList -> "listbox"
            SemanticsRole.Text -> null
            else -> "group"
        }
}
