package dev.s7a.strata.modifier

import dev.s7a.strata.action.ActionHandler
import dev.s7a.strata.action.ActionKey
import dev.s7a.strata.action.ActionResult
import dev.s7a.strata.projection.BuiltinProjection
import dev.s7a.strata.ui.UiSession
import kotlin.jvm.JvmSynthetic
import kotlin.math.abs
import kotlin.reflect.KClassifier
import kotlin.reflect.KType

/**
 * Marks ordinary consuming component notifications for delivery by the authoritative server primitive.
 * Type-only handlers provide [valueType] and the Kotlin type test at the call site, including mutable collection markers.
 * Unverifiable type arguments skip registration. JavaScript number values must also fit the requested numeric range.
 * The handler remains in the original active chain; only its empty client-side marker is transferable.
 */
@PublishedApi
@JvmSynthetic
internal fun <T : Any> Modifier.onRemoteComponentAction(
    key: ActionKey<in T>,
    source: Any? = null,
    valueType: KType? = null,
    accepts: ((Any) -> Boolean)? = null,
    action: UiSession.(T) -> Unit,
): Modifier {
    if (valueType?.arguments?.any { it.type != null } == true) return this
    val classifier = valueType?.classifier
    return then(
        ActionModifier.Element(
            ActionHandler(key) { value ->
                if (accepts?.invoke(value) == false) return@ActionHandler ActionResult.Ignored
                if (classifier != null && value is Double && value.fitsNumberType(classifier).not()) return@ActionHandler ActionResult.Ignored
                @Suppress("UNCHECKED_CAST")
                action(value as T)
                ActionResult.Consumed
            },
            BuiltinProjection.ComponentAction.properties(),
            source,
        ),
    )
}

// Kotlin/JS represents Byte, Short, Int, Float and Double as JavaScript numbers, so a type test alone admits fractions and overflow.
private fun Double.fitsNumberType(classifier: KClassifier): Boolean =
    when (classifier) {
        Byte::class -> this == toInt().toByte().toDouble()
        Short::class -> this == toInt().toShort().toDouble()
        Int::class -> this == toInt().toDouble()
        Float::class -> isFinite().not() || this == 0.0 || abs(this) in Float.MIN_VALUE.toDouble()..Float.MAX_VALUE.toDouble()
        else -> true
    }
