package dev.s7a.strata.runtime.web

import dev.s7a.strata.geometry.Constraints
import dev.s7a.strata.geometry.IntSize
import dev.s7a.strata.runtime.FrameTime
import dev.s7a.strata.runtime.spi.RuntimeUiController
import dev.s7a.strata.runtime.spi.RuntimeUiFrame
import dev.s7a.strata.runtime.spi.RuntimeUiSession
import dev.s7a.strata.runtime.spi.createRuntimeUiSession
import dev.s7a.strata.screen.ScreenDefinition
import dev.s7a.strata.spi.ComponentRuntimeBridge
import dev.s7a.strata.spi.InternalStrataRuntimeApi
import dev.s7a.strata.ui.UiDefinition
import dev.s7a.strata.ui.UiInteractionMode
import dev.s7a.strata.ui.UiPresentation
import dev.s7a.strata.ui.UiRejection
import dev.s7a.strata.ui.UiSession
import kotlinx.browser.window
import org.w3c.dom.HTMLElement

// Track live mounts on this browser agent without adding a DOM attribute or retaining the root here.
private val mountedRoots = pageMountedRoots()

private fun HTMLElement.isMounted(): Boolean = mountedRoots.has(this)

private fun HTMLElement.checkAvailable() {
    check(isMounted().not()) { "A Web host already owns this root." }
}

/**
 * Owns one browser-agent retained session and the contents of a caller-owned DOM root.
 * The host polls frames through requestAnimationFrame; unchanged frames reuse the current DOM without rebuilding it.
 * Closing cancels the animation request, removes listeners and owned children, and releases application content through core cleanup.
 * The caller owns the root itself and must not independently mutate its children while mounted.
 */
@OptIn(InternalStrataRuntimeApi::class)
public class WebUiHost internal constructor(
    private val root: HTMLElement,
    private val session: RuntimeUiSession,
    private var viewport: IntSize,
    private val controls: RuntimeUiController,
    theme: WebTheme = WebTheme.Native,
    runtime: WebComponentRuntime = WebComponentRuntime(theme),
) : AutoCloseable {
    /**
     * Stable event receiver; unsupported game presentation/input controls return an explicit rejection.
     */
    public val uiSession: UiSession get() = controls

    private val renderer = WebDomRenderer(root, theme, runtime.resources)
    private val textMeasurer = runtime.textMeasurer
    private var lastFrame: RuntimeUiFrame? = null
    private var request: Int? = null
    private var closed = false
    private var rendering = false
    private var pixelRatio = window.devicePixelRatio
    private var connected = root.isConnected
    private val events =
        WebInputEvents(root, session, runtime) { action ->
            if (rendering.not() && closed.not()) {
                guarded {
                    action()
                    render(viewport)
                }
            }
        }

    /**
     * Attaches and paints the initial frame before accepting native events or scheduling later frames.
     * A failure closes the partially mounted host and preserves the initial failure.
     */
    internal fun start() {
        guarded {
            prepare()
            events.start()
            schedule()
        }
    }

    /**
     * Produces the initial DOM without native listeners or animation requests, for deterministic build rendering.
     */
    internal fun prepare() {
        guarded {
            session.attach()
            render(viewport)
            controls.start()
        }
    }

    /**
     * Applies pending state changes synchronously at the supplied non-negative logical viewport.
     * The next animation frame continues using this viewport; failures propagate with core cleanup semantics.
     */
    public fun render(viewport: IntSize) {
        check(closed.not()) { "The web host is closed." }
        this.viewport = viewport
        guarded {
            val frame = session.frame(Constraints.fixed(viewport.width, viewport.height), FrameTime((window.performance.now() * 1_000_000.0).toLong()))
            if (frame !== lastFrame || pixelRatio != window.devicePixelRatio || connected != root.isConnected) {
                connected = root.isConnected
                pixelRatio = window.devicePixelRatio
                rendering = true
                try {
                    renderer.render(frame)
                    events.synchronizeEditors()
                } finally {
                    rendering = false
                }
                lastFrame = frame
            }
        }
    }

    /**
     * Requests terminal close, releasing resources after any current host operation completes.
     */
    override fun close() {
        controls.close()
    }

    /**
     * Releases host ownership after the controller's current transaction has completed.
     */
    internal fun closeResources() {
        if (closed) return
        closed = true
        val animation = request
        request = null
        lastFrame = null
        var primary: Throwable? = null

        fun release(action: () -> Unit) {
            runCatching(action).exceptionOrNull()?.let { failure ->
                val previous = primary
                if (previous == null) {
                    primary = failure
                } else if (previous !== failure) {
                    previous.addSuppressed(failure)
                }
            }
        }
        release { animation?.let(window::cancelAnimationFrame) }
        release(events::close)
        release(session::close)
        release(renderer::close)
        release(textMeasurer::close)
        mountedRoots.delete(root)
        primary?.let { throw it }
    }

    private fun <T> guarded(action: () -> T): T =
        runCatching { controls.transaction(action) }.getOrElse { failure ->
            runCatching { close() }.exceptionOrNull()?.let { cleanup -> if (cleanup !== failure) failure.addSuppressed(cleanup) }
            throw failure
        }

    private fun schedule() {
        if (closed) return
        request =
            window.requestAnimationFrame {
                request = null
                if (closed.not()) {
                    render(viewport)
                    schedule()
                }
            }
    }
}

