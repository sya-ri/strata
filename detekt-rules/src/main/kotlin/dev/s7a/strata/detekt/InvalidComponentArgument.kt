package dev.s7a.strata.detekt

import dev.detekt.api.Config
import dev.detekt.api.Entity
import dev.detekt.api.Finding
import dev.detekt.api.RequiresAnalysisApi
import dev.detekt.api.Rule
import dev.s7a.strata.detekt.CompositionCalls.analyze
import dev.s7a.strata.detekt.CompositionCalls.functionCall
import dev.s7a.strata.detekt.CompositionCalls.identity
import dev.s7a.strata.detekt.CompositionCalls.matchesIdentity
import org.jetbrains.kotlin.analysis.api.KaSession
import org.jetbrains.kotlin.analysis.api.resolution.KaFunctionCall
import org.jetbrains.kotlin.analysis.api.resolution.successfulCallOrNull
import org.jetbrains.kotlin.name.FqName
import org.jetbrains.kotlin.name.Name
import org.jetbrains.kotlin.psi.KtBinaryExpression
import org.jetbrains.kotlin.psi.KtCallExpression
import org.jetbrains.kotlin.psi.KtDotQualifiedExpression
import org.jetbrains.kotlin.psi.KtExpression

/**
 * Reports constants that fail resolved public preconditions independently of the parent layout.
 */
