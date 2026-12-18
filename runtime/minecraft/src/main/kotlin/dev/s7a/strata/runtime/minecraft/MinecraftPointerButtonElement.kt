package dev.s7a.strata.runtime.minecraft

import dev.s7a.strata.element.Element
import dev.s7a.strata.element.ElementIdentity
import dev.s7a.strata.element.ElementKey
import dev.s7a.strata.element.ElementType
import dev.s7a.strata.geometry.Constraints
import dev.s7a.strata.geometry.IntSize
import dev.s7a.strata.layout.MeasureScope
import dev.s7a.strata.modifier.Modifier
import dev.s7a.strata.node.DirtyMask
import dev.s7a.strata.node.DirtyPhase
import dev.s7a.strata.node.LifecycleNode
import dev.s7a.strata.node.MeasureNode
import dev.s7a.strata.node.PointerHoverNode
import dev.s7a.strata.node.SemanticsNode
import dev.s7a.strata.render.PaintScope
import dev.s7a.strata.runtime.spi.RuntimeFocusPaintNode
import dev.s7a.strata.semantics.Semantics
import dev.s7a.strata.semantics.SemanticsRole
import dev.s7a.strata.semantics.SemanticsScope
import dev.s7a.strata.spi.InternalStrataRuntimeApi
import dev.s7a.strata.text.UiText
import dev.s7a.strata.node.Node as RetainedNode

/**
 * Internal immutable description for one profile-backed pointer button.
 *
 * @param normalSprite normal unhovered sprite policy.
 * @param highlightedSprite enabled hover and focus sprite policy.
 * @param disabledSprite disabled sprite policy.
 * @param normalText normal glyph layers retained for enabled states.
 * @param inactiveText inactive glyph layers retained for disabled state.
 * @param label validated literal retained for semantics.
 * @param width preferred logical button width.
 * @param enabled whether the button uses enabled semantics and hover visuals.
 * @param modifier active behavior applied to the component.
 * @param key optional stable identity among direct siblings.
 */
