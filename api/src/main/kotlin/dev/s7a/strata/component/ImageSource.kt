package dev.s7a.strata.component

import dev.s7a.strata.render.DrawImage
import dev.s7a.strata.resource.ResourceId

/**
 * Platform-neutral source for an image component or image-backed modifier.
 *
 * Pixel sources retain an immutable snapshot directly.
 * Resource sources retain only an identifier and are resolved through the active runtime resource manager during screen evaluation, preserving resource-pack replacement.
 * A missing, unreadable or empty source paints no image or background in the Minecraft and Web runtimes.
 * The image keeps its requested layout size. With no explicit extent or source region, a missing image has zero natural size.
 * A later declaration can supply usable pixels without replacing the screen.
 */
public sealed interface ImageSource {
    /**
     * Uses one immutable caller-provided pixel snapshot.
     *
     * @property image immutable source pixels retained without copying.
     */
    public data class Pixels(
        public val image: DrawImage,
    ) : ImageSource

    /**
     * Resolves pixels from the active runtime resource manager.
     *
     * @property id immutable resource-pack identifier.
     */
    public data class Resource(
        public val id: ResourceId,
    ) : ImageSource
}
