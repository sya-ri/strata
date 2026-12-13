package dev.s7a.strata.runtime

import dev.s7a.strata.element.Element
import dev.s7a.strata.element.ElementIdentity
import dev.s7a.strata.element.ElementKey
import dev.s7a.strata.modifier.RootOverlayModifierElement
import dev.s7a.strata.runtime.platform.identitySet
import dev.s7a.strata.spi.InternalStrataRuntimeApi

/**
 * Validates a complete element description before retained state is mutated.
 */
@OptIn(InternalStrataRuntimeApi::class)
internal class DescriptionValidator {
    /**
     * Validates local properties, direct-sibling keys, and cycles throughout [root].
     *
     * @param root the proposed root description.
     */
    fun validate(root: Element) {
        rejection(root)?.let { throw it }
    }

    /**
     * Returns only structural admission errors. Failures from extension hooks and key operations still propagate.
     */
    fun rejection(root: Element): IllegalArgumentException? = visit(root, identitySet(), 0)

    /**
     * Validates one dynamically produced sibling set before reconciliation.
     */
    fun validateChildren(children: List<Element>) {
        checkChildren(children, identitySet(), 0)?.let { throw it }
    }

    /**
     * Accounts for already installed ancestors, including virtual modifier ancestry and overlay owners.
     */
    fun acceptsChildren(
        children: List<Element>,
        parentDepth: Int,
    ): Boolean = checkChildren(children, identitySet(), parentDepth) == null

    private fun checkChildren(
        children: List<Element>,
        active: MutableSet<Element>,
        parentDepth: Int,
    ): IllegalArgumentException? {
        var keys: HashSet<ElementKey<*>>? = null
        for (child in children) {
            val identity = child.identity
            if (identity is ElementIdentity.Keyed) {
                val siblingKeys = keys ?: HashSet<ElementKey<*>>().also { keys = it }
                if (siblingKeys.add(identity.key).not()) return IllegalArgumentException("Duplicate direct-sibling key: ${identity.key}.")
            }
            visit(child, active, parentDepth)?.let { return it }
        }
        return null
    }

    private fun visit(
        element: Element,
        active: MutableSet<Element>,
        parentDepth: Int,
    ): IllegalArgumentException? {
        if (active.add(element).not()) return IllegalArgumentException("An element description contains a cycle.")
        element.type.validateErased(element)
        val modifiers = element.modifier.elements()
        if (MAX_DEPTH - parentDepth <= modifiers.size) return IllegalArgumentException("A UI path exceeds $MAX_DEPTH elements and modifiers.")
        modifiers.forEachIndexed { index, modifier ->
            modifier.type.validateErased(modifier)
            if (modifier is RootOverlayModifierElement) {
                visit(modifier.content, active, parentDepth + index + 1)?.let { return it }
            }
        }
        val rejection = checkChildren(element.children, active, parentDepth + modifiers.size + 1)
        active.remove(element)
        return rejection
    }

    private companion object {
        const val MAX_DEPTH = 256
    }
}
