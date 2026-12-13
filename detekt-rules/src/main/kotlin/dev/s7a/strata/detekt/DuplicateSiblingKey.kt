package dev.s7a.strata.detekt

import dev.detekt.api.Config
import dev.detekt.api.Entity
import dev.detekt.api.Finding
import dev.detekt.api.RequiresAnalysisApi
import dev.detekt.api.Rule
import dev.s7a.strata.detekt.CompositionCalls.functionCall
import dev.s7a.strata.detekt.CompositionCalls.identity
import dev.s7a.strata.detekt.CompositionCalls.isBuiltinComponent
import org.jetbrains.kotlin.analysis.api.KaSession
import org.jetbrains.kotlin.analysis.api.analyze
import org.jetbrains.kotlin.idea.references.mainReference
import org.jetbrains.kotlin.name.FqName
import org.jetbrains.kotlin.name.Name
import org.jetbrains.kotlin.psi.KtCallExpression
import org.jetbrains.kotlin.psi.KtDotQualifiedExpression
import org.jetbrains.kotlin.psi.KtExpression
import org.jetbrains.kotlin.psi.KtLambdaExpression
import org.jetbrains.kotlin.psi.KtNameReferenceExpression
import org.jetbrains.kotlin.psi.KtProperty

/**
 * Finds duplicate constant ElementKey values among unconditional standard children of one layout.
 * Conditional blocks, arbitrary wrappers and mutable keys remain subject to runtime validation.
 */
internal class DuplicateSiblingKey(
    config: Config,
) : Rule(config, "Give each keyed child a unique identity within its parent."),
    RequiresAnalysisApi {
    /**
     * Compares siblings in the current layout only. Nested layouts run their own check.
     */
    override fun visitCallExpression(expression: KtCallExpression) {
        super.visitCallExpression(expression)
        val duplicates = analyze(expression) { duplicates(expression) }
        duplicates.forEach { report(Finding(Entity.from(it), "This key already belongs to a child of the same layout.")) }
    }

    private fun KaSession.duplicates(parent: KtCallExpression): List<KtExpression> {
        if ((identity(parent) in LAYOUTS).not()) return emptyList()
        val content = argument(parent, CONTENT) as? KtLambdaExpression ?: return emptyList()
        val children = content.bodyExpression?.statements.orEmpty()
        val calls = children.filterIsInstance<KtCallExpression>()
        if (calls.size != children.size || calls.any { isBuiltinComponent(it).not() }) return emptyList()
        val seen = mutableSetOf<Any>()
        return calls.mapNotNull { child ->
            val key = argument(child, KEY) ?: return@mapNotNull null
            val value = constantKey(key) ?: return@mapNotNull null
            key.takeIf { seen.add(value).not() }
        }
    }

    private fun KaSession.argument(
        call: KtCallExpression,
        name: Name,
    ): KtExpression? =
        functionCall(call)
            ?.valueArgumentMapping
            ?.entries
            ?.firstOrNull { it.value.name == name }
            ?.key

    private fun KaSession.constantKey(key: KtExpression): Any? {
        val literal =
            if (key is KtNameReferenceExpression) {
                val alias = key.mainReference.resolveToSymbol()?.psi as? KtProperty ?: return null
                if (alias.isVar || alias.isLocal.not()) return null
                alias.initializer
            } else {
                key
            }
        val call = (if (literal is KtDotQualifiedExpression) literal.selectorExpression else literal) as? KtCallExpression ?: return null
        if (identity(call)?.let(::FqName) != ELEMENT_KEY) return null
        return argument(call, VALUE)?.evaluate()?.value
    }

    private companion object {
        val CONTENT = Name.identifier("content")
        val KEY = Name.identifier("key")
        val VALUE = Name.identifier("value")
        val ELEMENT_KEY = FqName("dev.s7a.strata.element.ElementKey")
        val LAYOUTS = setOf("Row", "Column", "FlowRow", "Grid", "Stack").map { "dev.s7a.strata.component.$it" }.toSet()
    }
}
