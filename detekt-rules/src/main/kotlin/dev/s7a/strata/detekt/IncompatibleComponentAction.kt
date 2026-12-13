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
import org.jetbrains.kotlin.analysis.api.symbols.KaCallableSymbol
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
     * Reports only fully resolved chains whose handlers all reject the component's value.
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
            if (MAX_CHAIN <= visited.size) return emptyList()
            if (visited.add(current).not() || isEmptyChain(current)) continue
            when (current) {
                is KtParenthesizedExpression -> {
                    pending.add(current.expression ?: return emptyList())
                }

                is KtNameReferenceExpression -> {
                    pending.add(localValue(current) ?: return emptyList())
                }

                is KtDotQualifiedExpression -> {
                    val call = chainCall(current, pending, action) ?: return emptyList()
                    if (matchesIdentity(call, action)) result.add(call)
                }

                else -> {
                    return emptyList()
                }
            }
        }
        return result
    }

    private fun KaSession.isEmptyChain(expression: KtExpression): Boolean = (expression.expressionType as? KaClassType)?.classId?.asSingleFqName() == EMPTY_CHAIN

    private fun KaSession.localValue(reference: KtNameReferenceExpression): KtExpression? {
        val alias = reference.mainReference.resolveToSymbol()?.psi as? KtProperty ?: return null
        return alias.initializer?.takeIf { alias.isLocal && alias.isVar.not() }
    }

    // An unresolved part of the chain can handle the action even when every visible typed handler declines it.
    private fun KaSession.chainCall(
        current: KtDotQualifiedExpression,
        pending: ArrayDeque<KtExpression>,
        action: FqName,
    ): KtCallExpression? {
        val call = current.selectorExpression as? KtCallExpression ?: return null
        val function = functionCall(call) ?: return null
        val id = function.signature.symbol.callableId ?: return null
        if (id.packageName != MODIFIER_PACKAGE) return null
        when (id.asSingleFqName()) {
            THEN -> {
                pending.addAll(function.valueArgumentMapping.keys)
            }

            ON_ACTION -> {
                val key =
                    function.valueArgumentMapping.entries
                        .singleOrNull { it.value.name == KEY }
                        ?.key
                if (mayHandle(key, action)) return null
            }
        }
        pending.add(current.receiverExpression)
        return call
    }

    private fun KaSession.mayHandle(
        key: KtExpression?,
        action: FqName,
    ): Boolean {
        val name = (key as? KtDotQualifiedExpression)?.selectorExpression ?: key
        val reference = name as? KtNameReferenceExpression ?: return true
        val symbol = reference.mainReference.resolveToSymbol() as? KaCallableSymbol ?: return true
        val id = symbol.callableId ?: return true
        return id.classId?.asSingleFqName() != COMPONENT_ACTIONS || id.callableName == ACTION_KEYS[action]
    }

    private companion object {
        const val MAX_CHAIN = 128
        val STATE = Name.identifier("state")
        val KEY = Name.identifier("key")
        val MODIFIER_PACKAGE = FqName("dev.s7a.strata.modifier")
        val EMPTY_CHAIN = FqName("dev.s7a.strata.modifier.Modifier.Companion")
        val THEN = FqName("dev.s7a.strata.modifier.Modifier.then")
        val ON_ACTION = FqName("dev.s7a.strata.modifier.onAction")
        val COMPONENT_ACTIONS = FqName("dev.s7a.strata.action.ComponentActions")
        val CYCLE = FqName("dev.s7a.strata.modifier.onCycle")
        val SELECTION = FqName("dev.s7a.strata.modifier.onSelectionChange")
        val ACTION_KEYS = mapOf(CYCLE to Name.identifier("Cycle"), SELECTION to Name.identifier("SelectionChange"))
        val ACTIONS =
            mapOf(
                "dev.s7a.strata.component.CycleButton" to CYCLE,
                "dev.s7a.strata.component.SelectionList" to SELECTION,
            )
    }
}