/**
 * Transfers one screen definition into an independently owned browser host and immediately renders its initial DOM.
 * Runs synchronously on the browser agent and requires exclusive ownership of the root's children until host close.
 * The returned host retains application content through the shared core session, allowing ordinary Kotlin conditionals to reevaluate.
 * Existing generated children are validated and reused; mismatched initial content fails before modifying that HTML.
 * Build and browser must create independent definitions from the same deterministic initial values.
 * @param definition available one-shot screen definition created on this agent.
 * @param root caller-owned DOM container.
 * @param viewport non-negative initial logical viewport.
 * @return mounted host owning its session, DOM children, listeners, and animation request.
 * @throws Throwable on transfer, content, layout, or rendering failure; partially mounted resources are released.
 */
public fun mountWeb(
    definition: UiDefinition,
    root: HTMLElement,
    viewport: IntSize,
): WebUiHost = createWebHost(definition, root, viewport).also(WebUiHost::start)

/**
 * Mounts a themed screen using the ownership and failure contract of [mountWeb].
 * The theme must match initial build rendering; mismatches fail before changing existing HTML.
 */
public fun mountWeb(
    definition: UiDefinition,
    root: HTMLElement,
    viewport: IntSize,
    theme: WebTheme,
): WebUiHost = createWebHost(definition, root, viewport, theme).also(WebUiHost::start)

/**
 * Transfers a definition to an unstarted host whose caller must prepare or start it and eventually close it.
 */
@OptIn(InternalStrataRuntimeApi::class)
internal fun createWebHost(
    definition: UiDefinition,
    root: HTMLElement,
    viewport: IntSize,
    theme: WebTheme = WebTheme.Native,
    resources: WebUiResources = WebUiResources(),
): WebUiHost {
    require(definition.presentation == UiPresentation.Screen) {
        "The Web runtime supports Screen presentation."
    }
    root.checkAvailable()
    val runtime = WebComponentRuntime(theme, resources)
    val transferred = definition.transfer()
    var host: WebUiHost? = null
    lateinit var controls: RuntimeUiController
    controls =
        RuntimeUiController(UiPresentation.Screen, definition.inputPolicy, apply = { request ->
            if (request.presentation != UiPresentation.Screen || request.interactionMode != UiInteractionMode.Cursor) {
                controls.rejected(request.sequence, UiRejection.Unsupported)
            } else {
                controls.applied(request.sequence)
            }
        }, close = { host?.closeResources() })
    val session = createRuntimeUiSession(controls) { ComponentRuntimeBridge.evaluate(runtime, transferred.content) }
    return WebUiHost(root, session, viewport, controls, theme, runtime).also {
        host = it
        mountedRoots.add(root)
    }
}

/**
 * Mounts one shared definition with a caller-prepared resource snapshot.
 * Fonts and skin sources remain caller-owned and must outlive this host.
 * Game input policies are preserved as metadata; the browser has no gameplay forwarding target.
 */
public fun mountWeb(
    definition: UiDefinition,
    root: HTMLElement,
    viewport: IntSize,
    resources: WebUiResources,
    theme: WebTheme = WebTheme.Native,
): WebUiHost = createWebHost(definition, root, viewport, theme, resources).also(WebUiHost::start)

/**
 * Attempts a browser mount when the presentation or preexisting HTML is selected dynamically.
 * A HUD or an already mounted root returns null without transferring [definition].
 * A markup mismatch consumes [definition], closes the attempted session and leaves the supplied children intact.
 * Use a fresh screen definition for a retry. Application, lifecycle, DOM and cleanup failures still propagate.
 */
public fun mountWebOrNull(
    definition: UiDefinition,
    root: HTMLElement,
    viewport: IntSize,
    resources: WebUiResources = WebUiResources(),
    theme: WebTheme = WebTheme.Native,
): WebUiHost? {
    if (definition.presentation != UiPresentation.Screen || root.isMounted()) return null
    return try {
        mountWeb(definition, root, viewport, resources, theme)
    } catch (mismatch: WebDomRenderer.HydrationMismatch) {
        if (mismatch.suppressedExceptions.isNotEmpty()) throw mismatch
        null
    }
}

/**
 * Compatibility overload retaining the same common UI session and browser ownership.
 */
@OptIn(InternalStrataRuntimeApi::class)
@Suppress("DEPRECATION")
public fun mountWeb(
    definition: ScreenDefinition,
    root: HTMLElement,
    viewport: IntSize,
): WebUiHost = mountWeb(definition, root, viewport, WebTheme.Native)

/**
 * Compatibility overload for mounting a themed screen.
 */
@OptIn(InternalStrataRuntimeApi::class)
@Suppress("DEPRECATION")
public fun mountWeb(
    definition: ScreenDefinition,
    root: HTMLElement,
    viewport: IntSize,
    theme: WebTheme,
): WebUiHost {
    root.checkAvailable()
    return mountWeb(definition.asUiDefinition(), root, viewport, theme)
}