private class MinecraftPointerButtonElement private constructor(
    @get:JvmSynthetic
    val normalSprite: MinecraftButtonSpriteSnapshot,
    @get:JvmSynthetic
    val highlightedSprite: MinecraftButtonSpriteSnapshot,
    @get:JvmSynthetic
    val disabledSprite: MinecraftButtonSpriteSnapshot,
    @get:JvmSynthetic
    val normalText: MinecraftTextRun,
    @get:JvmSynthetic
    val inactiveText: MinecraftTextRun,
    @get:JvmSynthetic
    val label: UiText,
    @get:JvmSynthetic
    val width: Int,
    @get:JvmSynthetic
    val enabled: Boolean,
    modifier: Modifier,
    key: ElementKey<*>?,
) : Element(
        identity = key?.let(ElementIdentity::Keyed) ?: ElementIdentity.Positional,
        type = TYPE,
        modifier = modifier,
    ) {
    /**
     * Retained node that paints the nine-slice button, observes hover, and emits semantics.
     */
    @OptIn(InternalStrataRuntimeApi::class)
    private class Node(
        initialNormalSprite: MinecraftButtonSpriteSnapshot,
        initialHighlightedSprite: MinecraftButtonSpriteSnapshot,
        initialDisabledSprite: MinecraftButtonSpriteSnapshot,
        initialNormalText: MinecraftTextRun,
        initialInactiveText: MinecraftTextRun,
        initialLabel: UiText,
        initialWidth: Int,
        initialEnabled: Boolean,
    ) : RetainedNode(),
        MeasureNode,
        RuntimeFocusPaintNode,
        PointerHoverNode,
        SemanticsNode,
        LifecycleNode {
        private var width = initialWidth
        private val textOriginY = 6
        private var normalSprite: MinecraftButtonSpriteSnapshot? = initialNormalSprite
        private var highlightedSprite: MinecraftButtonSpriteSnapshot? = initialHighlightedSprite
        private var disabledSprite: MinecraftButtonSpriteSnapshot? = initialDisabledSprite
        private var normalText: MinecraftTextRun? = initialNormalText
        private var inactiveText: MinecraftTextRun? = initialInactiveText
        private var label: UiText? = initialLabel
        private var enabled = initialEnabled
        private var hovered = false
        private var disposed = false

        override fun measure(
            scope: MeasureScope,
            constraints: Constraints,
        ): IntSize = constraints.constrain(IntSize(width, 20))

        override fun paint(
            scope: PaintScope,
            focused: Boolean,
        ) {
            scope.paintControl {
                val currentSprite =
                    if (enabled) {
                        if (hovered || focused) checkNotNull(highlightedSprite) else checkNotNull(normalSprite)
                    } else {
                        checkNotNull(disabledSprite)
                    }
                paintMinecraftButtonSprite(scope, currentSprite, scope.size.width)
                val currentText = if (enabled) checkNotNull(normalText) else checkNotNull(inactiveText)
                val textLeft = scope.size.width / 2 - currentText.size.width / 2
                currentText.paintControlLabel(scope, textLeft, textOriginY)
            }
        }

        override fun onPointerHover(hovered: Boolean) {
            val next = enabled && hovered
            if (this.hovered != next) {
                this.hovered = next
                invalidate(DirtyMask.of(DirtyPhase.Paint))
            }
        }

        override fun semantics(scope: SemanticsScope) {
            scope.emit(
                Semantics(
                    label = checkNotNull(label),
                    role = SemanticsRole.Button,
                    disabled = enabled.not(),
                ),
            )
        }

        override fun attach() = Unit

        override fun detach() {
            hovered = false
        }

        override fun dispose() {
            if (disposed) return
            disposed = true
            normalSprite = null
            highlightedSprite = null
            disabledSprite = null
            normalText = null
            inactiveText = null
            label = null
            hovered = false
        }

        /**
         * Updates retained visual and semantic values from one reconciled element.
         *
         * @param current next immutable button description.
         * @return dirty phases required for the retained update.
         */
        @JvmSynthetic
        fun updateFrom(current: MinecraftPointerButtonElement): DirtyMask {
            val spriteChanged =
                normalSprite !== current.normalSprite ||
                    highlightedSprite !== current.highlightedSprite ||
                    disabledSprite !== current.disabledSprite
            val normalTextChanged = checkNotNull(normalText).equivalentTo(current.normalText).not()
            val inactiveTextChanged = checkNotNull(inactiveText).equivalentTo(current.inactiveText).not()
            val labelChanged = label != current.label
            val widthChanged = width != current.width
            val enabledChanged = enabled != current.enabled
            val wasHovered = hovered
            if (enabledChanged) {
                hovered = false
            }
            normalSprite = current.normalSprite
            highlightedSprite = current.highlightedSprite
            disabledSprite = current.disabledSprite
            normalText = current.normalText
            inactiveText = current.inactiveText
            label = current.label
            width = current.width
            enabled = current.enabled
            var dirty = DirtyMask.None
            val paintChanged = spriteChanged || normalTextChanged || inactiveTextChanged
            if (paintChanged || (enabledChanged && wasHovered)) {
                dirty += DirtyMask.of(DirtyPhase.Paint)
            }
            if (widthChanged) {
                dirty += DirtyMask.of(DirtyPhase.Measure)
            }
            if (labelChanged || enabledChanged) {
                dirty += DirtyMask.of(DirtyPhase.Semantics)
                dirty += DirtyMask.of(DirtyPhase.Paint)
            }
            return dirty
        }
    }

    /**
     * Owns the private element type token and construction entry point.
     */
    companion object {
        private val TYPE: ElementType<MinecraftPointerButtonElement, Node> =
            ElementType(
                elementClass = MinecraftPointerButtonElement::class,
                nodeClass = Node::class,
                validateLocal = { element ->
                    require(element.inactiveText.size == element.normalText.size) {
                        "Minecraft pointer button label layers must have equal natural sizes."
                    }
                },
                createNode = { element ->
                    Node(
                        element.normalSprite,
                        element.highlightedSprite,
                        element.disabledSprite,
                        element.normalText,
                        element.inactiveText,
                        element.label,
                        element.width,
                        element.enabled,
                    )
                },
                updateNode = { _, current, node -> node.updateFrom(current) },
            )

        /**
         * Creates one private pointer-button element without exposing a constructor to Java callers.
         *
         * @param normalSprite normal unhovered sprite policy.
         * @param highlightedSprite enabled hovered sprite policy.
         * @param disabledSprite disabled sprite policy.
         * @param normalText enabled label layers.
         * @param inactiveText disabled label layers.
         * @param label validated literal retained for semantics.
         * @param width preferred logical width.
         * @param enabled whether the button uses enabled semantics and hover visuals.
         * @param modifier active behavior.
         * @param key optional stable sibling identity.
         * @return a private fixed-height button element.
         */
        @JvmSynthetic
        fun create(
            normalSprite: MinecraftButtonSpriteSnapshot,
            highlightedSprite: MinecraftButtonSpriteSnapshot,
            disabledSprite: MinecraftButtonSpriteSnapshot,
            normalText: MinecraftTextRun,
            inactiveText: MinecraftTextRun,
            label: UiText,
            width: Int,
            enabled: Boolean,
            modifier: Modifier,
            key: ElementKey<*>?,
        ): Element =
            MinecraftPointerButtonElement(
                normalSprite,
                highlightedSprite,
                disabledSprite,
                normalText,
                inactiveText,
                label,
                width,
                enabled,
                modifier,
                key,
            )
    }
}

/**
 * Creates one internal pointer-button description through the private retained implementation.
 *
 * @param normalSprite normal unhovered sprite policy.
 * @param highlightedSprite enabled hovered sprite policy.
 * @param disabledSprite disabled sprite policy.
 * @param normalText enabled label layers.
 * @param inactiveText disabled label layers.
 * @param label validated literal retained for semantics.
 * @param width preferred logical width.
 * @param enabled whether the button uses enabled semantics and hover visuals.
 * @param modifier active behavior.
 * @param key optional stable sibling identity.
 * @return a private fixed-height button element.
 */
@JvmSynthetic
internal fun createMinecraftPointerButtonElement(
    normalSprite: MinecraftButtonSpriteSnapshot,
    highlightedSprite: MinecraftButtonSpriteSnapshot,
    disabledSprite: MinecraftButtonSpriteSnapshot,
    normalText: MinecraftTextRun,
    inactiveText: MinecraftTextRun,
    label: UiText,
    width: Int,
    enabled: Boolean,
    modifier: Modifier,
    key: ElementKey<*>?,
): Element =
    MinecraftPointerButtonElement.create(
        normalSprite,
        highlightedSprite,
        disabledSprite,
        normalText,
        inactiveText,
        label,
        width,
        enabled,
        modifier,
        key,
    )
