package dev.s7a.strata.runtime.web

import kotlinx.coroutines.CancellationException

/**
 * Restrict recovery to the browser resource operation, without invoking application callbacks.
 * Browser policies can reject a load with a native DOMException or a failed promise.
 */
internal inline fun <T : Any> readWebResourceOrNull(read: () -> T): T? =
    runCatching(read).getOrElse { failure ->
        if (failure is CancellationException) throw failure
        null
    }
