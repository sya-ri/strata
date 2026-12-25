@file:OptIn(InternalStrataRuntimeApi::class)

package dev.s7a.strata.runtime.minecraft.fabric

import dev.s7a.strata.geometry.IntSize
import dev.s7a.strata.runtime.FrameTime
import dev.s7a.strata.runtime.minecraft.createMinecraftUiHost
import dev.s7a.strata.runtime.minecraft.font.lwjgl.LwjglMinecraftFontBackendFactory
import dev.s7a.strata.spi.InternalStrataRuntimeApi
import dev.s7a.strata.ui.UiDefinition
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

    /**
     * Validates the world and viewport before consuming the one-shot UI.
     */
    fun open(
        definition: UiDefinition,
        anchor: WorldAnchor,
        viewport: IntSize,
        style: WorldDisplayStyle,
    ): WorldDisplay {
        val client = Minecraft.getInstance()
        check(client.isSameThread)
        FabricMinecraftCanvasHooks.requireRunning()
        val level = checkNotNull(client.level) { "World displays require a loaded client level." }
        require(anchor.valid(level)) { "The anchor must belong to the current client level." }
        require(0 < viewport.width && 0 < viewport.height)
        Math.multiplyExact(viewport.width, viewport.height)
        val profile = cachedFabricMinecraftProfile(client.resourceManager, fabricMinecraftFontCompatibility(), fabricMinecraftFontOptions(client), ::extractMinecraftUiProfile)
        val platform = FabricMinecraftInventoryBridge.create(client, ::lookupFabricMinecraftSkin)
        val host =
            runCatching {
                createMinecraftUiHost(definition, profile, platform, LwjglMinecraftFontBackendFactory)
            }.onFailure { failure ->
                runCatching { platform.close() }.exceptionOrNull()?.let { FabricMinecraftFailures.addSuppressed(failure, it) }
            }.getOrThrow()
        val key = Handle()
        runCatching {
            host.attach()
            check(client.level === level && anchor.valid(level))
            // Vanilla memoizes render types by texture identifier. Recycle names after the last queued use.
            val slot = (0..slots.size).first { it !in slots }
            active[key] = WorldPanel(level, anchor, viewport, style, host, slot)
            check(slots.add(slot))
        }.onFailure { failure ->
            runCatching { host.close() }.exceptionOrNull()?.let { FabricMinecraftFailures.addSuppressed(failure, it) }
        }.getOrThrow()
        return key
    }

    /**
     * The registry owns all references to the level, target and UI. A closed handle retains none of them.
     */
    private class Handle : WorldDisplay {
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
                retire(this)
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
        submit: (WorldQuad) -> Unit,
    ) {
        overlays.clear()
        if (active.isEmpty()) return
        val time = FrameTime(System.nanoTime())
        val level = Minecraft.getInstance().level
        active.keys.toList().forEach { key ->
            val panel = active[key] ?: return@forEach
            if (panel.valid(level).not()) {
                retire(key)
                return@forEach
            }
            val quad =
                runCatching { panel.frame(view, time) }.getOrElse { failure ->
                    retire(key)
                    if ((failure is Exception).not()) throw failure
                    logger.warn("Strata closed a failed world display", failure)
                    return@forEach
                }
            if (key in active) submit(quad)
        }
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
        val client = Minecraft.getInstance()
        active.filterValues { it.valid(client.level).not() }.keys.forEach(::retire)
        if (client.isPaused.not()) active.values.forEach(WorldPanel::tick)
    }

    private fun retire(key: Handle) {
        active.remove(key)?.let(retired::add)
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
        active.keys.toList().forEach(::retire)
        afterFrame()
    }
}
