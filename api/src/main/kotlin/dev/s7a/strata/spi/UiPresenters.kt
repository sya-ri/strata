package dev.s7a.strata.spi

import dev.s7a.strata.screen.ScreenRuntimeUnavailableException
import dev.s7a.strata.ui.UiDefinition
import dev.s7a.strata.ui.UiOpenResult
import dev.s7a.strata.ui.UiSession
import kotlin.concurrent.atomics.AtomicReference
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.jvm.JvmSynthetic

/**
 * Process-wide installation of the platform presenter, never of an event's current session.
 */
@InternalStrataRuntimeApi
@OptIn(ExperimentalAtomicApi::class)
public object UiPresenters {
    private val current = AtomicReference<Entry?>(null)

    /**
     * Installs exactly one presenter; the returned idempotent handle removes only this installation.
     */
    public fun install(presenter: UiPresenter): AutoCloseable = checkNotNull(installOrNull(presenter)) { "A Strata UI runtime is already installed." }

    /**
     * Captures the presenter owner for [UiDefinition.tryOpen].
     * Returns null if another presenter owns the installation.
     */
    public fun installOrNull(presenter: UiPresenter): AutoCloseable? {
        val entry = Entry(presenter)
        return if (current.compareAndSet(null, entry)) Registration(entry) else null
    }

    private class Entry(
        val presenter: UiPresenter,
    ) {
        val owner = RuntimeExecutionOwner.current()
    }

    private class Registration(
        entry: Entry,
    ) : AutoCloseable {
        private val entry = AtomicReference<Entry?>(entry)

        override fun close() {
            val installed = entry.exchange(null) ?: return
            val _ = current.compareAndSet(installed, null)
        }
    }

    /**
     * Claim the payload before calling the platform so a racing close can never fail inside the presenter.
     * A private handoff keeps the existing presenter contract and avoids catching application exceptions.
     */
    @JvmSynthetic
    internal fun tryPresent(definition: UiDefinition): UiOpenResult {
        val entry = current.load() ?: return UiOpenResult.RuntimeUnavailable
        if (entry.owner != RuntimeExecutionOwner.current()) return UiOpenResult.WrongOwner
        val payload = definition.transferOrNull() ?: return UiOpenResult.DefinitionUnavailable
        val handoff =
            with(payload) {
                UiDefinition(title, presentation, category, inputPolicy, visibility, hudOrder, pausesGame, content)
            }
        return UiOpenResult.Opened(handoff.use(entry.presenter::present))
    }

    /**
     * Calls the presenter synchronously; missing runtime leaves the definition available.
     */
    public fun present(definition: UiDefinition): UiSession = (current.load()?.presenter ?: throw ScreenRuntimeUnavailableException()).present(definition)
}
