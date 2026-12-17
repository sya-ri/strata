package dev.s7a.strata.runtime.minecraft.font

/**
 * Immutable thread-safe in-memory pack source used by adapters and deterministic fixtures.
 * Construction copies all bytes and paths; reads always return a fresh array.
 *
 * @property name diagnostic label.
 * @param files canonical pack-relative files.
 * @param limits byte and entry ceilings checked before copying caller-owned arrays.
 * @throws IllegalArgumentException when a path is unsafe.
 */
public class MinecraftMemoryFontAssetSource(
    override val name: String,
    files: Map<String, ByteArray>,
    limits: MinecraftFontLoadLimits,
) : MinecraftBoundedFontAssetSource {
    private val files: Map<String, ByteArray>

    init {
        checkedFontPaths(files.keys, limits)
        checkAssetSizes(files.values, limits)
        files.keys.forEach { path -> path.checkedFontSourcePath() }
        this.files = files.mapValues { (_, bytes) -> bytes.copyOf() }
    }

    private val filePaths: Set<String> = this.files.keys.toSet()

    private fun checkAssetSizes(
        assets: Collection<ByteArray>,
        limits: MinecraftFontLoadLimits,
    ) {
        var total = 0L
        for (bytes in assets) {
            val size = bytes.size.toLong()
            requireFontLimit(size, limits.maxAssetBytes.toLong(), "in-memory asset bytes")
            requireFontLimit(size, limits.maxInputBytes - total, "in-memory source bytes")
            total += size
        }
    }

    /**
     * Copies an in-memory source using default ceilings while retaining the existing constructor signature.
     * Inputs, ownership, and failures follow the primary constructor.
     */
    public constructor(name: String, files: Map<String, ByteArray>) : this(name, files, MinecraftFontLoadLimits())

    override fun paths(): Set<String> = filePaths

    override fun read(path: String): ByteArray? = files[path.checkedFontSourcePath()]?.copyOf()

    override fun read(
        path: String,
        limits: MinecraftFontLoadLimits,
    ): ByteArray? {
        requireFontLimit(path.length.toLong(), limits.maxPathLength.toLong(), "in-memory path length")
        val bytes = files[path.checkedFontSourcePath()] ?: return null
        requireFontLimit(bytes.size.toLong(), limits.maxAssetBytes.toLong(), "in-memory asset bytes")
        return bytes.copyOf()
    }
}
