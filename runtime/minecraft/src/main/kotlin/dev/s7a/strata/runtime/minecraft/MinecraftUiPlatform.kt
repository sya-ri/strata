package dev.s7a.strata.runtime.minecraft

import dev.s7a.strata.component.PlayerSkinSource
import dev.s7a.strata.component.SlotBinding
import dev.s7a.strata.render.DrawImage
import dev.s7a.strata.resource.ResourceId
import dev.s7a.strata.spi.InternalStrataRuntimeApi
import dev.s7a.strata.text.UiText

/**
 * Owner-thread platform services used by Minecraft-backed components without exposing version-specific game types.
 *
 * One host owns the platform from successful construction through terminal close.
 * The host may memoize an admitted successful [image] result for each identifier; a new platform and host are required to expose resource-pack replacements reliably.
 * The platform may lend stable bindings to retained nodes, but [close] releases every observer, item snapshot, callback, and native reference.
 */
@InternalStrataRuntimeApi
public interface MinecraftUiPlatform : AutoCloseable {
    /**
     * Returns the stable retained-node binding for one declarative Slot locator.
     *
     * @param binding immutable locator interpreted against the active player and current menu.
     * @return a stable owner-thread binding owned by this platform. Report temporary lookup failures through [MinecraftInventorySlotBinding.available] and poll on refresh.
     * @throws IllegalArgumentException when [binding] cannot be resolved by the current menu.
     * @throws IllegalStateException when called from another thread or after platform close.
     */
    public fun inventorySlot(binding: SlotBinding): MinecraftInventorySlotBinding

    /**
     * Resolves one translation with the current client language during declaration.
     * Return null to display its literal fallback or key. The default supports hosts without a language manager.
     * The result must be stable for a declaration pass. Do not mutate session state from this callback.
     */
    public fun translate(text: UiText.Translated): String? = null

    /**
     * Resolves one resource-pack image through the active resource manager.
     *
     * The host may reuse an admitted successful result for structurally equal identifiers, so adapters must not depend on a call for every declarative use.
     * Resolution failures and results beyond the host's admission limits are not retained and may be retried during the same host lifetime.
     *
     * @param resource platform-neutral resource identifier.
     * @return detached immutable pixels reflecting the currently active pack stack.
     * @throws IllegalArgumentException when the resource is missing or cannot be decoded as an image.
     * @throws IllegalStateException when called from another thread or after platform close.
     */
    public fun image(resource: ResourceId): DrawImage

    /**
     * Starts one player-skin lookup owned by the returned binding.
     *
     * Pixel sources are not passed to this operation.
     * Lookup completion may occur off-thread, while observable state is committed only by [refresh].
     *
     * @param source current-player, name, or UUID lookup source.
     * @return a new owner-thread binding initially pending or already resolved from cache.
     * @throws IllegalArgumentException when [source] contains direct pixels.
     * @throws IllegalStateException when called from another thread or after platform close.
     */
    public fun playerSkin(source: PlayerSkinSource): MinecraftPlayerSkinBinding

    /**
     * Polls current game state and synchronously notifies bindings whose immutable item snapshots changed.
     *
     * The host invokes this immediately before every attached frame so direct inventory packets and menu transactions share one update boundary.
     * A version adapter may coalesce calls that belong to one atomic native presentation batch; an asynchronous result arriving after that batch's first poll remains pending for the next presentation batch.
     *
     * @throws IllegalStateException when called from another thread or after platform close.
     * @throws Throwable when platform state cannot be read or an observer fails.
     */
    public fun refresh()

    /**
     * Permanently releases platform bindings and native references on the owner thread.
     *
     * Close is idempotent after completion.
     *
     * @throws IllegalStateException when called from another thread.
     * @throws Throwable when cleanup fails.
     */
    override fun close()
}
