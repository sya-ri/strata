package dev.s7a.strata.runtime.spi

import dev.s7a.strata.spi.InternalStrataRuntimeApi

/**
 * Detached identity and primary button eligibility of one candidate for a deferred native tap.
 * The tree-local [identity] survives compatible updates, while [acceptsPress] and [acceptsRelease] can change with a button filter.
 * Compare the complete ordered snapshot returned by [RuntimeUiSession.pointerTargetsAt] before replaying a tap.
 */
@InternalStrataRuntimeApi
public data class RuntimePointerTarget(
    public val identity: Long,
    public val acceptsPress: Boolean,
    public val acceptsRelease: Boolean,
)
