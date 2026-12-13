package dev.s7a.strata.modifier

import dev.s7a.strata.action.ActionHandler
import dev.s7a.strata.action.ActionKey
import dev.s7a.strata.action.ActionResult
import dev.s7a.strata.projection.BuiltinProjection
import dev.s7a.strata.ui.UiSession
import kotlin.jvm.JvmSynthetic

/**
 * Marks ordinary consuming component notifications for delivery by the authoritative server primitive.
 * Type-only handlers provide the Kotlin type test at the call site, including mutable collection markers.
 * The handler remains in the original active chain; only its empty client-side marker is transferable.
 */
@PublishedApi
@JvmSynthetic
internal fun <T : Any> Modifier.onRemoteComponentAction(
    key: ActionKey<in T>,
    source: Any? = null,
    accepts: ((Any) -> Boolean)? = null,
    action: UiSession.(T) -> Unit,
): Modifier {
    return then(
        ActionModifier.Element(
            ActionHandler(key) { value ->
                if (accepts?.invoke(value) == false) return@ActionHandler ActionResult.Ignored
                @Suppress("UNCHECKED_CAST")
                action(value as T)
                ActionResult.Consumed
            },
            BuiltinProjection.ComponentAction.properties(),
            source,
        ),
    )
}
