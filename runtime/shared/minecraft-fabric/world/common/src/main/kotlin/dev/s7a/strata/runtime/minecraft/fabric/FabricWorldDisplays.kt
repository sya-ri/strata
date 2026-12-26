@file:OptIn(InternalStrataRuntimeApi::class)

package dev.s7a.strata.runtime.minecraft.fabric

import dev.s7a.strata.geometry.IntSize
import dev.s7a.strata.runtime.FrameTime
import dev.s7a.strata.runtime.minecraft.createMinecraftUiHost
import dev.s7a.strata.runtime.minecraft.font.lwjgl.LwjglMinecraftFontBackendFactory
import dev.s7a.strata.spi.InternalStrataRuntimeApi
import dev.s7a.strata.ui.UiCloseReason
import dev.s7a.strata.ui.UiDefinition
import dev.s7a.strata.ui.UiInputPolicy
import dev.s7a.strata.ui.UiInteractionMode
import dev.s7a.strata.ui.UiOperationResult
import dev.s7a.strata.ui.UiPresentation
import dev.s7a.strata.ui.UiRejection
import dev.s7a.strata.ui.UiSession
import dev.s7a.strata.ui.UiSessionStatus
import net.minecraft.client.Minecraft
import net.minecraft.world.entity.Entity
import net.minecraft.world.phys.Vec3
import org.slf4j.LoggerFactory

/**
 * Client-thread registry. Closing a handle immediately removes its panel from future submissions.
 * Texture retirement waits for frame completion because the game may still hold the submitted identifier.
 */
internal object FabricWorldDisplays {
    private val logger = LoggerFactory.getLogger(FabricWorldDisplays::class.java)
    private val active = linkedMapOf<Handle, WorldPanel>()
    private val retired = mutableListOf<WorldPanel>()
    private val slots = mutableSetOf<Int>()
    private val overlays = mutableListOf<() -> Unit>()
    private val backToFront = Comparator<WorldQuad> { left, right -> right.depth.compareTo(left.depth) }
    val hasDisplays: Boolean get() = active.isNotEmpty()

    /**
     * Validates the world and viewport before consuming the one-shot UI.
     */
    fun open(
        definition: UiDefinition,
        anchor: WorldAnchor,
        viewport: IntSize,
        style: WorldDisplayStyle,
        interactionRange: Double,
    ): WorldDisplay {
        val client = Minecraft.getInstance()
        check(client.isSameThread)
        FabricMinecraftCanvasHooks.requireRunning()
        val level = checkNotNull(client.level) { "World displays require a loaded client level." }
        require(anchor.valid(level)) { "The anchor must belong to the current client level." }
        require(0 < viewport.width && 0 < viewport.height)
        require(interactionRange.isFinite() && 0.0 <= interactionRange)
        val sampling = WorldSampling(viewport)
        sampling.requireFits(FabricNativeCanvasDriver.maximumTextureSize)
        val profile = cachedFabricMinecraftProfile(client.resourceManager, fabricMinecraftFontCompatibility(), fabricMinecraftFontOptions(client), ::extractMinecraftUiProfile)
        val platform = FabricMinecraftInventoryBridge.create(client, ::lookupFabricMinecraftSkin)
        val key = Handle(0.0 < interactionRange)
        val host =
            runCatching {
                createMinecraftUiHost(definition, profile, platform, LwjglMinecraftFontBackendFactory, key)
            }.onFailure { failure ->
                runCatching { platform.close() }.exceptionOrNull()?.let { FabricMinecraftFailures.addSuppressed(failure, it) }
            }.getOrThrow()
        runCatching {
            host.attach()
            check(client.level === level && anchor.valid(level))
            // Vanilla memoizes render types by texture identifier. Recycle names after the last queued use.
            val slot = (0..slots.size).first { it !in slots }
            val target = if (interactionRange == 0.0) null else WorldTarget(host, viewport, interactionRange) { retire(key, UiCloseReason.Failed) }
            active[key] = WorldPanel(level, anchor, sampling, style, host, slot, target)
            check(slots.add(slot))
            key.ready()
        }.onFailure { failure ->
            runCatching { host.close() }.exceptionOrNull()?.let { FabricMinecraftFailures.addSuppressed(failure, it) }
        }.getOrThrow()
        return key
    }

