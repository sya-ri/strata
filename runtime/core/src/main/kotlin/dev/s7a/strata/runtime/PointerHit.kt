package dev.s7a.strata.runtime

/**
 * One node considered for a deferred tap, including its eligibility for the primary press and release.
 * A retained handler may change that eligibility in place before a release or horizontal handoff.
 * Pending gestures drop these entries on capture cancellation, removal, release or the start of a scroll.
 */
internal data class PointerHit(
    val entry: RetainedEntry,
    val acceptsPress: Boolean,
    val acceptsRelease: Boolean,
)
