@file:OptIn(InternalStrataRuntimeApi::class)

package dev.s7a.strata.runtime.minecraft.fabric

import dev.s7a.strata.geometry.FloatRect
import dev.s7a.strata.geometry.IntOffset
import dev.s7a.strata.geometry.IntRect
import dev.s7a.strata.geometry.IntSize
import dev.s7a.strata.render.ArgbColor
import dev.s7a.strata.runtime.render.DrawCommand
import dev.s7a.strata.spi.InternalStrataRuntimeApi
import kotlin.math.ceil
import kotlin.math.floor

/**
 * One ordered native presentation layer produced from a committed portable display list.
 *
 * Portable commands retain tight visible bounds and exact sampling coordinates, eligible sampled images retain their immutable source identity and floating destination, and platform payloads remain opaque.
 */
internal sealed interface FabricMinecraftFrameLayer {
    /**
     * A tight CPU-rasterized fallback run; sampled runs preserve absolute coordinates for exact Float arithmetic.
     * Disjoint tiles from one original run share an opaque ordering identity, owned only by the current frame descriptions.
     */
    class Portable(
        @get:JvmSynthetic
        internal val commands: List<DrawCommand>,
        @get:JvmSynthetic
        internal val bounds: IntRect,
        @get:JvmSynthetic
        internal val absoluteCoordinates: Boolean = false,
        @get:JvmSynthetic
        internal val orderingGroup: Any? = null,
    ) : FabricMinecraftFrameLayer

    /**
     * One direct immutable sampled image with the clip active at its exact display-list position.
     */
    class Sampled(
        @get:JvmSynthetic
        internal val command: DrawCommand.SampledImage,
        @get:JvmSynthetic
        internal val clip: IntRect?,
        @get:JvmSynthetic
        internal val visibleBounds: IntRect,
        @get:JvmSynthetic
        internal val sampling: FabricMinecraftSamplingMap? = null,
    ) : FabricMinecraftFrameLayer

    /**
     * One opaque native payload with the clip active at its exact display-list position.
     */
    class Platform(
        @get:JvmSynthetic
        internal val command: DrawCommand.Platform,
        @get:JvmSynthetic
        internal val clip: IntRect?,
    ) : FabricMinecraftFrameLayer
}

/**
 * Submits resolved frame layers in display-list order with native boundaries between original runs and image or platform barriers.
 * Adjacent disjoint tiles sharing one original portable run's identity need no additional ordering boundary.
 *
 * Empty and singleton lists create no boundary. The callbacks are borrowed synchronously, invoked on the caller's thread, and never retained.
 * An exception from either callback is propagated unchanged, and no later callback is invoked.
 *
 * @param layers resolved layers in exact display-list order.
 * @param advance advances the native renderer to the next ordering boundary.
 * @param submit submits one layer without advancing before the first or after the last layer.
 */
@JvmSynthetic
internal inline fun submitFabricMinecraftFrameLayers(
    layers: List<FabricMinecraftFrameLayer>,
    advance: () -> Unit,
    submit: (FabricMinecraftFrameLayer) -> Unit,
) {
    var previousGroup: Any? = null
    layers.forEachIndexed { index, layer ->
        val group = (layer as? FabricMinecraftFrameLayer.Portable)?.orderingGroup
        if (0 < index && (group == null || group !== previousGroup)) advance()
        submit(layer)
        previousGroup = group
    }
}

// Keep clip-stack changes and layer flushes in one ordered traversal of the exhaustive command variants.

/**
 * Partitions one committed frame into tight portable runs, independently cacheable sampled images, and platform barriers.
 *
 * Ordinary direct eligibility requires opaque-white tint and zero alpha cutoff.
 * Exact lookup adapters also preserve mirrored orientations and independent opaque-texel channel masks.
 * Adapters with floating UV submission may admit fractional source edges; other adapters require integer texel edges.
 * Unsupported sampled commands remain inside the existing portable path without changing their pixels or ordering.
 * Invisible portable primitives are omitted from pixel inputs; direct-image barriers retain their exact display-list positions.
 *
 * @param commands complete balanced display list.
 * @param viewport positive or empty logical viewport used only for visibility and bounded fallback allocation.
 * @param scale positive final physical pixel density used to resolve fractional clip coverage without changing source sampling.
 * @return immutable layers in exact display-list order.
 */
