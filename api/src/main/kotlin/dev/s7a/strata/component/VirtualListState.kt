package dev.s7a.strata.component

import dev.s7a.strata.internal.platform.currentOwner

/**
 * Caller-owned navigation state shared by VirtualList views and optional independent scrollbars, confined to its construction execution owner.
 *
 * Index and key jumps issued before attachment remain pending and are applied when a list model attaches.
 * A refresh issued before attachment also remains pending and is applied before pending navigation.
 * A key jump returns false when the attached model can prove the key is absent; before attachment it is accepted as pending.
 * Multiple views follow the same logical offset with local bounds. The first attached view that resolves a jump supplies the offset.
 *
 * Each view admits the first `Int.MAX_VALUE / rowHeight` rows. Page longer sources before supplying them.
 * A window with more than 4,096 rows including overscan, duplicate keys or missing indexed data presents no rows.
 * Correct the source and call [refresh] or resize the viewport to materialize a new window.
 *
 * @param K stable item key type.
 * @property scrollState position, geometry and immutable content-drag policy; independent scrollbars share its position.
 * @param initialIndex optional initial zero-based item target.
 */
public class VirtualListState<K : Any>(
    public val scrollState: ScrollState = ScrollState(),
    initialIndex: Int? = null,
) {
    private val owner = currentOwner()
    private val controllers = linkedSetOf<VirtualListController<K>>()
    private var refreshPending = false
    private var pending: VirtualListJump<K>? =
        initialIndex?.let { index ->
            require(0 <= index) { "VirtualList initial index must be non-negative." }
            VirtualListJump.Index(index)
        }

    /**
     * Moves the target item to the viewport start or retains the request until attachment.
     *
     * @param index non-negative absolute item index.
     * @return false for negative indices or when no attached model admits the index.
     */
    public fun jumpToIndex(index: Int): Boolean {
        checkOwner()
        return 0 <= index && request(VirtualListJump.Index(index))
    }

    /**
     * Moves the keyed item to the viewport start or retains the request until attachment.
     *
     * @param key stable item key.
     * @return false only when an attached model cannot resolve `key`.
     */
    public fun jumpToKey(key: K): Boolean {
        checkOwner()
        return request(VirtualListJump.Key(key))
    }

    /**
     * Invalidates materialized rows after a caller-owned source or row-presentation mutation.
     *
     * Complete the mutation before calling this method under the state execution owner.
     * A dynamic VirtualList then samples its count exactly once, validates the new range, reconstructs visible rows even when the count is unchanged, and preserves the last visible stable-key anchor when possible.
     * A call without an attached list is coalesced and applied before pending navigation when the next list attaches.
     * Invalid counts and out-of-range anchor lookups keep the last valid window. Use [tryRefresh] to test acceptance.
     *
     * @throws IllegalStateException when called outside the state execution owner.
     */
    public fun refresh() {
        tryRefresh()
    }

    /**
     * Samples every attached view before applying a new revision.
     * Returns false without replacing any window if a count or anchor index is invalid or the resolved row has a different key.
     * Requests with no current view are accepted for the next attachment. Consumer callback failures propagate.
     */
    public fun tryRefresh(): Boolean {
        checkOwner()
        if (controllers.isEmpty()) {
            refreshPending = true
            return true
        }
        val updates =
            controllers.toList().map { view ->
                view to (view.prepareRefresh() ?: return false)
            }
        for ((view, commit) in updates) {
            if (view in controllers) commit()
        }
        return true
    }

    /**
     * Registers one retained list and applies any pending jump.
     */
    internal fun attach(next: VirtualListController<K>) {
        checkOwner()
        check(controllers.add(next)) { "The same VirtualList cannot attach twice." }
        if (refreshPending) {
            next.prepareRefresh()?.invoke()
            refreshPending = false
        }
        pending?.let { target ->
            if (next.jump(target)) pending = null
        }
    }

    /**
     * Releases the exact retained list claim without disturbing Scrollbar observers.
     */
    internal fun detach(current: VirtualListController<K>) {
        checkOwner()
        controllers.remove(current)
    }

    private fun request(target: VirtualListJump<K>): Boolean {
        if (controllers.isEmpty()) {
            pending = target
            return true
        }
        val applied = controllers.toList().any { it in controllers && it.jump(target) }
        if (applied) pending = null
        return applied
    }

    private fun checkOwner() {
        check(currentOwner() == owner) { "VirtualListState requires its execution owner." }
    }
}