internal class InvalidComponentArgument(
    config: Config,
) : Rule(config, "Pass values in the declared Strata argument domain."),
    RequiresAnalysisApi {
    /**
     * Keeps named, positional and imported aliases equivalent and defers dynamic values to runtime admission.
     */
    override fun visitCallExpression(expression: KtCallExpression) {
        super.visitCallExpression(expression)
        val reason =
            analyze(expression) {
                val name = identity(expression) ?: return@analyze null
                val numeric = ComponentArgumentLimits.declarations[name]
                val identity = FqName(name)
                val strings = ComponentStringArguments.declarations[identity]
                val checksStructure = identity == CHOICE_STATE || name in SIZED_CALLS
                if (numeric == null && strings == null && checksStructure.not()) return@analyze null
                val arguments = functionCall(expression)?.valueArgumentMapping?.entries?.associate { it.value.name to it.key } ?: return@analyze null
                when {
                    identity == CHOICE_STATE -> {
                        invalidChoices(arguments)
                    }

                    name in SIZED_CALLS && hasEmptySize(arguments) -> {
                        "Supply positive preferred dimensions. The parent may still allocate zero space."
                    }

                    else -> {
                        invalidNumbers(arguments, numeric.orEmpty(), identity)
                            ?: strings?.invalid(arguments.mapValues { it.value.evaluate()?.value })
                    }
                }
            }
        if (reason != null) report(Finding(Entity.from(expression), reason))
    }

    private fun KaSession.invalidNumbers(
        arguments: Map<Name, KtExpression>,
        limits: Map<Name, ComponentArgumentLimits.Domain>,
        declaration: FqName,
    ): String? {
        if (declaration == SLIDER_STATE && invalidSliderRange(arguments[RANGE])) {
            return "Slider range endpoints must be finite and strictly increasing."
        }
        val numbers = mutableMapOf<Name, Double>()
        if (declaration == PAN_ZOOM_STATE) {
            // A supplied dynamic expression is unknown. Only omitted arguments take their defaults.
            numbers.putAll(ZOOM_DEFAULTS.filterKeys { it !in arguments })
        }
        for ((parameter, limit) in limits) {
            val value = (arguments[parameter]?.evaluate()?.value as? Number)?.toDouble() ?: continue
            if (limit.accepts(value).not()) return "$parameter must be ${limit.description}."
            numbers[parameter] = value
        }
        return incompatibleValues(numbers, declaration == INSET_TYPE)
    }

    private fun KaSession.invalidSliderRange(value: KtExpression?): Boolean {
        val range = value as? KtBinaryExpression ?: return false
        val call = range.resolveToCall()?.successfulCallOrNull<KaFunctionCall<*>>() ?: return false
        val operation =
            call.signature.symbol.callableId
                ?.asSingleFqName()
        if (operation != RANGE_TO) return false
        val start = range.left?.evaluate()?.value as? Double ?: return false
        val end = range.right?.evaluate()?.value as? Double ?: return false
        return start.isFinite().not() || end.isFinite().not() || end <= start
    }

    private fun incompatibleValues(
        numbers: Map<Name, Double>,
        checkedInsets: Boolean,
    ): String? {
        for ((lower, upper) in ORDERED) {
            val minimum = numbers[lower]
            val maximum = numbers[upper]
            if (minimum != null && maximum != null && maximum < minimum) return "$lower must not exceed $upper."
        }
        if (checkedInsets.not()) return null
        for ((a, b) in INSETS) {
            if (Int.MAX_VALUE < (numbers[a] ?: 0.0) + (numbers[b] ?: 0.0)) return "$a and $b must add up to a representable inset."
        }
        return null
    }

    private fun KaSession.hasEmptySize(arguments: Map<Name, KtExpression>): Boolean =
        arguments.any { (parameter, value) ->
            val size = value.directCall()
            parameter in SIZES &&
                size != null &&
                identity(size)?.let(::FqName) == INT_SIZE &&
                size.valueArguments.any { it.getArgumentExpression()?.evaluate()?.value == 0 }
        }

    private fun KaSession.invalidChoices(arguments: Map<Name, KtExpression>): String? {
        val list = arguments[VALUES]?.directCall() ?: return null
        if (LIST_FACTORIES.none { matchesIdentity(list, it) }) return null
        if (list.valueArguments.isEmpty()) return "A cycle needs at least one option."
        val choices = mutableSetOf<Any>()
        for (item in list.valueArguments) {
            if (item.isSpread) return null
            val value = item.getArgumentExpression()?.evaluate()?.value ?: return null
            if (choices.add(value).not()) return "A cycle cannot contain duplicate options."
        }
        val initial = arguments[INITIAL_VALUE]?.evaluate()?.value ?: return null
        return if (initial in choices) null else "Select an initial value from the declared cycle options."
    }

    private fun KtExpression.directCall(): KtCallExpression? =
        when (this) {
            is KtCallExpression -> this
            is KtDotQualifiedExpression -> selectorExpression as? KtCallExpression
            else -> null
        }

    private companion object {
        val VALUES = Name.identifier("values")
        val INITIAL_VALUE = Name.identifier("initialValue")
        val LIST_FACTORIES = setOf(FqName("kotlin.collections.listOf"), FqName("kotlin.collections.emptyList"))
        val CHOICE_STATE = FqName("dev.s7a.strata.component.CycleButtonState")
        val SLIDER_STATE = FqName("dev.s7a.strata.component.SliderState")
        val RANGE = Name.identifier("range")
        val RANGE_TO = FqName("kotlin.ranges.rangeTo")
        val PAN_ZOOM_STATE = FqName("dev.s7a.strata.component.PanZoomState")
        val ZOOM_DEFAULTS = mapOf(Name.identifier("minimumZoom") to 1.0, Name.identifier("maximumZoom") to 64.0, Name.identifier("initialZoom") to 1.0)
        val INSET_TYPE = FqName("dev.s7a.strata.geometry.Insets")
        val INT_SIZE = FqName("dev.s7a.strata.geometry.IntSize")
        val SIZED_CALLS =
            setOf(
                "dev.s7a.strata.component.Canvas",
                "dev.s7a.strata.component.LoadingIndicator",
                "dev.s7a.strata.component.ProgressBar",
                "dev.s7a.strata.component.SelectionList",
                "dev.s7a.strata.component.VirtualList",
                "dev.s7a.strata.component.TextAreaViewport.Size",
                "dev.s7a.strata.component.TextField",
                "dev.s7a.strata.modifier.scaleToFit",
            )
        val SIZES = setOf("size", "viewportSize", "contentSize").map(Name::identifier).toSet()
        val ORDERED =
            listOf("min" to "max", "minWidth" to "maxWidth", "minHeight" to "maxHeight", "minimumZoom" to "maximumZoom", "minimumZoom" to "initialZoom", "initialZoom" to "maximumZoom")
                .map { Name.identifier(it.first) to Name.identifier(it.second) }
        val INSETS = listOf("left" to "right", "top" to "bottom").map { Name.identifier(it.first) to Name.identifier(it.second) }
    }
}
