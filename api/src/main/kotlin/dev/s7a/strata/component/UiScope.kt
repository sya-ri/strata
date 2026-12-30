package dev.s7a.strata.component

import dev.s7a.strata.element.Element
import dev.s7a.strata.internal.platform.currentOwner
import dev.s7a.strata.spi.InternalStrataRuntimeApi
import dev.s7a.strata.spi.InvalidUiDeclarationException
import kotlin.jvm.JvmSynthetic

/**
 * Callback-lifetime scope used to emit immutable element descriptions.
 * A scope is confined to the execution owner that constructs it and remains valid only while its enclosing component callback is running.
 * The scope temporarily retains references to caller-owned immutable [Element] instances and the builder returns the exact single root instance.
 * The protected constructor is reserved for scope implementations in this module and package, as required by Kotlin's sealed hierarchy rules.
 * Application code cannot construct or implement this sealed scope.
 */
@StrataDsl
public sealed class UiScope {
    private val owner = currentOwner()
    private val emittedElements: MutableList<Element> = ArrayList()
    private var active: Boolean = true

    /**
     * Emits one immutable element description.
     * The element is retained by this callback-lifetime scope without being copied, wrapped, registered, or dispatched by component type.
     * The call must run under the scope's construction execution owner while its enclosing callback is active.
     *
     * @param element immutable description to emit.
     * @throws IllegalStateException when called from another execution owner or after the callback has completed.
     */
    public fun element(element: Element) {
        checkUsable()
        emittedElements += element
    }

    /**
     * Checks the callback-lifetime and execution-owner capability of this scope.
     *
     * Internal scope extensions use this guard before creating behavior tied to a scope.
     *
     * @throws IllegalStateException when called from another execution owner or after the callback has completed.
     */
    @JvmSynthetic
    internal fun checkUsable() {
        check(currentOwner() == owner) {
            "UiScope can only be used from its construction execution owner."
        }
        check(active) {
            "UiScope cannot be used after its callback has completed."
        }
    }

    /**
     * Ends the content callback and borrows its private membership in declaration order until [close].
     * The caller must synchronously construct a defensively copying parent or inspect root cardinality before closing the scope in a `finally` block.
     * Never retain this list or pass it to application callbacks.
     * Ending callback access before parent construction also rejects reentry from external property getters.
     *
     * @return callback-owned membership, cleared when the enclosing builder closes the scope.
     */
    @JvmSynthetic
    internal fun borrowChildElements(): List<Element> {
        checkUsable()
        active = false
        return emittedElements
    }

    /**
     * Validates root cardinality and returns the exact single emitted description.
     *
     * @return the sole emitted element instance.
     * @throws IllegalArgumentException when no element or multiple elements were emitted.
     */
    @JvmSynthetic
    @OptIn(InternalStrataRuntimeApi::class)
    internal fun rootElement(): Element =
        when (emittedElements.size) {
            0 -> {
                throw InvalidUiDeclarationException(
                    "A component callback requires exactly one root element, but no elements were emitted.",
                )
            }

            1 -> {
                emittedElements[0]
            }

            else -> {
                throw InvalidUiDeclarationException(
                    "A component callback requires exactly one root element, but multiple elements were emitted.",
                )
            }
        }

    /**
     * Closes this scope so later emission attempts fail and releases its temporary element references.
     * The builder invokes this method after normal return, cardinality failure, or callback failure.
     */
    @JvmSynthetic
    internal fun close() {
        active = false
        emittedElements.clear()
    }

    private class RootScope : UiScope()

    /**
     * Internal construction hooks for the top-level builder.
     */
    internal companion object {
        /**
         * Creates the private root implementation used by [buildComponentTree].
         *
         * @return a fresh callback-lifetime scope.
         */
        @JvmSynthetic
        internal fun createRoot(): UiScope = RootScope()
    }
}

/**
 * Builds one immutable root element from a synchronous declarative callback.
 * The callback runs immediately on the calling thread and must emit exactly one root through [UiScope.element].
 * The returned value is the exact emitted instance, not a wrapper or copied description.
 * The scope is closed in all outcomes, including callback failure and cardinality failure.
 * A callback [Throwable] is propagated unchanged and takes precedence over root-count validation.
 *
 * @param content synchronous callback that emits the root description.
 * @return the exact element emitted by the callback.
 * @throws IllegalArgumentException when the callback emits zero or multiple roots.
 * @throws Throwable when the callback fails; the original throwable is propagated unchanged.
 */
@JvmSynthetic
internal fun buildComponentTree(content: UiScope.() -> Unit): Element {
    val scope = UiScope.createRoot()
    try {
        scope.content()
        return scope.rootElement()
    } finally {
        scope.close()
    }
}

/**
 * Evaluates one component callback without installing a profile runtime.
 *
 * This privileged bridge exists for runtime adapters and structural conformance tests that already own raw [Element] descriptions.
 * Application screens use [dev.s7a.strata.screen.ScreenDefinition], which evaluates its root implicitly.
 * Profile-backed components fail unless an enclosing runtime evaluation is already active on the current thread.
 *
 * @param content callback that must emit exactly one root.
 * @return the exact emitted root element.
 * @throws IllegalArgumentException when [content] emits zero or multiple roots.
 * @throws Throwable when [content] fails; the exact callback failure is propagated.
 */
@InternalStrataRuntimeApi
public fun evaluateComponentTree(content: UiScope.() -> Unit): Element = buildComponentTree(content)
