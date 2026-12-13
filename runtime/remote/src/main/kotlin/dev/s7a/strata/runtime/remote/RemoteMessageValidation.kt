package dev.s7a.strata.runtime.remote

/**
 * Reports a terminal invalid message from either session, including direct typed adapter calls.
 */
internal inline fun requireRemoteMessage(
    valid: Boolean,
    message: () -> String,
) {
    if (valid.not()) throw RemoteProtocolException(RemoteFailure.InvalidMessage, message())
}
