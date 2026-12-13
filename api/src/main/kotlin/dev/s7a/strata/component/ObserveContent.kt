package dev.s7a.strata.component

import dev.s7a.strata.element.Element
import dev.s7a.strata.spi.ComponentEvaluator
import dev.s7a.strata.spi.InternalStrataRuntimeApi
import dev.s7a.strata.spi.InvalidUiDeclarationException

/**
 * Immutable deferred callback adapter retaining a profile evaluator without retaining a callback-lifetime scope.
 * Each owner-thread evaluation creates a fresh scope and retains no partial children on declaration rejection.
 */
@OptIn(InternalStrataRuntimeApi::class)
internal class ObserveContent(
    private val evaluator: ComponentEvaluator?,
    private val content: UiScope.(List<Any?>) -> Unit,
    private val requireSingleRoot: Boolean = false,
) {
    /**
     * Constructs the current optional child with a fresh scope and the captured profile.
     */
    fun evaluate(values: List<Any?>): List<Element> {
        val collect: UiScope.() -> Unit = {
            Stack { content(values) }
        }
        val children =
            try {
                (evaluator?.evaluate(collect) ?: buildComponentTree(collect)).children
            } catch (_: InvalidUiDeclarationException) {
                emptyList()
            }
        return when {
            children.size == 1 -> children
            requireSingleRoot -> listOf(buildComponentTree { Spacer() })
            else -> emptyList()
        }
    }
}
