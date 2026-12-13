package dev.s7a.strata.integration.web

import dev.s7a.strata.geometry.IntSize
import dev.s7a.strata.performance.PerformanceCoverage
import dev.s7a.strata.performance.PerformanceHost
import dev.s7a.strata.performance.PerformancePhase
import dev.s7a.strata.performance.PerformanceScenario
import dev.s7a.strata.quality.benchmark.ComponentWorkload
import dev.s7a.strata.runtime.web.WebTheme
import dev.s7a.strata.runtime.web.mountWeb
import kotlinx.browser.document
import org.w3c.dom.HTMLElement
import kotlin.js.json

/**
 * Exhaustive Web admission of the same compiled standard declarations used by portable and native verification.
 * Every canonical declaration must mount and release successfully on both themes.
 */
internal object WebComponentPerformanceContract {
    val viewport: IntSize = IntSize(320, 240)
    val phases: Set<PerformancePhase> = setOf(PerformancePhase.Initial, PerformancePhase.Idle, PerformancePhase.Resize, PerformancePhase.Release)

    /**
     * Produces build-time fixture data directly from the exhaustive compiled inventory.
     */
    fun inventory(): String =
        JSON.stringify(
            json(
                "supported" to ComponentWorkload.entries.map { it.name }.toTypedArray(),
                "unavailable" to emptyArray<String>(),
                "phases" to phases.map { it.name }.toTypedArray(),
            ),
        )

    /**
     * Verifies every declaration against the actual themed host before performance sampling.
     */
    fun verify(theme: WebTheme) {
        val supported = ComponentWorkload.entries
        val features = supported.map { it.name }.toSet()
        PerformanceCoverage(
            features.associateWith { setOf(PerformanceHost.Web) },
            supported.map { PerformanceScenario(it.name, setOf(it.name), setOf(PerformanceHost.Web), phases, "standard-component-definitions-v1") },
            features.associateWith { phases },
        ).verify()
        for (component in supported) {
            val root = document.createElement("div") as HTMLElement
            checkNotNull(document.body).appendChild(root)
            try {
                mountWeb(component.uiDefinition(), root, viewport, theme).use { host ->
                    host.render(IntSize(160, 120))
                }
                check(root.hasChildNodes().not()) { "Web component did not release its DOM: $component" }
            } finally {
                root.parentNode?.removeChild(root)
            }
        }
    }
}
