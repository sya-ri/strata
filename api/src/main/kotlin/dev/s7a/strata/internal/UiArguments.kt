package dev.s7a.strata.internal

import dev.s7a.strata.spi.InternalStrataRuntimeApi
import dev.s7a.strata.spi.InvalidUiDeclarationException

/**
 * Rejects a built-in argument before the declaration reaches a runtime or acquires retained resources.
 * Direct calls still fail as illegal arguments. Screen evaluation recognizes only this dedicated rejection.
 */
@OptIn(InternalStrataRuntimeApi::class)
internal fun requireUiArgument(
    valid: Boolean,
    message: String,
) {
    if (valid.not()) throw InvalidUiDeclarationException(message)
}
