package dev.s7a.strata.runtime.minecraft

import dev.s7a.strata.component.SlotBinding
import dev.s7a.strata.element.Element
import dev.s7a.strata.element.ElementIdentity
import dev.s7a.strata.element.ElementKey
import dev.s7a.strata.element.ElementType
import dev.s7a.strata.geometry.Constraints
import dev.s7a.strata.geometry.IntOffset
import dev.s7a.strata.geometry.IntRect
import dev.s7a.strata.geometry.IntSize
import dev.s7a.strata.input.InputResult
import dev.s7a.strata.input.PointerEvent
import dev.s7a.strata.layout.LayoutScope
import dev.s7a.strata.layout.MeasureScope
import dev.s7a.strata.modifier.Modifier
import dev.s7a.strata.node.DirtyMask
import dev.s7a.strata.node.DirtyPhase
import dev.s7a.strata.node.LayoutNode
import dev.s7a.strata.node.LifecycleNode
import dev.s7a.strata.node.MeasureNode
import dev.s7a.strata.node.OverlayPaintNode
import dev.s7a.strata.node.PaintNode
import dev.s7a.strata.node.PointerHitTestNode
import dev.s7a.strata.node.PointerHoverNode
import dev.s7a.strata.node.PointerInputNode
import dev.s7a.strata.render.DrawImage
import dev.s7a.strata.render.PaintScope
import dev.s7a.strata.spi.InternalStrataRuntimeApi
import dev.s7a.strata.node.Node as RetainedNode

/**
 * Internal immutable description for one profile-backed Minecraft container Slot visual and hit region.
 *
 * The 18 by 18 component corresponds to Minecraft's one-pixel-expanded hit region around the 16 by 16 item anchor.
 * Its optional child occupies the 16 by 16 inner item region, while the two 24 by 24 highlight assets overflow by three pixels and preserve native back-child-front paint order.
 *
 * @param backHighlight immutable highlight painted behind the optional item child.
 * @param frontHighlight immutable highlight painted over the optional item child.
 * @param highlightable whether pointer hover selects the two highlight layers.
 * @param child optional sole item description.
 * @param platform optional host platform borrowed only while the retained node is attached.
 * @param locator optional synchronized inventory locator, mutually exclusive with [child].
 * @param modifier active behavior applied to the component.
 * @param key optional stable identity among direct siblings.
 */
