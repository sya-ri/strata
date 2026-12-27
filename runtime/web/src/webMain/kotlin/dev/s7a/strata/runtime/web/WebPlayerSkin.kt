package dev.s7a.strata.runtime.web

import dev.s7a.strata.render.DrawImage

/**
 * Host-resolved asynchronous player skin; no network access occurs during UI evaluation.
 */
public sealed interface WebPlayerSkin {
    /**
     * Profile lookup or image decoding is pending.
     */
    public data object Loading : WebPlayerSkin

    /**
     * Lookup failed; the component presents its declared failure slot.
     */
    public data object Failed : WebPlayerSkin

    /**
     * Immutable skin snapshot. Hosts should normalize legacy layouts before publishing.
     * Other extents use the failure slot until a 64 by 64 snapshot arrives.
     */
    public data class Ready(
        public val image: DrawImage,
    ) : WebPlayerSkin
}
