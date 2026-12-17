package dev.s7a.strata.integration.minecraft.fabric

import dev.s7a.strata.integration.minecraft.fabric.MinecraftFontParityFixture.Target
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Path
import javax.imageio.ImageIO

/**
 * Validates complete per-scale GPU proof reports before a loaded or offline acceptance receipt can be issued.
 * Input hashes bind each report to its actual current float, precision, native, and portable files.
 * This helper retains detached metadata only and propagates missing, malformed, or unsuccessful evidence as a failure.
 */
internal object MinecraftFontGpuReceipt {
    /**
     * Returns all required proof files after checking scale coverage, classified counts, and every input hash.
     * The compiled target selects whether format-only pipeline declarations also require exact visible RGB calibration.
     */
    fun verify(
        output: Path,
        target: Target,
    ): List<Path> =
        (1..3)
            .flatMap { scale ->
                val report = output.resolve("font-native-$scale-comparison.properties")
                val values = read(report)
                val schema = Schema.entries.singleOrNull { it.version == checkNotNull(values["schemaVersion"]).toInt() }
                check(schema == Schema.Initial && checkNotNull(values["scale"]).toInt() == scale) { "Unsupported or mismatched native font proof." }
                val counts = MinecraftFontGpuComparison.Difference.entries.associateWith { kind -> checkNotNull(values["pixels.${kind.name}"]).toInt() }
                check(counts.values.all { 0 <= it }) { "Negative native font proof count." }
                val viewport = MinecraftFontParityFixture.viewport
                check(counts.values.sumOf { it.toLong() } == viewport.width.toLong() * viewport.height * scale * scale) { "Native font proof must cover every physical pixel." }
                check(counts.filterKeys { it.accepted.not() }.values.sumOf { it.toLong() } == 0L) { "Native font proof still contains unclassified differences." }
                val evidence = evidence(output, scale)
                evidence.forEach { path ->
                    check(values["evidence.${path.fileName}.sha256"] == MinecraftFontParityFixture.sha256(Files.readAllBytes(path))) { "Native font proof input changed: $path" }
                }
                buildList {
                    addAll(evidence)
                    add(report)
                    when (target) {
                        Target.LegacyStb, Target.LegacyFreeType -> Unit
                        Target.CurrentFreeType, Target.RenderPearlFreeType, Target.RenderPearl264 -> add(verifyCalibration(output, scale))
                    }
                }
            }.distinct()

    /**
     * Rechecks the calibration's visible RGB against the opaque ordinary native capture at the requested physical scale.
     * Required metadata cannot replace this exact comparison; missing, resized, nonopaque ordinary captures, or changed RGB fail.
     * Calibration alpha remains unmodified evidence and is not compared with the Screenshot PNG's opaque alpha.
     * The returned file is included in the receipt's hashes and is independently checked again by the offline JVM.
     */
    fun verifyCalibration(
        output: Path,
        scale: Int,
    ): Path {
        require(scale in 1..3) { "Unsupported native font calibration scale." }
        val values = read(output.resolve("native-float-state-$scale.properties"))
        check(checkNotNull(values["pipelineFormatOnly"]).toBooleanStrict()) { "Native float capture changed more than the color target format." }
        val result = Calibration.entries.singleOrNull { it.value == values["visibleRgbCalibration"] }
        check(result == Calibration.Exact) { "Native float capture lacks exact visible RGB calibration." }
        val nativePath = output.resolve("font-native-$scale.png")
        val calibrationPath = output.resolve("font-native-calibration-$scale.png")
        verifyVisibleCalibration(nativePath, calibrationPath, scale)
        return calibrationPath
    }

    /**
     * Compares exact visible RGB between an ordinary Screenshot PNG and an independent raw calibration capture.
     * Every ordinary pixel must be opaque, while calibration alpha is preserved and excluded from this comparison.
     * Reads synchronously without modifying either file, retaining images, or requiring a completed float receipt.
     *
     * @param nativePath ordinary native Screenshot PNG for the requested physical scale.
     * @param calibrationPath raw RGBA8 calibration PNG whose visible RGB must match at every pixel.
     * @param scale one of the three fixture densities, determining both expected physical dimensions.
     * @throws IllegalArgumentException when the scale is unsupported.
     * @throws IllegalStateException when either capture is missing, invalid, resized, or has different visible RGB, or the ordinary image is nonopaque.
     * @throws java.io.IOException when an input cannot be read.
     */
    fun verifyVisibleCalibration(
        nativePath: Path,
        calibrationPath: Path,
        scale: Int,
    ) {
        require(scale in 1..3) { "Unsupported native font calibration scale." }
        check(Files.isRegularFile(nativePath, LinkOption.NOFOLLOW_LINKS) && Files.isRegularFile(calibrationPath, LinkOption.NOFOLLOW_LINKS)) { "Required native calibration image is missing." }
        val native = checkNotNull(ImageIO.read(nativePath.toFile())) { "Invalid ordinary native capture." }
        val calibration = checkNotNull(ImageIO.read(calibrationPath.toFile())) { "Invalid native calibration capture." }
        val viewport = MinecraftFontParityFixture.viewport
        check(native.width == viewport.width * scale && native.height == viewport.height * scale) { "Native calibration viewport differs from the fixture." }
        check(native.width == calibration.width && native.height == calibration.height) { "Native calibration changed the physical viewport." }
        val expected = native.getRGB(0, 0, native.width, native.height, null, 0, native.width)
        val actual = calibration.getRGB(0, 0, calibration.width, calibration.height, null, 0, calibration.width)
        check(expected.all { pixel -> pixel ushr 24 == 0xFF }) { "Ordinary native Screenshot pixels must be opaque." }
        check(expected.indices.all { index -> (expected[index] and 0xFFFFFF) == (actual[index] and 0xFFFFFF) }) {
            "Format-only native pipeline calibration changed visible RGB pixels."
        }
    }

    /**
     * Returns a checked count of all allowed final image differences across the three required physical scales.
     */
    fun differences(output: Path): Int =
        (1..3).sumOf { scale ->
            val values = read(output.resolve("font-native-$scale-comparison.properties"))
            MinecraftFontGpuComparison.Difference.entries.filter { it.accepted && it != MinecraftFontGpuComparison.Difference.Exact }.sumOf { kind ->
                checkNotNull(values["pixels.${kind.name}"]).toInt()
            }
        }

    private fun evidence(
        output: Path,
        scale: Int,
    ): List<Path> =
        listOf(
            "font-native-$scale.png",
            "font-headless-$scale.png",
            "font-native-$scale.rgba32f",
            "native-float-state-$scale.properties",
            "font-native-$scale-classifications.tsv",
        ).map(output::resolve)

    private fun read(path: Path): Map<String, String> {
        val values = linkedMapOf<String, String>()
        Files.readAllLines(path).filter { it.isNotEmpty() }.forEach { line ->
            val separator = line.indexOf('=')
            check(0 < separator) { "Malformed native GPU proof: $path" }
            check(values.put(line.substring(0, separator), line.substring(separator + 1)) == null) { "Duplicate native GPU proof key: $path" }
        }
        return values
    }

    private enum class Schema(
        val version: Int,
    ) {
        Initial(1),
    }

    private enum class Calibration(
        val value: String,
    ) {
        Exact("exact"),
    }
}
