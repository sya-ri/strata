package dev.s7a.strata.component

import dev.s7a.strata.geometry.DoubleOffset
import dev.s7a.strata.geometry.IntSize
import dev.s7a.strata.geometry.LongRect
import dev.s7a.strata.geometry.exactDoubleCenterOrNull
import dev.s7a.strata.geometry.exactDoubleMidpointOrNull
import dev.s7a.strata.geometry.hasExactlyRepresentableDoubleEdges
import dev.s7a.strata.internal.platform.currentOwner
import dev.s7a.strata.spi.InternalStrataRuntimeApi

/**
 * Caller-owned mutable transform shared by viewports and independent navigation controls.
 *
 * Center coordinates use the content coordinate space, and zoom is a multiplier over the viewport's [PanZoomFit] scale.
 * The first measured live viewport supplies the reference geometry. Other views apply the shared center and zoom to their own bounds and fit.
 * With no live viewport, position and zoom survive while coordinate conversion returns to the identity transform.
 * Reads, writes, observation, geometry publication, and observer release are confined to the construction execution owner.
 * Observer feedback coalesces to the latest metrics, excluding writers for the rest of the current notification.
 * If an observer fails, the committed metrics remain current, every other still-live observer is attempted, and the first failure escapes with later failures suppressed.
 * The state owns no retained nodes or rendering resources.
 *
 * @param initialCenter requested initial content center, or null to center the first published content bounds.
 * @param initialZoom initial zoom multiplier within [PanZoomState.minimumZoom] and [PanZoomState.maximumZoom].
 * @property minimumZoom positive finite minimum zoom multiplier.
 * @property maximumZoom positive finite maximum zoom multiplier.
 * @throws IllegalArgumentException when zoom limits or initial values are invalid.
 */
