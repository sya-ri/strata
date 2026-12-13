package dev.s7a.strata.runtime.web

import dev.s7a.strata.geometry.IntSize
import kotlinx.browser.document
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.async
import kotlinx.coroutines.promise
import org.w3c.dom.HTMLCanvasElement
import kotlin.js.Promise
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertSame

/**
 * Verifies optional browser resource failures, successful retries and cancellation.
 */
internal class WebResourceLoadingTest {
    @Test
    fun unreadableAndOversizedImagesStayOutsideTheResourceSnapshot(): Promise<Unit> =
        MainScope().promise {
            val canvas = document.createElement("canvas") as HTMLCanvasElement
            canvas.width = 2
            canvas.height = 1
            val url = canvas.toDataURL()
            assertNull(loadWebImageOrNull(""))
            assertNull(loadWebImageOrNull("data:image/png;base64,AA=="))
            assertNull(loadWebImageOrNull(url, maxPixels = 1))
            assertEquals(IntSize(2, 1), loadWebImageOrNull(url, maxPixels = 2)?.size)
            assertFailsWith<IllegalArgumentException> { loadWebImage(url, maxPixels = 1) }
        }

    @Test
    fun invalidFontsDoNotInstallAFace(): Promise<Unit> =
        MainScope().promise {
            val before = document.asDynamic().fonts.size as Int
            assertNull(WebFont.loadOrNull("unsafe family", "test.ttf"))
            assertNull(WebFont.loadOrNull("InvalidFont", "data:font/ttf;base64,AA=="))
            assertEquals(before, document.asDynamic().fonts.size as Int)
        }

    @Test
    fun cancellationStillReachesTheCaller(): Promise<Unit> =
        MainScope().promise {
            val request =
                async(start = CoroutineStart.UNDISPATCHED) {
                    loadWebImageOrNull("data:image/png;base64,AA==")
                }
            request.cancel()
            assertFailsWith<CancellationException> { request.await() }
            val failure = CancellationException("cancelled read")
            assertSame(failure, assertFailsWith<CancellationException> { readWebResourceOrNull<Unit> { throw failure } })
        }
}
