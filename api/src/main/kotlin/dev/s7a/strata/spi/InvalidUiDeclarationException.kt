package dev.s7a.strata.spi

/**
 * Signals a rejected built-in declaration during synchronous construction, before retained mutation.
 * Screen evaluation may keep the last accepted tree or omit the affected region.
 * Only use this signal for data that can become valid on another evaluation.
 * Lifecycle, ownership, extension and arbitrary application failures follow the normal failure path.
 */
@InternalStrataRuntimeApi
public class InvalidUiDeclarationException(
    message: String,
) : IllegalArgumentException(message)
