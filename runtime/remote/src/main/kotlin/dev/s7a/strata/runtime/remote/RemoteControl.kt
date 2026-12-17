package dev.s7a.strata.runtime.remote

import dev.s7a.strata.element.Element
import dev.s7a.strata.projection.ProjectionType
import dev.s7a.strata.projection.ProjectionValue
import kotlin.reflect.KClass

/**
 * Typed standard control adapter retaining one native editing state per server source identity.
 * The registry owns the type token; the screen store owns instances and their optimistic ordering metadata.
 */
internal class RemoteControl<S : Any, T : Any>(
    private val stateClass: KClass<S>,
    private val type: ProjectionType,
    private val decode: (ProjectionValue) -> T,
    private val encode: (T) -> ProjectionValue,
    private val read: (S) -> T,
    private val write: (S, T) -> Unit,
) {
    private val key = RemoteStateKey(Editing::class)

    /**
     * Validates a binding value and prepares its native owner before any declaration factory runs.
     */
    fun prepare(
        snapshot: RemoteBindingSnapshot,
        create: (T) -> S,
        context: RemotePreparationContext,
        enabled: Boolean = true,
    ): S {
        val initial = decode(snapshot.value)
        // Read-only mirrors need the same native state, but cannot take over the endpoint used by deferred edits.
        val reconcile = (enabled && context.inOverlay.not()) || context.states.prepared(snapshot.identity, key).not()
        var prepared: S? = null
        context.states.prepare(snapshot.identity, key, {
            val state = create(initial)
            val editor = RemoteEditingState(state, type, snapshot, decode, encode, read, write)
            Editing(state, editor, editor::reconcile)
        }, {
            if (reconcile) it.reconcile(snapshot)
            prepared = stateClass.javaObjectType.cast(it.state)
        })
        return checkNotNull(prepared)
    }

    /**
     * Reads the native state prepared for this source identity without allocating during evaluation.
     */
    fun get(
        snapshot: RemoteBindingSnapshot,
        states: RemoteClientStates,
    ): S = stateClass.javaObjectType.cast(states.get(snapshot.identity, key).state)

    /**
     * Sends a shared value through the activated view's endpoint while retaining the source's single edit sequence.
     */
    fun onChange(
        snapshot: RemoteBindingSnapshot,
        context: RemoteElementContext,
    ): () -> Unit {
        val editing = context.states.get(snapshot.identity, key)
        val actions = RemoteClientActions { _, schema, value -> context.actions.send(snapshot.endpoint, schema, value) }
        return { editing.flushEdits(actions) }
    }

    /**
     * Returns decoded properties with separate preparation and declaration callbacks.
     * Creating a native state is deferred until the complete incoming tree has passed decoding.
     */
    fun specification(
        snapshot: RemoteBindingSnapshot,
        create: (T) -> S,
        render: (S, RemoteElementContext) -> Element,
        prepareState: (S, RemotePreparationContext) -> Unit = { _, _ -> },
        enabled: Boolean = true,
    ): Specification {
        val _ = decode(snapshot.value)
        return Specification(
            prepare = { context ->
                prepareState(prepare(snapshot, create, context, enabled), context)
            },
            render = { context -> render(get(snapshot, context.states), context) },
        )
    }

    /**
     * Prepared control properties containing trusted local callbacks only.
     */
    class Specification(
        val prepare: (RemotePreparationContext) -> Unit,
        val render: (RemoteElementContext) -> Element,
    )

    /**
     * Erasure is checked through the control's native state class before the renderer receives a value.
     */
    private class Editing(
        val state: Any,
        private val editable: RemoteEditableValue,
        val reconcile: (RemoteBindingSnapshot) -> Unit,
    ) : RemoteEditableValue {
        override fun flushEdits(actions: RemoteClientActions) = editable.flushEdits(actions)
    }
}
