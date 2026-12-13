package dev.s7a.strata.runtime.remote

/**
 * Rejects exhausted admission budgets and identity spaces before publishing or reusing an identity.
 * Structural wire validation and user callback failures keep their own terminal reasons.
 */
internal fun requireRemoteCapacity(
    available: Boolean,
    message: String,
) {
    if (available.not()) throw RemoteProtocolException(RemoteFailure.ResourceLimit, message)
}
