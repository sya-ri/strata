package dev.s7a.strata.runtime.minecraft

import dev.s7a.strata.component.PlayerSkinSource
import dev.s7a.strata.element.Element
import dev.s7a.strata.element.ElementIdentity
import dev.s7a.strata.element.ElementKey
import dev.s7a.strata.element.ElementType
import dev.s7a.strata.geometry.Constraints
import dev.s7a.strata.geometry.IntOffset
import dev.s7a.strata.geometry.IntSize
import dev.s7a.strata.layout.LayoutScope
import dev.s7a.strata.layout.MeasureScope
import dev.s7a.strata.modifier.Modifier
import dev.s7a.strata.node.DirtyMask
import dev.s7a.strata.node.DirtyPhase
import dev.s7a.strata.node.LayoutNode
import dev.s7a.strata.node.LifecycleNode
import dev.s7a.strata.node.MeasureNode
import dev.s7a.strata.node.PaintNode
import dev.s7a.strata.render.PaintScope
import dev.s7a.strata.spi.InternalStrataRuntimeApi
import dev.s7a.strata.node.Node as RetainedNode

/**
 * Private retained implementation of one asynchronously resolved layered player head.
 *
 * Only the child matching the committed pending or failure state is measured and placed.
 * Ready state paints the resolved face and optional hat directly in the allocated square.
 */
