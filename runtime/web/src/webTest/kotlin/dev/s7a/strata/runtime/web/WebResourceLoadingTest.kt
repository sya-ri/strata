package dev.s7a.strata.runtime.web

import dev.s7a.strata.geometry.IntSize
import dev.s7a.strata.render.createDrawImage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.async
import kotlinx.coroutines.promise
import kotlin.js.JsAny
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
    fun unreadableAndOversizedImagesStayOutsideTheResourceSnapshot(): Promise<JsAny?> =
        MainScope().promise {
            val expected = 0xff12a4fe.toInt()
            val url = WebImageRasterizer.dataUrl(createDrawImage(IntSize(2, 1), intArrayOf(expected, 0)))
            assertNull(loadWebImageOrNull(""))
            assertNull(loadWebImageOrNull("data:image/png;base64,AA=="))
            assertNull(loadWebImageOrNull(url, maxPixels = 1))
            val decoded = checkNotNull(loadWebImageOrNull(url, maxPixels = 2))
            assertEquals(IntSize(2, 1), decoded.size)
            assertEquals(expected, decoded.argbAt(0, 0))
            assertEquals(0, decoded.argbAt(1, 0))
            assertFailsWith<IllegalArgumentException> { loadWebImage(url, maxPixels = 1) }
            null
        }

    @Test
    fun imageRoundTripPreservesRowsAndTranslucentChannels(): Promise<JsAny?> =
        MainScope().promise {
            val image = createDrawImage(IntSize(2, 2), intArrayOf(0x80ff00ff.toInt(), 0xff13579b.toInt(), 0x7f00ff00, 0x010000ff))
            val decoded = loadWebImage(WebImageRasterizer.dataUrl(image), maxPixels = 4)
            assertEquals(image, decoded)
            null
        }

    @Test
    fun invalidFontsDoNotInstallAFace(): Promise<JsAny?> =
        MainScope().promise {
            val before = fontCount()
            assertNull(WebFont.loadOrNull("unsafe family", "test.ttf"))
            assertNull(WebFont.loadOrNull("InvalidFont", "data:font/ttf;base64,AA=="))
            assertEquals(before, fontCount())
            null
        }

    @Test
    fun cancellationStillReachesTheCaller(): Promise<JsAny?> =
        MainScope().promise {
            val request =
                async(start = CoroutineStart.UNDISPATCHED) {
                    loadWebImageOrNull("data:image/png;base64,AA==")
                }
            request.cancel()
            assertFailsWith<CancellationException> { request.await() }
            val failure = CancellationException("cancelled read")
            assertSame(failure, assertFailsWith<CancellationException> { readWebResourceOrNull<Unit> { throw failure } })
            null
        }
}

private fun fontCount(): Int = js("document.fonts.size")
