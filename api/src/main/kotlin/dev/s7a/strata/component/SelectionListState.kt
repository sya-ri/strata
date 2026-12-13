package dev.s7a.strata.component

import dev.s7a.strata.internal.platform.currentOwner

/**
 * Caller-owned selection and navigation state for a generic SelectionList, confined to its construction execution owner.
 *
 * A nullable key represents no selection, while distinct writes reconstruct only the currently materialized rows.
 * Invalid list revisions leave the previous key intact. Correcting the source permits the same request to be retried.
 *
 * @param K stable item key type.
 * @property listState virtual navigation and shared Scrollbar state.
 * @param initialSelection optional initially selected key.
 */
public class SelectionListState<K : Any>(
    public val listState: VirtualListState<K> = VirtualListState(),
    initialSelection: K? = null,
) {
    private val owner = currentOwner()
    private var currentSelection: K? = initialSelection

    /**
     * Current selected key, or null when no row is selected.
     */
    public val selectedKey: K?
        get() {
            checkOwner()
            return currentSelection
        }

    /**
     * Selects [key] and returns whether the value changed.
     */
    public fun select(key: K): Boolean {
        checkOwner()
        if (currentSelection == key || listState.tryRefresh().not()) return false
        currentSelection = key
        return true
    }

    /**
     * Clears the current selection and returns whether a value was removed.
     */
    public fun clearSelection(): Boolean {
        checkOwner()
        if (currentSelection == null || listState.tryRefresh().not()) return false
        currentSelection = null
        return true
    }

    private fun checkOwner() {
        check(currentOwner() == owner) { "SelectionListState requires its execution owner." }
    }
}