@JvmSynthetic
@Suppress("CyclomaticComplexMethod", "LongMethod")
internal fun partitionFabricMinecraftFrame(
    commands: List<DrawCommand>,
    viewport: IntSize,
    scale: Int = 1,
    fractionalSource: Boolean = false,
    exactSampling: Boolean = false,
): List<FabricMinecraftFrameLayer> {
    require(0 < scale) { "Minecraft GUI scale must be positive." }
    val layers = ArrayList<FabricMinecraftFrameLayer>()
    // Only integer visibility composes at push time. Keep the original commands for precise fractional coverage and replay.
    val clipBounds = ArrayList<IntRect>()
    val activeClipCommands = ArrayList<DrawCommand>()
    val viewportBounds = IntRect(0, 0, viewport.width, viewport.height)
    var portable = ArrayList<DrawCommand>()
    var portableBounds: IntRect? = null
    val samplingBudget = FabricMinecraftSamplingBudget()
    val samplingComposition = FabricMinecraftSamplingComposition(commands)

    fun currentClip(): IntRect = clipBounds.lastOrNull() ?: viewportBounds

    fun pushClip(
        command: DrawCommand,
        bounds: IntRect,
    ) {
        clipBounds.add(intersectFabricBounds(bounds, currentClip()))
        activeClipCommands.add(command)
        portable.add(command)
    }

    fun flushPortable() {
        val bounds = portableBounds
        // Without a draw, each matched push/pop adds two extra commands. A bare active prefix already starts the next run.
        if (bounds == null && portable.size == activeClipCommands.size) return
        if (bounds != null) {
            repeat(activeClipCommands.size) { portable.add(DrawCommand.PopClip) }
            layers.addAll(tileFabricMinecraftPortable(portable, bounds, scale))
        }
        portable = ArrayList()
        portable.addAll(activeClipCommands)
        portableBounds = null
    }

    commands.forEachIndexed { occurrence, command ->
        when (command) {
            is DrawCommand.FillRectangle -> {
                val visible = visibleFabricBounds(command.bounds, currentClip()) ?: return@forEachIndexed
                portable.add(command)
                portableBounds = includeFabricVisibleBounds(portableBounds, visible)
            }

            is DrawCommand.BlitImage -> {
                val visible = visibleFabricBounds(command.destination, currentClip()) ?: return@forEachIndexed
                portable.add(command)
                portableBounds = includeFabricVisibleBounds(portableBounds, visible)
            }

            is DrawCommand.SampledImage -> {
                val visibleClip = currentClip()
                val ordinary = isDirectFabricSampledImage(command, scale, fractionalSource)
                val extendedEffects = command.tint != ArgbColor(-1) || command.alphaCutoff != 0f
                val supported = ordinary || (exactSampling && isDirectFabricSampledImage(command, scale, fractionalSource, exactSampling = true))
                val independent = supported && (extendedEffects.not() || samplingComposition.admits(occurrence, command))
                var directClip =
                    if (independent) {
                        if (fractionalClipsContain(activeClipCommands, command.destination, visibleClip)) {
                            visibleClip
                        } else {
                            resolveFabricClip(activeClipCommands, visibleClip, scale)
                        }
                    } else {
                        null
                    }
                val capacity = directClip != null && ordinary.not() && samplingBudget.admit(command.destination, directClip, scale).not()
                if (capacity) directClip = null
                if (directClip != null) {
                    flushPortable()
                    command.destination.enclosingFabricViewportBounds(directClip)?.let { visible ->
                        layers.add(sampledFabricLayer(command, directClip.takeIf { activeClipCommands.isNotEmpty() }, visible, scale, ordinary))
                    }
                } else {
                    val visible = command.destination.enclosingFabricViewportBounds(visibleClip) ?: return@forEachIndexed
                    portable.add(command)
                    portableBounds = includeFabricVisibleBounds(portableBounds, visible)
                }
            }

            is DrawCommand.BlitImagePixels -> {
                val visible = visibleFabricBounds(command.destination, currentClip()) ?: return@forEachIndexed
                portable.add(command)
                portableBounds = includeFabricVisibleBounds(portableBounds, visible)
            }

            is DrawCommand.PushClip -> {
                pushClip(command, command.bounds)
            }

            is DrawCommand.PushFractionalClip -> {
                val bounds = command.bounds
                pushClip(
                    command,
                    IntRect(
                        floor(bounds.left.coerceIn(0f, viewport.width.toFloat())).toInt(),
                        floor(bounds.top.coerceIn(0f, viewport.height.toFloat())).toInt(),
                        ceil(bounds.right.coerceIn(0f, viewport.width.toFloat())).toInt(),
                        ceil(bounds.bottom.coerceIn(0f, viewport.height.toFloat())).toInt(),
                    ),
                )
            }

            DrawCommand.PopClip -> {
                require(activeClipCommands.isNotEmpty()) { "Clip pop has no matching push." }
                clipBounds.removeAt(clipBounds.lastIndex)
                activeClipCommands.removeAt(activeClipCommands.lastIndex)
                portable.add(command)
            }

            is DrawCommand.Platform -> {
                val bounds = command.bounds
                val integerClip = currentClip()
                val destination = FloatRect(bounds.left.toFloat(), bounds.top.toFloat(), bounds.right.toFloat(), bounds.bottom.toFloat())
                val clip =
                    if (fractionalClipsContain(activeClipCommands, destination, integerClip)) {
                        integerClip
                    } else {
                        resolveFabricClip(activeClipCommands, integerClip, scale, allowInset = true) ?: return@forEachIndexed
                    }
                if (clip.width == 0 || clip.height == 0) return@forEachIndexed
                flushPortable()
                layers.add(FabricMinecraftFrameLayer.Platform(command, clip.takeIf { activeClipCommands.isNotEmpty() }))
            }
        }
    }
    require(activeClipCommands.isEmpty()) { "Clip push has no matching pop." }
    flushPortable()
    return layers
}

