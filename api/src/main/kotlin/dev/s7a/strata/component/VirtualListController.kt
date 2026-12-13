package dev.s7a.strata.component

/**
 * Owner-thread attachment bridge used by [VirtualListState] to resolve index and key jumps.
 */
internal interface VirtualListController<K : Any> {
    /**
     * Resolves and applies [target], returning whether it exists in the current data model.
     */
    fun jump(target: VirtualListJump<K>): Boolean

    /**
     * Samples the source without replacing live rows. Returns a commit operation or null for an invalid revision.
     */
    fun prepareRefresh(): (() -> Unit)?
}
