package dev.s7a.strata.modifier

import dev.s7a.strata.action.ActionHandler
import dev.s7a.strata.action.ActionKey
import dev.s7a.strata.action.ActionResult
import dev.s7a.strata.projection.BuiltinProjection
import dev.s7a.strata.ui.UiSession
import kotlin.jvm.JvmSynthetic
import kotlin.reflect.KClass
import kotlin.reflect.KType

/**
 * Marks ordinary consuming component notifications for delivery by the authoritative server primitive.
 * The handler remains in the original active chain; only its empty client-side marker is transferable.
 */
@PublishedApi
@JvmSynthetic
internal fun <T : Any> Modifier.onRemoteComponentAction(
    key: ActionKey<in T>,
    source: Any? = null,
    type: KType? = null,
    action: UiSession.(T) -> Unit,
): Modifier {
    // Erased type arguments cannot prove that every payload is safe. The state overload supplies that proof.
    val classifier = type?.classifier as? KClass<*>
    if (type != null && (classifier == null || type.arguments.any { it.type != null })) return this
    return then(
        ActionModifier.Element(
            ActionHandler(key) { value ->
                if (classifier != null && classifier.isInstance(value).not()) return@ActionHandler ActionResult.Ignored
                @Suppress("UNCHECKED_CAST")
                action(value as T)
                ActionResult.Consumed
            },
            BuiltinProjection.ComponentAction.properties(),
            source,
        ),
    )
}