@OptIn(InternalStrataRuntimeApi::class)
private class MinecraftSlotElement private constructor(
    @get:JvmSynthetic
    val backHighlight: DrawImage,
    @get:JvmSynthetic
    val frontHighlight: DrawImage,
    @get:JvmSynthetic
    val highlightable: Boolean,
    child: Element?,
    @get:JvmSynthetic
    val platform: MinecraftUiPlatform?,
    @get:JvmSynthetic
    val locator: SlotBinding?,
    modifier: Modifier,
    key: ElementKey<*>?,
) : Element(
        identity = key?.let(ElementIdentity::Keyed) ?: ElementIdentity.Positional,
        type = TYPE,
        children = child?.let(::listOf).orEmpty(),
        modifier = modifier,
    ) {
    /**
     * Retained slot node implementing constrained measure, optional item placement, hover invalidation, and split highlight paint.
     */
    @Suppress("TooManyFunctions")
    private class Node(
        var backHighlight: DrawImage,
        var frontHighlight: DrawImage,
        var highlightable: Boolean,
        initialPlatform: MinecraftUiPlatform?,
        initialLocator: SlotBinding?,
    ) : RetainedNode(),
        MeasureNode,
        LayoutNode,
        PaintNode,
        OverlayPaintNode,
        PointerHitTestNode,
        PointerHoverNode,
        PointerInputNode,
        LifecycleNode {
        private val slotSize = IntSize(18, 18)
        private val itemSize = IntSize(16, 16)
        private val highlightSource = IntRect(0, 0, 24, 24)
        private val highlightDestination = IntRect(-3, -3, 21, 21)
        private var nativeBounds: IntRect? = null
        private var hovered = false
        private var attached = false
        private var platform: MinecraftUiPlatform? = initialPlatform
        private var locator: SlotBinding? = initialLocator
        private var binding: MinecraftInventorySlotBinding? = null
        private var subscription: AutoCloseable? = null

        override fun acceptsPointer(
            localPosition: IntOffset,
            integerTranslation: Boolean,
        ): Boolean = (locator == null || integerTranslation) && nativeBounds?.contains(localPosition) == true

        override fun measure(
            scope: MeasureScope,
            constraints: Constraints,
        ): IntSize {
            check(scope.childCount <= 1) { "Minecraft Slot retains at most one item child." }
            val size = constraints.constrain(slotSize)
            nativeBounds =
                if (slotSize.width <= size.width && slotSize.height <= size.height) {
                    val left = (size.width - slotSize.width) / 2
                    val top = (size.height - slotSize.height) / 2
                    IntRect(left, top, left + slotSize.width, top + slotSize.height)
                } else {
                    null
                }
            if (scope.childCount == 1) {
                val width = (size.width - 2).coerceIn(0, itemSize.width)
                val height = (size.height - 2).coerceIn(0, itemSize.height)
                scope.measureChild(0, Constraints.fixed(width, height))
            }
            return size
        }

        override fun layout(scope: LayoutScope) {
            check(scope.childCount <= 1) { "Minecraft Slot lays out at most one item child." }
            if (scope.childCount == 1) {
                val child = scope.measuredChildSize(0)
                scope.placeChild(0, IntOffset((scope.size.width - child.width) / 2, (scope.size.height - child.height) / 2))
            }
        }

        override fun paint(scope: PaintScope) {
            val bounds = nativeBounds ?: return
            paintHighlight(scope, backHighlight)
            binding?.takeIf { it.available }?.drawCommand()?.let { command ->
                scope.drawPlatform(command, IntRect(bounds.left + 1, bounds.top + 1, bounds.right - 1, bounds.bottom - 1))
            }
        }

        override fun paintOverlay(scope: PaintScope) {
            paintHighlight(scope, frontHighlight)
        }

        private fun paintHighlight(
            scope: PaintScope,
            image: DrawImage,
        ) {
            val bounds = nativeBounds ?: return
            if (highlightable.not() || hovered.not()) return
            if (locator == null || binding?.available == true) {
                scope.blitImage(image, highlightSource, highlightDestination + IntOffset(bounds.left, bounds.top))
            }
        }

        override fun onPointerHover(hovered: Boolean) {
            if (this.hovered == hovered) return
            this.hovered = hovered
            if (highlightable) invalidate(DirtyMask.of(DirtyPhase.Paint))
        }

        override fun onPointerEvent(
            event: PointerEvent,
            localPosition: IntOffset,
        ): InputResult {
            val bounds = nativeBounds ?: return InputResult.Ignored
            if ((localPosition in bounds).not()) return InputResult.Ignored
            return binding?.takeIf { it.available }?.dispatchPointer(event) ?: InputResult.Ignored
        }

        override fun attach() {
            check(attached.not()) { "Minecraft Slot binding is already attached." }
            attached = true
            acquireBinding()
        }

        override fun detach() {
            attached = false
            releaseBinding()
        }

        override fun dispose() {
            platform = null
            locator = null
            detach()
        }

        /**
         * Updates retained profile images and highlightability from one reconciled description.
         *
         * @param current next immutable Slot description.
         * @return Paint when observable visual output changes, otherwise no dirty phase.
         */
        @JvmSynthetic
        fun updateFrom(current: MinecraftSlotElement): DirtyMask {
            val imagesChanged = backHighlight != current.backHighlight || frontHighlight != current.frontHighlight
            val highlightabilityChanged = highlightable != current.highlightable
            val bindingChanged = platform !== current.platform || locator != current.locator || (platform != null && binding == null && attached)
            if (bindingChanged) {
                releaseBinding()
                platform = current.platform
                locator = current.locator
                if (attached) {
                    acquireBinding()
                }
            }
            backHighlight = current.backHighlight
            frontHighlight = current.frontHighlight
            highlightable = current.highlightable
            val hoverVisualChanged = highlightabilityChanged && hovered
            return if (imagesChanged || bindingChanged || hoverVisualChanged) {
                DirtyMask.of(DirtyPhase.Paint)
            } else {
                DirtyMask.None
            }
        }

        private fun acquireBinding() {
            check(binding == null) { "Minecraft Slot binding is already acquired." }
            val currentPlatform = platform ?: return
            val acquired =
                try {
                    currentPlatform.inventorySlot(checkNotNull(locator))
                } catch (_: IllegalArgumentException) {
                    // An older adapter can reject an unresolvable locator. Retry when this declaration is evaluated again.
                    return
                }
            binding = acquired
            runCatching {
                subscription = acquired.observe { if (acceptsObservedChanges) invalidate(DirtyMask.of(DirtyPhase.Paint)) }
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
    }

    /**
     * Owns the private element type token and constructor-only factory.
     */
    companion object {
        private val highlightSize = IntSize(24, 24)
        private val TYPE: ElementType<MinecraftSlotElement, Node> =
            ElementType(
                elementClass = MinecraftSlotElement::class,
                nodeClass = Node::class,
                validateLocal = { element ->
                    require(element.backHighlight.size == highlightSize) {
                        "Minecraft Slot back highlight must be 24 by 24 pixels."
                    }
                    require(element.frontHighlight.size == highlightSize) {
                        "Minecraft Slot front highlight must be 24 by 24 pixels."
                    }
                    require(element.children.size <= 1) { "Minecraft Slot accepts at most one item child." }
                    require(element.platform == null || element.locator != null) {
                        "A synchronized Minecraft Slot needs a locator."
                    }
                    require(element.locator == null || element.children.isEmpty()) {
                        "Minecraft Slot cannot combine a synchronized binding with a custom item child."
                    }
                },
                createNode = { element ->
                    Node(
                        element.backHighlight,
                        element.frontHighlight,
                        element.highlightable,
                        element.platform,
                        element.locator,
                    )
                },
                updateNode = { _, current, node -> node.updateFrom(current) },
            )

        /**
         * Creates one private Slot description.
         *
         * @param backHighlight immutable back-highlight image.
         * @param frontHighlight immutable front-highlight image.
         * @param highlightable whether hover paints the highlight layers.
         * @param child optional sole 16 by 16 item child.
         * @param platform optional host platform borrowed only while the retained node is attached.
         * @param locator optional synchronized inventory locator, mutually exclusive with [child].
         * @param modifier active component behavior.
         * @param key optional stable sibling identity.
         * @return one fixed-size Slot element.
         */
        @JvmSynthetic
        fun create(
            backHighlight: DrawImage,
            frontHighlight: DrawImage,
            highlightable: Boolean,
            child: Element?,
            platform: MinecraftUiPlatform?,
            locator: SlotBinding?,
            modifier: Modifier,
            key: ElementKey<*>?,
        ): Element = MinecraftSlotElement(backHighlight, frontHighlight, highlightable, child, platform, locator, modifier, key)
    }
}

/**
 * Creates one internal Slot description through the private retained implementation.
 *
 * @param backHighlight immutable back-highlight image.
 * @param frontHighlight immutable front-highlight image.
 * @param highlightable whether hover paints the highlight layers.
 * @param child optional sole 16 by 16 item child.
 * @param platform optional host platform borrowed only while the retained node is attached.
 * @param locator optional synchronized inventory locator, mutually exclusive with [child].
 * @param modifier active component behavior.
 * @param key optional stable sibling identity.
 * @return one fixed-size Slot element.
 */
@JvmSynthetic
@InternalStrataRuntimeApi
internal fun createMinecraftSlotElement(
    backHighlight: DrawImage,
    frontHighlight: DrawImage,
    highlightable: Boolean,
    child: Element?,
    platform: MinecraftUiPlatform?,
    locator: SlotBinding?,
    modifier: Modifier,
    key: ElementKey<*>?,
): Element = MinecraftSlotElement.create(backHighlight, frontHighlight, highlightable, child, platform, locator, modifier, key)
