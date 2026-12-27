package dev.s7a.strata.runtime.web

import dev.s7a.strata.component.PlayerHead
import dev.s7a.strata.component.PlayerHeadScale
import dev.s7a.strata.component.PlayerSkinSource
import dev.s7a.strata.component.Row
import dev.s7a.strata.component.Spacer
import dev.s7a.strata.component.Stack
import dev.s7a.strata.component.Text
import dev.s7a.strata.geometry.IntSize
import dev.s7a.strata.modifier.Modifier
import dev.s7a.strata.modifier.background
import dev.s7a.strata.modifier.semantics
import dev.s7a.strata.modifier.size
import dev.s7a.strata.render.ArgbColor
import dev.s7a.strata.render.createDrawImage
import dev.s7a.strata.semantics.Semantics
import dev.s7a.strata.state.StateRevision
import dev.s7a.strata.state.StateSnapshot
import dev.s7a.strata.state.StateSource
import dev.s7a.strata.state.StateSubscription
import dev.s7a.strata.text.UiText
import dev.s7a.strata.ui.UiDefinition
import kotlinx.browser.document
import org.w3c.dom.HTMLElement
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

/**
 * Verifies asynchronous skin cutoff, fallback transitions and terminal source release.
 */
internal class WebSkinSourceTest {
    @Test
    fun sourceUpdatesCommitAtFramesAndCloseReleasesTheSubscription() {
        val source = Source()
        val root = document.createElement("div") as HTMLElement
        val host =
            mountWeb(
                UiDefinition {
                    Stack {
                        PlayerHead(
                            PlayerSkinSource.Name("example"),
                            PlayerHeadScale(1),
                            loadingContent = { Text("Loading") },
                            failureContent = { Text("Failed") },
                        )
                    }
                },
                root,
                IntSize(100, 50),
                WebUiResources(skins = { source }),
            )
        assertEquals("Loading", root.textContent)
        val skin = createDrawImage(IntSize(64, 64), IntArray(4096) { 0xff112233.toInt() })
        source.publish(WebPlayerSkin.Ready(skin))
        assertEquals("Loading", root.textContent)
        host.render(IntSize(100, 50))
        assertEquals(2, root.querySelectorAll("canvas").length)
        source.publish(WebPlayerSkin.Ready(createDrawImage(IntSize.Zero, intArrayOf())))
        host.render(IntSize(100, 50))
        assertEquals("Failed", root.textContent)
        source.publish(WebPlayerSkin.Ready(skin))
        host.render(IntSize(100, 50))
        assertEquals(2, root.querySelectorAll("canvas").length)
        source.publish(WebPlayerSkin.Failed)
        host.render(IntSize(100, 50))
        assertEquals("Failed", root.textContent)
        host.close()
        assertEquals(0, source.subscribers)
        assertFalse(root.hasChildNodes())
    }

    @Test
    fun anAccessibleNameStaysOnTheHeadWhenAnotherElementPaintsFirst() {
        val source = Source()
        val root = document.createElement("div") as HTMLElement
        val size = IntSize(64, 16)
        val screen =
            UiDefinition {
                Row(spacing = 8) {
                    PlayerHead(
                        PlayerSkinSource.Name("example"),
                        PlayerHeadScale(2),
                        modifier = Modifier.semantics(Semantics(label = UiText.Literal("Guest"))),
                    )
                    Spacer(Modifier.size(40, 16).background(ArgbColor(0xff223344.toInt())))
                }
            }

        fun assertHeadBounds() {
            val label = root.querySelector("[aria-label='Guest']") as HTMLElement
            assertEquals("0px", label.style.left)
            assertEquals("16px", label.style.width)
            assertEquals("16px", label.style.height)
        }
        mountWeb(screen, root, size, WebUiResources(skins = { source })).use { host ->
            assertHeadBounds()
            val skin = createDrawImage(IntSize(64, 64), IntArray(4096) { 0xff112233.toInt() })
            source.publish(WebPlayerSkin.Ready(skin))
            host.render(size)
            assertHeadBounds()
            source.publish(WebPlayerSkin.Failed)
            host.render(size)
            assertHeadBounds()
        }
        assertEquals(0, source.subscribers)
    }

    @Test
    fun missingSkinResolverShowsTheFailureSlot() {
        val root = document.createElement("div") as HTMLElement
        val host =
            mountWeb(
                UiDefinition {
                    PlayerHead(PlayerSkinSource.CurrentPlayer, PlayerHeadScale(1), failureContent = { Text("Unavailable") })
                },
                root,
                IntSize(50, 50),
            )
        assertEquals("Unavailable", root.textContent)
        host.close()
    }

    private class Source : StateSource<WebPlayerSkin> {
        private val observers = LinkedHashSet<(StateSnapshot<WebPlayerSkin>) -> Unit>()
        private var current = StateSnapshot<WebPlayerSkin>(StateRevision(0), WebPlayerSkin.Loading)
        val subscribers: Int get() = observers.size

        override fun subscribe(observer: (StateSnapshot<WebPlayerSkin>) -> Unit): StateSubscription<WebPlayerSkin> {
            observers.add(observer)
            return StateSubscription(current) { observers.remove(observer) }
        }

        fun publish(value: WebPlayerSkin) {
            current = StateSnapshot(StateRevision(current.revision.value + 1), value)
            observers.toList().forEach { it(current) }
        }
    }
}