    /**
     * The registry owns all references to the level, target and UI. A closed handle retains none of them.
     */
    private class Handle(
        interactive: Boolean,
    ) : WorldDisplay,
        UiSession {
        override val presentation: UiPresentation? get() = null
        override val interactionMode = if (interactive) UiInteractionMode.Look else UiInteractionMode.None
        override val inputPolicy: UiInputPolicy get() = UiInputPolicy.All
        override var status: UiSessionStatus = UiSessionStatus.Opening
            private set

        /**
         * Marks the event receiver ready after attachment and registration have both succeeded.
         */
        fun ready() {
            status = UiSessionStatus.Ready()
        }

        /**
         * Publishes the terminal reason before the host can run a disposal callback.
         */
        fun retired(reason: UiCloseReason) {
            status = UiSessionStatus.Closed(reason)
        }

        override fun setInputPolicy(policy: UiInputPolicy): UiOperationResult = unsupported()

        override fun switch(presentation: UiPresentation): UiOperationResult = unsupported()

        override fun setInteractionMode(mode: UiInteractionMode): UiOperationResult = unsupported()

        private fun unsupported(): UiOperationResult = UiOperationResult.Rejected(if (status is UiSessionStatus.Closed) UiRejection.Closed else UiRejection.Unsupported)

        override var style: WorldDisplayStyle
            get() = activePanel().style
            set(value) {
                activePanel().style = value
            }

        override fun moveTo(
            position: Vec3,
            durationTicks: Int,
        ) {
            activePanel().relocate(WorldAnchor(position), durationTicks)
        }

        override fun follow(
            entity: Entity,
            offset: Vec3,
        ) {
            activePanel().relocate(WorldAnchor(offset, entity), 0)
        }

        private fun activePanel(): WorldPanel {
            val client = Minecraft.getInstance()
            check(client.isSameThread)
            val panel = checkNotNull(active[this]) { "World display is closed." }
            if (panel.valid(client.level).not()) {
                retire(this, UiCloseReason.WorldExited)
                error("World display lost its level or entity.")
            }
            return panel
        }

        override fun close() {
            check(Minecraft.getInstance().isSameThread)
            retire(this)
        }
    }

    /**
     * Called by the selected native world pass, including frames between client ticks.
     */
    fun render(
        view: WorldView,
        projection: WorldProjection,
        submit: (WorldQuad) -> Unit,
    ) {
        overlays.clear()
        if (active.isEmpty()) return
        val visible = mutableListOf<WorldQuad>()
        val ray = WorldRasterScratch().use { scratch -> prepareVisible(view, projection, scratch, visible) }
        // Preserve opening order on ties, including after a texture slot has been recycled.
        if (1 < visible.size) visible.sortWith(backToFront)
        visible.forEach(submit)
        WorldInput.finishFrame(ray)
    }

    private fun prepareVisible(
        view: WorldView,
        projection: WorldProjection,
        scratch: WorldRasterScratch,
        visible: MutableList<WorldQuad>,
    ): WorldRay? {
        val time = FrameTime(System.nanoTime())
        val level = Minecraft.getInstance().level
        var ray: WorldRay? = null
        active.keys.toList().forEach { key ->
            val panel = active[key] ?: return@forEach
            if (panel.valid(level).not()) {
                retire(key, UiCloseReason.WorldExited)
                return@forEach
            }
            val quad =
                runCatching { panel.frame(view, projection, time, scratch) }.getOrElse { failure ->
                    retire(key, UiCloseReason.Failed)
                    if ((failure is Exception).not()) throw failure
                    logger.warn("Strata closed a failed world display", failure)
                    return@forEach
                } ?: return@forEach
            if (key in active) {
                visible.add(quad)
                panel.target?.let { target ->
                    val aim = ray ?: projection.aim(view.camera)?.also { ray = it } ?: return@let
                    WorldInput.consider(target, aim, quad)
                }
            }
        }
        return ray
    }

    /**
     * Retains one detached draw per see-through panel until this world pass finishes.
     */
    fun deferOverlay(draw: () -> Unit) {
        overlays.add(draw)
    }

    val hasOverlays: Boolean get() = overlays.isNotEmpty()

    /**
     * Composite after clouds while the world projection and camera transform are still active.
     */
    fun flushOverlays() {
        try {
            overlays.forEach { it() }
        } finally {
            overlays.clear()
        }
    }

    /**
     * Removes stale owners and advances motion independently of render frequency.
     */
    fun tick() {
        if (active.isEmpty()) return
        val client = Minecraft.getInstance()
        val level = client.level
        val advance = client.isPaused.not()
        var invalid: MutableList<Handle>? = null
        active.forEach { (key, panel) ->
            if (panel.valid(level).not()) {
                val stale = invalid ?: mutableListOf<Handle>().also { invalid = it }
                stale.add(key)
            } else if (advance) {
                panel.tick()
            }
        }
        invalid?.forEach { retire(it, UiCloseReason.WorldExited) }
    }

    private fun retire(
        key: Handle,
        reason: UiCloseReason = UiCloseReason.Closed,
    ) {
        val panel = active.remove(key) ?: return
        key.retired(reason)
        retired.add(panel)
        panel.target?.retire()
    }

    /**
     * Releases the previous frame's borrowed textures and retained trees.
     */
    fun afterFrame() {
        overlays.clear()
        if (retired.isEmpty()) return
        val pending = retired.toList()
        retired.clear()
        pending.forEach { panel ->
            slots.remove(panel.slot)
            runCatching { panel.close() }.onFailure { logger.warn("Failed to release a world display", it) }
        }
    }

    /**
     * Ends all ownership before the native texture manager shuts down.
     */
    fun closeAll() {
        active.keys.toList().forEach { retire(it, UiCloseReason.Disconnected) }
        afterFrame()
    }
}