/**
 * Converts one capacity-starved direct layer into an equivalent tight portable fallback.
 *
 * @param layer sampled layer whose original destination and effective clip are retained.
 * @return original-coordinate portable layer bounded to visible output only.
 */
@JvmSynthetic
internal fun portableFabricSampledFallback(layer: FabricMinecraftFrameLayer.Sampled): FabricMinecraftFrameLayer.Portable {
    val bounds = layer.visibleBounds
    val commands = ArrayList<DrawCommand>(3)
    layer.clip?.let { clip -> commands.add(DrawCommand.PushClip(intersectFabricBounds(clip, bounds))) }
    commands.add(layer.command)
    if (layer.clip != null) commands.add(DrawCommand.PopClip)
    return FabricMinecraftFrameLayer.Portable(commands, bounds, absoluteCoordinates = true)
}

private fun sampledFabricLayer(
    command: DrawCommand.SampledImage,
    clip: IntRect?,
    visible: IntRect,
    scale: Int,
    ordinary: Boolean,
): FabricMinecraftFrameLayer.Sampled {
    val sampling = if (ordinary) null else FabricMinecraftSamplingMap(command, visible, scale)
    return FabricMinecraftFrameLayer.Sampled(command, clip, visible, sampling)
}

// Fractional clip edges discard physical pixel centers, rather than enclosing every touched logical cell.
// Admit only coverage representable by the existing integer GUI scissor; source UVs and destination stay untouched.
private fun resolveFabricClip(
    clips: List<DrawCommand>,
    integerClip: IntRect,
    scale: Int,
    allowInset: Boolean = false,
): IntRect? {
    var left = integerClip.left.toDouble()
    var top = integerClip.top.toDouble()
    var right = integerClip.right.toDouble()
    var bottom = integerClip.bottom.toDouble()
    clips.forEach { command ->
        if (command is DrawCommand.PushFractionalClip) {
            left = maxOf(left, command.bounds.left.toDouble()).coerceAtMost(integerClip.right.toDouble())
            top = maxOf(top, command.bounds.top.toDouble()).coerceAtMost(integerClip.bottom.toDouble())
            right = minOf(right, command.bounds.right.toDouble()).coerceAtLeast(integerClip.left.toDouble())
            bottom = minOf(bottom, command.bounds.bottom.toDouble()).coerceAtLeast(integerClip.top.toDouble())
        }
    }

    fun edge(value: Double): Double = ceil(value * scale - 0.5).coerceAtLeast(0.0) / scale
    val resolvedLeft = edge(left)
    val resolvedTop = edge(top)
    val resolvedRight = edge(maxOf(left, right))
    val resolvedBottom = edge(maxOf(top, bottom))
    if (listOf(resolvedLeft, resolvedTop, resolvedRight, resolvedBottom).any { it != floor(it) }) {
        if (allowInset.not()) return null
        // An opaque payload cannot be sampled by the portable fallback.
        // Keep only whole logical cells whose physical pixel centers fit inside every active clip.
        val x = ceil(resolvedLeft).toInt()
        val y = ceil(resolvedTop).toInt()
        return IntRect(x, y, maxOf(x, floor(resolvedRight).toInt()), maxOf(y, floor(resolvedBottom).toInt()))
    }
    return IntRect(resolvedLeft.toInt(), resolvedTop.toInt(), resolvedRight.toInt(), resolvedBottom.toInt())
}

