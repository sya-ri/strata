package dev.s7a.strata.integration.minecraft.fabric

import java.nio.file.Path
import java.util.UUID

/**
 * Keeps the write-once Vulkan reports with the run ID from this client's shutdown receipt.
 * Failed attempts retain their diagnostics without preventing another run in the same parity directory.
 */
internal val MinecraftCanvasTestContext.vulkanEvidenceDirectory: Path
    get() {
        val runId = UUID.fromString(requireNotNull(System.getProperty("strata.canvas.shutdown.run")))
        return outputDirectory.resolve("vulkan").resolve(runId.toString())
    }
