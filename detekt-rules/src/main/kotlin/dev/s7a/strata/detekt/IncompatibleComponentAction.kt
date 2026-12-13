package dev.s7a.strata.detekt

import dev.detekt.api.Config
import dev.detekt.api.Entity
import dev.detekt.api.Finding
import dev.detekt.api.RequiresAnalysisApi
import dev.detekt.api.Rule
import dev.s7a.strata.detekt.CompositionCalls.functionCall
import dev.s7a.strata.detekt.CompositionCalls.identity
import dev.s7a.strata.detekt.CompositionCalls.matchesIdentity
import dev.s7a.strata.detekt.CompositionCalls.modifiers
import org.jetbrains.kotlin.analysis.api.KaSession
import org.jetbrains.kotlin.analysis.api.analyze
import org.jetbrains.kotlin.analysis.api.symbols.KaSymbolModality
import org.jetbrains.kotlin.analysis.api.types.KaClassType
import org.jetbrains.kotlin.idea.references.mainReference
import org.jetbrains.kotlin.name.FqName
import org.jetbrains.kotlin.name.Name
import org.jetbrains.kotlin.psi.KtCallExpression
import org.jetbrains.kotlin.psi.KtDotQualifiedExpression
import org.jetbrains.kotlin.psi.KtExpression
import org.jetbrains.kotlin.psi.KtNameReferenceExpression
import org.jetbrains.kotlin.psi.KtParenthesizedExpression
import org.jetbrains.kotlin.psi.KtProperty

/**
 * Compares the state value or key with handlers in a resolved Strata modifier chain.
 * Open types may overlap and shared chains may intentionally contain alternative handlers.
 */
internal class IncompatibleComponentAction(
    config: Config,
) : Rule(config, "Use a component action that can receive the state value or row key."),
    RequiresAnalysisApi {
    /**
     * Reports only chains whose known handlers all reject the component's value.
     */
    override fun visitCallExpression(expression: KtCallExpression) {
        super.visitCallExpression(expression)
        val mismatch =
            analyze(expression) {
                val action = ACTIONS[identity(expression)] ?: return@analyze null
                val state =
                    functionCall(expression)
                        ?.valueArgumentMapping
                        ?.values
                        ?.singleOrNull { it.name == STATE }
                        ?.returnType as? KaClassType
                val value = state?.typeArguments?.singleOrNull()?.type as? KaClassType ?: return@analyze null
                val modifier = modifiers(expression).singleOrNull() ?: return@analyze null
                val handlers = handlers(modifier, action)
                if (handlers.isNotEmpty() && handlers.all { rejects(it, value) }) modifier else null
            }
        if (mismatch != null) {
            report(Finding(Entity.from(mismatch), "No matching handler can receive this choice or key. Pass the component state to onCycle or onSelectionChange."))
        }
    }

    private fun KaSession.rejects(
        expression: KtCallExpression,
        value: KaClassType,
    ): Boolean {
        val call = functionCall(expression) ?: return false
        val parameter = call.typeArgumentsMapping.values.singleOrNull() as? KaClassType ?: return false
        val bound = call.valueArgumentMapping.values.any { it.name == STATE }
        if (bound.not() && parameter.typeArguments.any { it.type != null }) return true
        if (value.isSubtypeOf(parameter) || parameter.isSubtypeOf(value)) return false
        return value.expandedSymbol?.modality == KaSymbolModality.FINAL || parameter.expandedSymbol?.modality == KaSymbolModality.FINAL
    }

    private fun KaSession.handlers(
        modifier: KtExpression,
        action: FqName,
    ): List<KtCallExpression> {
        val pending = ArrayDeque(listOf(modifier))
        val visited = mutableSetOf<KtExpression>()
        val result = mutableListOf<KtCallExpression>()
        while (pending.isNotEmpty()) {
            val current = pending.removeLast()
            if (visited.add(current).not()) continue
            if (MAX_CHAIN < visited.size) return emptyList()
            val call = nextCall(current, pending)
            if (call != null && matchesIdentity(call, action)) result.add(call)
        }
        return result
    }

    private fun KaSession.nextCall(
        current: KtExpression,
        pending: ArrayDeque<KtExpression>,
    ): KtCallExpression? {
        when (current) {
            is KtParenthesizedExpression -> {
                current.expression?.let(pending::add)
            }

            is KtNameReferenceExpression -> {
                val alias = current.mainReference.resolveToSymbol()?.psi as? KtProperty
                if (alias != null && alias.isLocal && alias.isVar.not()) alias.initializer?.let(pending::add)
            }

            is KtDotQualifiedExpression -> {
                val call = current.selectorExpression as? KtCallExpression ?: return null
                val function = functionCall(call) ?: return null
                if (function.signature.symbol.callableId
                        ?.packageName != MODIFIER_PACKAGE
                ) {
                    return null
                }
                if (matchesIdentity(call, THEN)) pending.addAll(function.valueArgumentMapping.keys)
                pending.add(current.receiverExpression)
                return call
            }

            is KtCallExpression -> {
                return current
            }
        }
        return null
    }

    private companion object {
        const val MAX_CHAIN = 128
        val STATE = Name.identifier("state")
        val MODIFIER_PACKAGE = FqName("dev.s7a.strata.modifier")
        val THEN = FqName("dev.s7a.strata.modifier.Modifier.then")
        val ACTIONS =
            mapOf(
                "dev.s7a.strata.component.CycleButton" to FqName("dev.s7a.strata.modifier.onCycle"),
                "dev.s7a.strata.component.SelectionList" to FqName("dev.s7a.strata.modifier.onSelectionChange"),
            )
    }
}