@Suppress("TooManyFunctions") // Navigation, coordinate conversion, observation, and viewport geometry form one transform owner.
public class PanZoomState(
    initialCenter: DoubleOffset? = null,
    initialZoom: Double = 1.0,
    public val minimumZoom: Double = 1.0,
    public val maximumZoom: Double = 64.0,
) {
    private val owner = currentOwner()
    private val observers = ComponentObservers<PanZoomMetrics>()
    private val viewports = linkedMapOf<Any, PanZoomMetrics>()
    private var centerRequested: Boolean = initialCenter != null
    private var currentMetrics: PanZoomMetrics

    init {
        require(minimumZoom.isFinite() && 0.0 < minimumZoom) { "Minimum zoom must be finite and positive." }
        require(maximumZoom.isFinite() && minimumZoom <= maximumZoom) { "Maximum zoom must be finite and at least the minimum zoom." }
        require(initialZoom.isFinite() && minimumZoom <= initialZoom && initialZoom <= maximumZoom) {
            "Initial zoom must be finite and within the configured limits."
        }
        currentMetrics =
            PanZoomMetrics(
                center = initialCenter ?: DoubleOffset.Zero,
                zoom = initialZoom,
            )
    }

    /**
     * Current immutable transform and geometry snapshot.
     *
     * @throws IllegalStateException when read from another execution owner.
     */
    public val metrics: PanZoomMetrics
        get() {
            checkOwner()
            return currentMetrics
        }

    /**
     * Moves the viewport center by a displacement in content units.
     *
     * Known geometry clamps the result so content remains centered on axes smaller than the viewport and no larger axis exposes space beyond its bounds.
     * Before geometry is known, the requested center is retained for the first viewport publication.
     *
     * @param delta finite content-coordinate displacement.
     * @return the resulting clamped center.
     * Displacements that overflow a finite coordinate saturate at the corresponding finite endpoint.
     * @throws IllegalStateException when called from another execution owner.
     * @throws Throwable when a state observer fails after the new metrics are committed.
     */
    public fun panBy(delta: DoubleOffset): DoubleOffset = panFrom(metrics, delta)

    /**
     * Applies a content-space drag relative to the receiving view's visible center.
     */
    internal fun panFrom(
        view: PanZoomMetrics,
        delta: DoubleOffset,
    ): DoubleOffset {
        val center = view.center
        return centerOn(DoubleOffset((center.x + delta.x).saturated(), (center.y + delta.y).saturated()))
    }

    /**
     * Centers the viewport on a content coordinate.
     *
     * @param position requested finite content coordinate.
     * @return the resulting clamped center.
     * @throws IllegalStateException when called from another execution owner.
     * @throws Throwable when a state observer fails after the new metrics are committed.
     */
    public fun centerOn(position: DoubleOffset): DoubleOffset {
        checkOwner()
        centerRequested = true
        val next = withCenter(currentMetrics, position)
        publish(next, origin = null)
        return next.center
    }

    /**
     * Multiplies zoom and optionally preserves one viewport-local anchor.
     *
     * Values beyond configured limits are clamped.
     * An anchor is applied only after viewport geometry is known; before that publication, zoom changes while the requested center remains unchanged.
     * Bounds clamping may move the anchored content coordinate when preserving it would expose space beyond content.
     *
     * @param factor positive finite zoom multiplier.
     * @param anchor optional finite viewport-local coordinate to keep over the same content coordinate.
     * @return the resulting clamped zoom multiplier.
     * @throws IllegalArgumentException when `factor` is not finite and positive.
     * @throws IllegalStateException when called from another execution owner.
     * @throws Throwable when a state observer fails after the new metrics are committed.
     */
    public fun zoomBy(
        factor: Double,
        anchor: DoubleOffset? = null,
    ): Double {
        checkOwner()
        require(factor.isFinite() && 0.0 < factor) { "Zoom factor must be finite and positive." }
        val product = currentMetrics.zoom * factor
        val requested =
            when {
                product.isInfinite() -> maximumZoom
                product == 0.0 -> minimumZoom
                else -> product
            }
        return zoomTo(requested, anchor)
    }

    /**
     * Sets zoom and optionally preserves one viewport-local anchor.
     *
     * Values beyond configured limits are clamped.
     * An anchor is applied only after viewport geometry is known; bounds clamping still takes precedence.
     *
     * @param zoom requested positive finite zoom multiplier.
     * @param anchor optional finite viewport-local coordinate to keep over the same content coordinate.
     * @return the resulting clamped zoom multiplier.
     * @throws IllegalArgumentException when `zoom` is not finite and positive.
     * @throws IllegalStateException when called from another execution owner.
     * @throws Throwable when a state observer fails after the new metrics are committed.
     */
    public fun zoomTo(
        zoom: Double,
        anchor: DoubleOffset? = null,
    ): Double = zoomFrom(metrics, zoom, anchor)

    /**
     * Keeps the anchor in the receiving view's coordinate space before applying the reference viewport's bounds.
     */
    internal fun zoomFrom(
        view: PanZoomMetrics,
        zoom: Double,
        anchor: DoubleOffset?,
    ): Double {
        checkOwner()
        require(zoom.isFinite() && 0.0 < zoom) { "Zoom must be finite and positive." }
        val nextZoom = zoom.coerceIn(minimumZoom, maximumZoom)
        val reference = currentMetrics
        if (nextZoom == reference.zoom) return reference.zoom
        val local = withZoom(view, nextZoom, anchor)
        val next =
            if (view === reference) {
                local
            } else {
                buildMetrics(local.center, nextZoom, reference.contentBounds, reference.viewportSize, reference.fit)
            }
        publish(next, origin = null)
        return next.zoom
    }

    /**
     * Restores minimum zoom and centers the current content bounds.
     *
     * Before geometry is known, reset forgets an explicit center so the first viewport publication supplies it.
     *
     * @return the resulting metrics snapshot.
     * @throws IllegalStateException when called from another execution owner.
     * @throws Throwable when a state observer fails after the new metrics are committed.
     */
    public fun reset(): PanZoomMetrics {
        checkOwner()
        val next =
            if (currentMetrics.geometryKnown) {
                buildMetrics(
                    center = contentCenter(currentMetrics.contentBounds),
                    zoom = minimumZoom,
                    contentBounds = currentMetrics.contentBounds,
                    viewportSize = currentMetrics.viewportSize,
                    fit = currentMetrics.fit,
                )
            } else {
                currentMetrics.copy(center = DoubleOffset.Zero, zoom = minimumZoom)
            }
        centerRequested = currentMetrics.geometryKnown
        publish(next, origin = null)
        return next
    }

    /**
     * Converts a viewport-local coordinate to the current content coordinate space.
     *
     * @param position finite viewport-local coordinate.
     * @return the corresponding finite content coordinate.
     * Before geometry is known this is the identity transform. Overflow saturates to the nearest finite coordinate.
     * @throws IllegalStateException when the caller uses another execution owner.
     */
    public fun localToContent(position: DoubleOffset): DoubleOffset {
        checkOwner()
        if (currentMetrics.geometryKnown.not()) return position
        return localToContent(position, currentMetrics)
    }

    /**
     * Converts a content coordinate to the current viewport-local coordinate space.
     *
     * @param position finite content coordinate.
     * @return the corresponding finite viewport-local coordinate.
     * Before geometry is known this is the identity transform. Overflow saturates to the nearest finite coordinate.
     * @throws IllegalStateException when the caller uses another execution owner.
     */
    public fun contentToLocal(position: DoubleOffset): DoubleOffset {
        checkOwner()
        if (currentMetrics.geometryKnown.not()) return position
        return contentToLocal(position, currentMetrics)
    }

    /**
     * Converts an overlay anchor using the owning viewport's fit and allocation.
     */
    internal fun contentToLocal(
        position: DoubleOffset,
        metrics: PanZoomMetrics,
    ): DoubleOffset {
        val viewportCenter = viewportCenter(metrics.viewportSize)
        return DoubleOffset(
            ((position.x - metrics.center.x) * metrics.scale + viewportCenter.x).saturated(),
            ((position.y - metrics.center.y) * metrics.scale + viewportCenter.y).saturated(),
        )
    }

    /**
     * Registers one privileged owner-confined observer without immediately invoking it.
     *
     * The returned handle is the identity required for geometry publication and must be closed by its retained owner.
     * Closing the reference viewport promotes the next measured view. With no views the last snapshot is retained.
     * This runtime extension contract is opt-in and may evolve between minor releases.
     *
     * @param callback owner-confined invalidation callback receiving each published metrics snapshot except geometry feedback from its own [updateGeometry] call.
     * @return privileged observer identity owned by the caller until closed.
     * @throws IllegalStateException when called from another execution owner.
     */
    @InternalStrataRuntimeApi
    public fun observe(callback: (PanZoomMetrics) -> Unit): PanZoomStateObserver {
        checkOwner()
        val token = observers.add(callback)
        return PanZoomStateObserver(
            token = token,
            release = {
                checkOwner()
                observers.remove(token)
                releaseGeometry(token)
            },
        )
    }

    /**
     * Publishes positive content and viewport geometry from one privileged retained viewport.
     *
     * The first measured live viewport supplies reference geometry. Feedback to that origin is suppressed during its own measurement.
     * A source or size replacement may update geometry through the same observer.
     * This runtime extension contract is opt-in and may evolve between minor releases.
     *
     * @param contentBounds positive half-open content rectangle whose four edges and midpoint are exactly representable in the double coordinate space.
     * @param viewportSize positive logical viewport size.
     * @param fit base scale policy.
     * @param origin live observer that owns this geometry.
     * @throws IllegalArgumentException when geometry is empty or its bound edges or axis midpoints are not exactly representable.
     * @throws IllegalStateException when the observer is released or the caller uses another execution owner.
     * @throws Throwable when a different state observer fails after the new geometry is committed.
     */
    @InternalStrataRuntimeApi
    public fun updateGeometry(
        contentBounds: LongRect,
        viewportSize: IntSize,
        fit: PanZoomFit,
        origin: PanZoomStateObserver,
    ) {
        checkOwner()
        check(origin.token in observers) { "Pan-and-zoom geometry requires a live observer." }
        require(0L < contentBounds.width && 0L < contentBounds.height) { "Pan-and-zoom content bounds must be positive." }
        require(0 < viewportSize.width && 0 < viewportSize.height) { "Pan-and-zoom viewport size must be positive." }
        validateDoubleBounds(contentBounds)
        val requestedCenter = if (centerRequested) currentMetrics.center else contentCenter(contentBounds)
        val next = buildMetrics(requestedCenter, currentMetrics.zoom, contentBounds, viewportSize, fit)
        viewports[origin.token] = next
        centerRequested = true
        if (viewports.keys.first() === origin.token) publish(next, origin.token)
    }

    /**
     * Uses local coordinates for a matching live view. Independent controls use the reference transform.
     */
    internal fun forInput(
        bounds: LongRect,
        size: IntSize,
        fit: PanZoomFit,
    ): PanZoomMetrics {
        checkOwner()
        if (viewports.size < 2) return currentMetrics
        val measured = viewports.values.any { it.contentBounds == bounds && it.viewportSize == size && it.fit == fit }
        return if (measured) forViewport(bounds, size, fit) else currentMetrics
    }

    /**
     * Resolves the shared navigation position within one measured view's local geometry.
     */
    internal fun forViewport(
        bounds: LongRect,
        size: IntSize,
        fit: PanZoomFit,
    ): PanZoomMetrics {
        checkOwner()
        val shared = currentMetrics
        if (shared.contentBounds == bounds && shared.viewportSize == size && shared.fit == fit) return shared
        return buildMetrics(shared.center, shared.zoom, bounds, size, fit)
    }

    /**
     * Withdraws a collapsed view without dropping its subscription or the last navigation position.
     */
    @OptIn(InternalStrataRuntimeApi::class)
    internal fun collapse(origin: PanZoomStateObserver) {
        checkOwner()
        releaseGeometry(origin.token)
    }

    private fun releaseGeometry(token: Any) {
        val reference = viewports.keys.firstOrNull() === token
        if (viewports.remove(token) == null || reference.not()) return
        val next =
            viewports.values.firstOrNull()?.let { forViewport(it.contentBounds, it.viewportSize, it.fit) }
                ?: PanZoomMetrics(center = currentMetrics.center, zoom = currentMetrics.zoom)
        publish(next, origin = null)
    }

    private fun withCenter(
        metrics: PanZoomMetrics,
        center: DoubleOffset,
    ): PanZoomMetrics =
        if (metrics.geometryKnown) {
            buildMetrics(center, metrics.zoom, metrics.contentBounds, metrics.viewportSize, metrics.fit)
        } else {
            metrics.copy(center = center)
        }

    private fun withZoom(
        metrics: PanZoomMetrics,
        zoom: Double,
        anchor: DoubleOffset?,
    ): PanZoomMetrics {
        if (metrics.geometryKnown.not()) return metrics.copy(zoom = zoom)
        if (zoom == metrics.zoom) return metrics
        val anchoredCenter =
            if (anchor == null) {
                metrics.center
            } else {
                val anchorContent = localToContent(anchor, metrics)
                val nextScale = resolveScale(metrics.contentBounds, metrics.viewportSize, metrics.fit, zoom)
                if (nextScale == metrics.scale) return metrics.copy(zoom = zoom)
                val localCenter = viewportCenter(metrics.viewportSize)
                DoubleOffset(
                    (anchorContent.x - (anchor.x - localCenter.x) / nextScale).saturated(),
                    (anchorContent.y - (anchor.y - localCenter.y) / nextScale).saturated(),
                )
            }
        return buildMetrics(anchoredCenter, zoom, metrics.contentBounds, metrics.viewportSize, metrics.fit)
    }

    private fun buildMetrics(
        center: DoubleOffset,
        zoom: Double,
        contentBounds: LongRect,
        viewportSize: IntSize,
        fit: PanZoomFit,
    ): PanZoomMetrics {
        val scale = resolveScale(contentBounds, viewportSize, fit, zoom)
        return PanZoomMetrics(
            center = clampCenter(center, contentBounds, viewportSize, scale),
            zoom = zoom,
            scale = scale,
            viewportSize = viewportSize,
            contentBounds = contentBounds,
            fit = fit,
            geometryKnown = true,
        )
    }

    private fun publish(
        next: PanZoomMetrics,
        origin: Any?,
    ) {
        if (next == currentMetrics) return
        currentMetrics = next
        observers.publish(next, origin)
    }

    private fun checkOwner() {
        check(currentOwner() == owner) { "Pan-and-zoom state requires its execution owner." }
    }

    private companion object {
        fun buildAxisCenter(
            requested: Double,
            minimum: Long,
            maximum: Long,
            viewportExtent: Int,
            scale: Double,
        ): Double {
            val minimumDouble = minimum.toDouble()
            val maximumDouble = maximum.toDouble()
            val contentExtent = maximumDouble - minimumDouble
            val visibleExtent = viewportExtent.toDouble() / scale
            if (contentExtent <= visibleExtent) {
                return checkNotNull(exactDoubleMidpointOrNull(minimum, maximum)) {
                    "Validated pan-and-zoom bounds must retain an exact axis midpoint."
                }
            }
            val halfVisible = visibleExtent / 2.0
            val first = minimumDouble + halfVisible
            val last = maximumDouble - halfVisible
            return if (last < first) checkNotNull(exactDoubleMidpointOrNull(minimum, maximum)) else requested.coerceIn(first, last)
        }

        fun clampCenter(
            requested: DoubleOffset,
            bounds: LongRect,
            viewportSize: IntSize,
            scale: Double,
        ): DoubleOffset =
            DoubleOffset(
                buildAxisCenter(requested.x, bounds.left, bounds.right, viewportSize.width, scale),
                buildAxisCenter(requested.y, bounds.top, bounds.bottom, viewportSize.height, scale),
            )

        fun contentCenter(bounds: LongRect): DoubleOffset = checkNotNull(bounds.exactDoubleCenterOrNull()) { "Validated pan-and-zoom bounds must retain an exact double-coordinate midpoint." }

        fun localToContent(
            position: DoubleOffset,
            metrics: PanZoomMetrics,
        ): DoubleOffset {
            val localCenter = viewportCenter(metrics.viewportSize)
            return DoubleOffset(
                (metrics.center.x + (position.x - localCenter.x) / metrics.scale).saturated(),
                (metrics.center.y + (position.y - localCenter.y) / metrics.scale).saturated(),
            )
        }

        fun resolveScale(
            bounds: LongRect,
            viewportSize: IntSize,
            fit: PanZoomFit,
            zoom: Double,
        ): Double {
            val horizontal = viewportSize.width.toDouble() / bounds.width.toDouble()
            val vertical = viewportSize.height.toDouble() / bounds.height.toDouble()
            val base =
                when (fit) {
                    PanZoomFit.Contain -> minOf(horizontal, vertical)
                    PanZoomFit.Cover -> maxOf(horizontal, vertical)
                }
            return (base * zoom).coerceIn(Double.MIN_VALUE, Double.MAX_VALUE)
        }

        fun Double.saturated(): Double = coerceIn(-Double.MAX_VALUE, Double.MAX_VALUE)

        fun validateDoubleBounds(bounds: LongRect) {
            require(bounds.hasExactlyRepresentableDoubleEdges() && bounds.exactDoubleCenterOrNull() != null) {
                "Pan-and-zoom content-bound edges and midpoint must be exactly representable in the double coordinate space."
            }
        }

        fun viewportCenter(size: IntSize): DoubleOffset = DoubleOffset(size.width / 2.0, size.height / 2.0)
    }
}