@OptIn(InternalStrataRuntimeApi::class)
private class MinecraftAsyncPlayerHeadElement private constructor(
    val platform: MinecraftUiPlatform?,
    val source: PlayerSkinSource,
    val size: Int,
    val showHat: Boolean,
    loading: Element?,
    failure: Element?,
    modifier: Modifier,
    key: ElementKey<*>?,
) : Element(
        identity = key?.let(ElementIdentity::Keyed) ?: ElementIdentity.Positional,
        type = TYPE,
        children = listOfNotNull(loading, failure),
        modifier = modifier,
    ) {
    val loadingIndex: Int? = if (loading == null) null else 0
    val failureIndex: Int? =
        if (failure == null) {
            null
        } else if (loading == null) {
            0
        } else {
            1
        }

    /**
     * Retained lookup observer, centered layout, and layered painter.
     */
    private class Node(
        initialPlatform: MinecraftUiPlatform?,
        initialSource: PlayerSkinSource,
        initialSize: Int,
        initialShowHat: Boolean,
        initialLoadingIndex: Int?,
        initialFailureIndex: Int?,
    ) : RetainedNode(),
        MeasureNode,
        LayoutNode,
        PaintNode,
        LifecycleNode {
        private var platform: MinecraftUiPlatform? = initialPlatform
        private var source: PlayerSkinSource? = initialSource
        private var binding: MinecraftPlayerSkinBinding? = null
        private var snapshot: MinecraftPlayerSkinBinding.Snapshot = MinecraftPlayerSkinBinding.Snapshot.Pending
        private var size: Int = initialSize
        private var showHat: Boolean = initialShowHat
        private var loadingIndex: Int? = initialLoadingIndex
        private var failureIndex: Int? = initialFailureIndex
        private var subscription: AutoCloseable? = null
        private var attached: Boolean = false
        private val painter = MinecraftPlayerHeadPainter()

        override fun measure(
            scope: MeasureScope,
            constraints: Constraints,
        ): IntSize {
            val measured = constraints.constrain(IntSize(size, size))
            activeChildIndex()?.let { index ->
                scope.measureChild(
                    index,
                    Constraints(
                        minWidth = 0,
                        maxWidth = measured.width,
                        minHeight = 0,
                        maxHeight = measured.height,
                    ),
                )
            }
            return measured
        }

        override fun layout(scope: LayoutScope) {
            activeChildIndex()?.let { index ->
                val childSize = scope.measuredChildSize(index)
                scope.placeChild(
                    index,
                    IntOffset(
                        (scope.size.width - childSize.width) / 2,
                        (scope.size.height - childSize.height) / 2,
                    ),
                )
            }
        }

        override fun paint(scope: PaintScope) {
            val ready = snapshot as? MinecraftPlayerSkinBinding.Snapshot.Ready ?: return
            painter.paint(scope, ready.skin, minOf(scope.size.width, scope.size.height), showHat)
        }

        override fun attach() {
            attached = true
            acquireBinding()
        }

        override fun detach() {
            attached = false
            snapshot = MinecraftPlayerSkinBinding.Snapshot.Pending
            painter.clear()
            releaseBinding()
        }

        override fun dispose() {
            platform = null
            source = null
            detach()
        }

        /**
         * Reconciles lookup ownership and visual configuration.
         *
         * @param current incoming immutable description.
         * @return invalidation required by changed state, size, layers, or fallback mapping.
         */
        @JvmSynthetic
        fun updateFrom(current: MinecraftAsyncPlayerHeadElement): DirtyMask {
            val sourceChanged = platform !== current.platform || source != current.source
            val sizeChanged = size != current.size
            val fallbackChanged = loadingIndex != current.loadingIndex || failureIndex != current.failureIndex
            val hatChanged = showHat != current.showHat
            if (sourceChanged) {
                releaseBinding()
                platform = current.platform
                source = current.source
                snapshot = MinecraftPlayerSkinBinding.Snapshot.Pending
                if (attached) {
                    acquireBinding()
                }
            }
            if (sourceChanged || sizeChanged) {
                painter.clear()
            }
            size = current.size
            showHat = current.showHat
            loadingIndex = current.loadingIndex
            failureIndex = current.failureIndex
            return when {
                sourceChanged || sizeChanged || fallbackChanged -> DirtyMask.of(DirtyPhase.Measure)
                hatChanged -> DirtyMask.of(DirtyPhase.Paint)
                else -> DirtyMask.None
            }
        }

        private fun acquireBinding() {
            check(binding == null) { "PlayerHead lookup binding is already acquired." }
            val provider = platform
            if (provider == null) {
                snapshot = MinecraftPlayerSkinBinding.Snapshot.Failed
                return
            }
            val acquired = provider.playerSkin(checkNotNull(source))
            binding = acquired
            runCatching {
                snapshot = acquired.normalizedSnapshot()
                subscription =
                    acquired.observe {
                        if (acceptsObservedChanges.not()) return@observe
                        if (binding !== acquired) return@observe
                        val next = acquired.normalizedSnapshot()
                        if (snapshot != next) {
                            snapshot = next
                            painter.clear()
                            invalidate(DirtyMask.of(DirtyPhase.Measure))
                        }
                    }
            }.getOrElse { failure ->
                runCatching(::releaseBinding).exceptionOrNull()?.let { cleanup ->
                    if (cleanup !== failure) failure.addSuppressed(cleanup)
                }
                throw failure
            }
        }

        private fun releaseBinding() {
            val currentSubscription = subscription
            val currentBinding = binding
            subscription = null
            binding = null
            currentBinding.use { currentSubscription?.close() }
        }

        private fun MinecraftPlayerSkinBinding.normalizedSnapshot(): MinecraftPlayerSkinBinding.Snapshot {
            val current = snapshot()
            if (current is MinecraftPlayerSkinBinding.Snapshot.Ready && current.skin.size != skinSize) {
                return MinecraftPlayerSkinBinding.Snapshot.Failed
            }
            return current
        }

        private fun activeChildIndex(): Int? =
            when (snapshot) {
                MinecraftPlayerSkinBinding.Snapshot.Pending -> loadingIndex
                is MinecraftPlayerSkinBinding.Snapshot.Ready -> null
                MinecraftPlayerSkinBinding.Snapshot.Failed -> failureIndex
            }
    }

    companion object {
        private val skinSize = IntSize(64, 64)
        private val TYPE: ElementType<MinecraftAsyncPlayerHeadElement, Node> =
            ElementType(
                elementClass = MinecraftAsyncPlayerHeadElement::class,
                nodeClass = Node::class,
                validateLocal = { element ->
                    MinecraftPlayerHeadPainter.validateSize(element.size)
                },
                createNode = { element ->
                    Node(
                        element.platform,
                        element.source,
                        element.size,
                        element.showHat,
                        element.loadingIndex,
                        element.failureIndex,
                    )
                },
                updateNode = { _, current, node -> node.updateFrom(current) },
            )

        @JvmSynthetic
        fun create(
            platform: MinecraftUiPlatform?,
            source: PlayerSkinSource,
            size: Int,
            showHat: Boolean,
            loading: Element?,
            failure: Element?,
            modifier: Modifier,
            key: ElementKey<*>?,
        ): Element = MinecraftAsyncPlayerHeadElement(platform, source, size, showHat, loading, failure, modifier, key)
    }
}

/**
 * Creates one private asynchronous player-head description.
 *
 * @param platform borrowed lookup platform or null to present the failure slot without a lookup.
 * @param source immutable profile locator resolved only after lifecycle attachment.
 * @param size positive logical square extent.
 * @param showHat whether the outer layer is painted after the face.
 * @param loading optional pending-state root.
 * @param failure optional failure-state root.
 * @param modifier active component behavior.
 * @param key optional stable sibling identity.
 * @return retained asynchronous head element.
 */
@JvmSynthetic
@OptIn(InternalStrataRuntimeApi::class)
internal fun createMinecraftAsyncPlayerHeadElement(
    platform: MinecraftUiPlatform?,
    source: PlayerSkinSource,
    size: Int,
    showHat: Boolean,
    loading: Element?,
    failure: Element?,
    modifier: Modifier,
    key: ElementKey<*>?,
): Element = MinecraftAsyncPlayerHeadElement.create(platform, source, size, showHat, loading, failure, modifier, key)
