package dev.s7a.strata.runtime.minecraft.canvas

import dev.s7a.strata.component.Canvas
import dev.s7a.strata.component.evaluateComponentTree
import dev.s7a.strata.geometry.IntSize
import dev.s7a.strata.modifier.Modifier
import dev.s7a.strata.modifier.scaleToFit
import dev.s7a.strata.runtime.FrameTime
import dev.s7a.strata.runtime.render.DrawCommand
import dev.s7a.strata.spi.InternalStrataRuntimeApi
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * Checks transformed and device-dependent target extents on the deterministic native driver.
 */
@OptIn(InternalStrataRuntimeApi::class)
internal class NativeCanvasSizingTest {
    @Test
    fun integerScaledCanvasUsesFinalDimensionsAndFractionalPlacementDefersAcquisition() {
        NativeCanvasFixture().use { fixture ->
            val source = fixture.source()
            val size = IntSize(2, 2)
            val tree = fixture.tree(source, size)
            tree.update(evaluateComponentTree { Canvas(source, size, modifier = Modifier.scaleToFit(size, allowUpscaling = true)) })
            assertTrue(fixture.frame(tree, IntSize(5, 4)).isEmpty())
            assertTrue(fixture.driver.targets.isEmpty())
            val enlarged = fixture.frame(tree, IntSize(4, 4))
            val presentation = fixture.device.prepare(enlarged, FrameTime(1L), scale = 2)
            assertEquals(
                IntSize(8, 8),
                fixture.driver.targets
                    .single()
                    .size,
            )
            assertEquals(
                listOf(IntSize(4, 4)),
                fixture.producers
                    .single()
                    .captures
                    .single()
                    .logicalSizes,
            )
            fixture.submit(presentation)
        }
    }

    @Test
    fun targetLimitsDeferOnlyOversizedCapturesAndRecoverWithTheDevice() {
        NativeCanvasFixture().use { fixture ->
            val tree = fixture.tree()
            val other = fixture.tree(size = IntSize(1, 1))
            val commands = fixture.frame(tree) + fixture.frame(other, IntSize(1, 1))
            fixture.driver.maximumTextureSize = 2
            val partial = fixture.device.prepare(commands, FrameTime(1), 2)
            assertEquals(1, partial.drawCommands.size)
            assertNull(partial.captureOrNull())
            assertEquals(listOf(0, 1), fixture.producers.map { it.captureCalls })
            fixture.submit(partial)
            fixture.driver.maximumTextureSize = 4
            val complete = fixture.device.prepare(commands, FrameTime(2), 2)
            assertEquals(2, complete.drawCommands.size)
            assertEquals(2, complete.captureOrNull()?.size)
            fixture.submit(complete)
            val attempts = fixture.driver.allocationAttempts
            fixture.driver.maximumTextureSize = Int.MAX_VALUE
            val excessive = fixture.device.prepare(commands, FrameTime(3), 65_536)
            assertSame((complete.drawCommands.first() as DrawCommand.Platform).command, (excessive.drawCommands.first() as DrawCommand.Platform).command)
            assertEquals(complete.capture(), excessive.capture())
            assertEquals(attempts, fixture.driver.allocationAttempts)
            assertEquals(listOf(1, 2), fixture.producers.map { it.captureCalls })
            fixture.submit(excessive)
        }
    }
}