private fun visibleFabricBounds(
    commandBounds: IntRect,
    clip: IntRect,
): IntRect? {
    val visible = intersectFabricBounds(commandBounds, clip)
    return visible.takeIf { 0 < it.width && 0 < it.height }
}

private fun includeFabricVisibleBounds(
    accumulated: IntRect?,
    visible: IntRect,
): IntRect {
    val previous = accumulated ?: return visible
    if (previous.encloses(visible)) return previous
    return IntRect(
        minOf(previous.left, visible.left),
        minOf(previous.top, visible.top),
        maxOf(previous.right, visible.right),
        maxOf(previous.bottom, visible.bottom),
    )
}

// Every portable command variant has an explicit coordinate conversion; splitting the visitor obscures clip balance.

/**
 * Localizes integer-only portable runs while preserving their ordered clips and image mapping.
 */
@JvmSynthetic
@Suppress("CyclomaticComplexMethod")
internal fun localizeFabricPortable(
    commands: List<DrawCommand>,
    bounds: IntRect,
): List<DrawCommand> {
    val offset = IntOffset(-bounds.left, -bounds.top)
    return commands.mapNotNull { command ->
        when (command) {
            is DrawCommand.FillRectangle -> {
                val visible = intersectFabricBounds(command.bounds, bounds)
                if (visible.width <= 0 || visible.height <= 0) null else DrawCommand.FillRectangle(visible + offset, command.color)
            }

            is DrawCommand.BlitImage -> {
                val visible = intersectFabricBounds(command.destination, bounds)
                if (visible.width <= 0 || visible.height <= 0) null else DrawCommand.BlitImage(command.image, command.source, command.destination + offset)
            }

            is DrawCommand.SampledImage -> {
                val destination = command.destination
                command.copy(destination = FloatRect(destination.left + offset.x, destination.top + offset.y, destination.right + offset.x, destination.bottom + offset.y))
            }

            is DrawCommand.BlitImagePixels -> {
                val visible = intersectFabricBounds(command.destination, bounds)
                if (visible.width <= 0 || visible.height <= 0) null else command.copy(destination = command.destination + offset)
            }

            is DrawCommand.PushClip -> {
                DrawCommand.PushClip(intersectFabricBounds(command.bounds, bounds) + offset)
            }

            is DrawCommand.PushFractionalClip -> {
                val clip = command.bounds
                val left = clip.left.coerceIn(bounds.left.toFloat(), bounds.right.toFloat())
                val top = clip.top.coerceIn(bounds.top.toFloat(), bounds.bottom.toFloat())
                val right = clip.right.coerceIn(left, bounds.right.toFloat())
                val bottom = clip.bottom.coerceIn(top, bounds.bottom.toFloat())
                DrawCommand.PushFractionalClip(FloatRect(left + offset.x, top + offset.y, right + offset.x, bottom + offset.y))
            }

            DrawCommand.PopClip -> {
                DrawCommand.PopClip
            }

            is DrawCommand.Platform -> {
                error("Portable layers cannot contain platform commands.")
            }
        }
    }
}

private fun IntRect.encloses(other: IntRect): Boolean = left <= other.left && top <= other.top && other.right <= right && other.bottom <= bottom

private fun intersectFabricBounds(
    first: IntRect,
    second: IntRect,
): IntRect {
    if (second.encloses(first)) return first
    val left = maxOf(first.left, second.left)
    val top = maxOf(first.top, second.top)
    val right = maxOf(left, minOf(first.right, second.right))
    val bottom = maxOf(top, minOf(first.bottom, second.bottom))
    return IntRect(left, top, right, bottom)
}

private fun fractionalClipsContain(
    clips: List<DrawCommand>,
    bounds: FloatRect,
    integerClip: IntRect,
): Boolean {
    val left = maxOf(bounds.left, integerClip.left.toFloat())
    val top = maxOf(bounds.top, integerClip.top.toFloat())
    val right = minOf(bounds.right, integerClip.right.toFloat())
    val bottom = minOf(bounds.bottom, integerClip.bottom.toFloat())
    return right <= left || bottom <= top ||
        clips.all { command ->
            if (command !is DrawCommand.PushFractionalClip) return@all true
            val horizontal = command.bounds.left <= left && right <= command.bounds.right
            val vertical = command.bounds.top <= top && bottom <= command.bounds.bottom
            horizontal && vertical
        }
}
