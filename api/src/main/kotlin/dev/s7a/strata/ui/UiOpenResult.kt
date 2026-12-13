package dev.s7a.strata.ui

/**
 * Synchronous local admission outcome for [UiDefinition.tryOpen].
 * After admission, consult [UiSession.status] for presentation and lifecycle changes.
 */
public sealed interface UiOpenResult {
    /**
     * The presenter accepted ownership and returned its session handle.
     */
    public data class Opened(
        public val session: UiSession,
    ) : UiOpenResult

    /**
     * No local presenter is installed. The caller can retry later.
     */
    public data object RuntimeUnavailable : UiOpenResult

    /**
     * Retry on the execution owner that installed the presenter.
     */
    public data object WrongOwner : UiOpenResult

    /**
     * The definition was closed or already transferred. Create a new one to open again.
     */
    public data object DefinitionUnavailable : UiOpenResult
}
