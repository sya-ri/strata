package dev.s7a.strata.runtime.remote

import dev.s7a.strata.element.Element
import dev.s7a.strata.modifier.Modifier
import dev.s7a.strata.projection.ProjectionType
import dev.s7a.strata.projection.ProjectionValue
import dev.s7a.strata.semantics.SemanticsRole

/**
 * Explicit trusted client factories for negotiated component and modifier schemas.
 * Registration is complete before a connection captures [types]; peers can never supply factories or class names.
 * Property decoders validate untrusted values before invoking a typed factory.
 */
public class RemoteRegistry {
    private val elements = mutableMapOf<ProjectionType, (ProjectionValue) -> RemotePreparedTree.Component>()
    private val modifiers = mutableMapOf<ProjectionType, (ProjectionValue) -> RemotePreparedTree.ActiveModifier>()
    private var frozen: Boolean = false
    private val roles = mutableMapOf<ProjectionType, SemanticsRole>()

    /**
     * Freezes registration and returns a detached immutable capability snapshot.
     */
    public val types: Set<ProjectionType>
        get() {
            frozen = true
            return buildSet {
                addAll(elements.keys)
                addAll(modifiers.keys)
                addAll(roles.keys)
            }
        }

    /**
     * Checks whether one exact schema is still available without freezing this owner-confined registry.
     * Register it immediately on the same owner if the result is true.
     */
    public fun canRegister(type: ProjectionType): Boolean = frozen.not() && (type in elements).not() && (type in modifiers).not() && (type in roles).not()

    /**
     * Registers one typed component decoder and factory before capability negotiation.
     */
    public fun <P : Any> element(
        type: ProjectionType,
        decode: (ProjectionValue) -> P,
        prepare: (P, RemotePreparationContext) -> Unit = { _, _ -> },
        phase: RemotePreparationPhase = RemotePreparationPhase.Owners,
        create: (P, RemoteElementContext) -> Element,
    ) {
        requireRegistration(type)
        elements[type] = { value ->
            val properties = decode(value)
            RemotePreparedTree.Component(phase, { context -> prepare(properties, context) }, { context -> create(properties, context) })
        }
    }

    /**
     * Registers one typed active modifier decoder and factory before capability negotiation.
     */
    public fun <P : Any> modifier(
        type: ProjectionType,
        decode: (ProjectionValue) -> P,
        create: (P, RemoteClientActions) -> Modifier,
    ) {
        statefulModifier(type, decode) { properties, context -> create(properties, context.actions) }
    }

    /**
     * Registers a modifier that shares prepared client state with components or other modifiers.
     * Preparation runs only after the entire incoming tree has passed decoding and outside declaration evaluation.
     */
    public fun <P : Any> statefulModifier(
        type: ProjectionType,
        decode: (ProjectionValue) -> P,
        prepare: (P, RemotePreparationContext) -> Unit = { _, _ -> },
        phase: RemotePreparationPhase = RemotePreparationPhase.References,
        create: (P, RemoteModifierContext) -> Modifier,
    ) {
        requireRegistration(type)
        modifiers[type] = { value ->
            val properties = decode(value)
            RemotePreparedTree.ActiveModifier(phase, { context -> prepare(properties, context) }, { context -> create(properties, context) })
        }
    }

    /**
     * Registers one immutable standard or application-defined accessibility role before negotiation.
     */
    public fun role(role: SemanticsRole) {
        val type = requireNotNull(role.projectionType) { "Remote roles require a projection type." }
        requireRegistration(type)
        roles[type] = role
    }

    /**
     * Resolves a previously registered role without accepting a peer-selected implementation class.
     */
    internal fun resolveRole(type: ProjectionType): SemanticsRole = roles[type] ?: throw RemoteProtocolException(RemoteFailure.UnsupportedType, "Unknown remote semantics role.")

    /**
     * Checks every component and modifier schema before a received tree can replace the current tree.
     */
    public fun validateTypes(tree: RemoteTree) {
        frozen = true
        tree.nodes.values.forEach { node ->
            if ((node.declaration.type in elements).not()) throw RemoteProtocolException(RemoteFailure.UnsupportedType, "Unsupported remote component: ${node.declaration.type}.")
            node.modifiers.forEach {
                if ((it.type in modifiers).not()) throw RemoteProtocolException(RemoteFailure.UnsupportedType, "Unsupported remote modifier: ${it.type}.")
            }
        }
    }

    /**
     * Validates and decodes all properties before a tree can become the client's committed declaration source.
     * Factories remain deferred until the installed component runtime evaluates the screen.
     */
    internal fun prepare(
        tree: RemoteTree,
        limits: RemoteLimits = RemoteLimits(),
        previous: RemotePreparedTree? = null,
    ): RemotePreparedTree {
        val budget = RemoteWorkBudget(limits)
        tree.requireWithin(limits)
        requireRemoteCapacity(tree.declarationCount <= limits.valueEntries / RemotePreparationPhase.entries.size, "Remote tree exceeds its preparation budget.")
        validateTypes(tree)
        val decoded =
            tree.nodes.mapValues { (identity, node) ->
                budget.visit()
                val old = previous?.tree?.nodes?.get(identity)
                val cached = previous?.decoded?.get(identity)
                RemotePreparedTree.Node(
                    cached?.component?.takeIf { old?.declaration == node.declaration }
                        ?: elements.getValue(node.declaration.type)(node.declaration.value),
                    node.modifiers.map {
                        budget.visit()
                        val index = old?.modifiers?.indexOfFirst { modifier -> modifier.identity == it.identity } ?: -1
                        cached?.modifiers?.getOrNull(index)?.takeIf { _ -> old?.modifiers?.get(index) == it }
                            ?: modifiers.getValue(it.type)(it.value)
                    },
                )
            }
        budget.checkTime()
        return RemotePreparedTree(tree, decoded)
    }

    private fun requireRegistration(type: ProjectionType) {
        check(frozen.not()) { "Remote registrations are frozen after capability negotiation." }
        require(canRegister(type)) { "Duplicate remote schema registration." }
    }
}
