package dev.s7a.strata.runtime.remote

/**
 * Validated immutable rooted declaration tree; each component and modifier has a unique identity.
 * Construction rejects cycles, shared children, unreachable records, and excess depth or node count.
 */
public class RemoteTree(
    public val root: Long,
    nodes: Collection<RemoteNode>,
    limits: RemoteLimits = RemoteLimits(),
) {
    public val nodes: Map<Long, RemoteNode>

    /**
     * Component identities inside input-transparent overlays, including their descendants.
     */
    internal val overlayNodes: Set<Long>

    /**
     * Total visits in each preparation phase, including active modifiers.
     */
    internal val declarationCount: Int
    private val depth: Int

    init {
        requireRemoteCapacity(nodes.size <= limits.treeNodes, "Remote tree exceeds its node limit.")
        val index = nodes.associateBy { it.declaration.identity }
        require(index.size == nodes.size) { "Duplicate remote component identity." }
        val identities = HashSet<Long>()
        val overlays = HashSet<Long>()
        depth = validateTopology(index, identities, overlays, limits)
        this.nodes = index
        overlayNodes = overlays
        declarationCount = identities.size
    }

    /**
     * Collects all declaration and overlay identities in one bounded traversal and returns the maximum depth.
     */
    private fun validateTopology(
        index: Map<Long, RemoteNode>,
        identities: MutableSet<Long>,
        overlays: MutableSet<Long>,
        limits: RemoteLimits,
    ): Int {
        var visited = 0
        var levels = 0
        val pendingIdentities = LongArray(maxOf(1, index.size))
        val pendingDepths = IntArray(pendingIdentities.size)
        var pending = 1
        pendingIdentities[0] = root
        while (0 < pending) {
            pending -= 1
            val identity = pendingIdentities[pending]
            val depth = pendingDepths[pending]
            requireRemoteCapacity(depth < limits.valueDepth, "Remote tree exceeds its depth limit.")
            levels = maxOf(levels, depth + 1)
            require(identities.add(identity)) { "Remote tree contains shared or cyclic identities." }
            visited += 1
            val node = requireNotNull(index[identity]) { "Remote tree references an absent child." }
            requireRemoteCapacity(node.modifiers.size <= limits.collectionEntries, "Remote modifier count exceeds its limit.")
            node.modifiers.forEach { require(identities.add(it.identity)) { "Duplicate remote modifier identity." } }
            requireRemoteCapacity(identities.size <= limits.collectionEntries, "Remote declaration count exceeds its limit.")
            require(node.overlays.keys.all { key -> node.modifiers.any { it.identity == key } }) { "Overlay owner is not a modifier of this node." }
            overlays.addAll(node.overlays.values)
            if (identity in overlays) overlays.addAll(node.children)
            val descendants = node.children + node.overlays.values
            requireRemoteCapacity(descendants.size <= limits.treeNodes, "Remote child count exceeds its limit.")
            require(descendants.size <= index.size - visited - pending) { "Remote tree has excess child references." }
            descendants.forEach { child ->
                pendingIdentities[pending] = child
                pendingDepths[pending] = depth + 1
                pending += 1
            }
        }
        require(visited == index.size) { "Remote tree contains unreachable records." }
        return levels
    }

    /**
     * Rechecks an immutable tree built before the peer negotiated tighter bounds.
     */
    internal fun requireWithin(limits: RemoteLimits) {
        requireRemoteCapacity(nodes.size <= limits.treeNodes, "Remote tree exceeds its node limit.")
        requireRemoteCapacity(depth <= limits.valueDepth, "Remote tree exceeds its depth limit.")
        requireRemoteCapacity(declarationCount <= limits.collectionEntries, "Remote declaration count exceeds its limit.")
    }

    override fun equals(other: Any?): Boolean = other is RemoteTree && root == other.root && nodes == other.nodes

    override fun hashCode(): Int = 31 * root.hashCode() + nodes.hashCode()
}
