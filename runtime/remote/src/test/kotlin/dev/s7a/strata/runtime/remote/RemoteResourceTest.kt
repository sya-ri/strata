package dev.s7a.strata.runtime.remote

import dev.s7a.strata.component.ImageSource
import dev.s7a.strata.geometry.IntSize
import dev.s7a.strata.projection.ProjectionValue
import dev.s7a.strata.render.createDrawImage
import dev.s7a.strata.resource.ResourceId
import dev.s7a.strata.text.UiText
import dev.s7a.strata.text.UiTextArgument
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test

/**
 * Portable text and image schemas preserve client resource resolution and reject oversized allocation requests.
 */
internal class RemoteResourceTest {
    @Test
    fun preservesNestedTranslationArgumentsFallbackAndFonts() {
        val text =
            UiText.WithFont(
                UiText.concat(
                    UiText.Literal("Hello "),
                    UiText.Translated("example.count", listOf(UiTextArgument.IntValue(4), UiTextArgument.Text(UiText.Literal("world"))), "%s %s"),
                ),
                ResourceId("example", "font"),
            )
        val wire = RemoteValueCodec()
        assertEquals(text, RemoteTextCodec.decode(wire.decode(wire.encode(RemoteTextCodec.encode(text)))))
    }

    @Test
    fun nonFiniteArgumentsTravelAsReadableTextAndFiniteArgumentsKeepTheirTypes() {
        val arguments =
            listOf(
                UiTextArgument.FloatValue(Float.NaN),
                UiTextArgument.DoubleValue(Double.POSITIVE_INFINITY),
                UiTextArgument.FloatValue(Float.NEGATIVE_INFINITY),
                UiTextArgument.DoubleValue(Double.MAX_VALUE),
                UiTextArgument.FloatValue(-0f),
            )
        val text = UiText.Translated("test.values", arguments)
        val codec = RemoteValueCodec()
        val result = RemoteTextCodec.decode(codec.decode(codec.encode(RemoteTextCodec.encode(text)))) as UiText.Translated
        assertEquals(
            listOf(
                UiTextArgument.StringValue("NaN"),
                UiTextArgument.StringValue("Infinity"),
                UiTextArgument.StringValue("-Infinity"),
            ) + arguments.takeLast(2),
            result.arguments,
        )
    }

    @Test
    fun deepConcatenationsAndOverriddenFontsFlattenInSourceOrder() {
        val first = UiText.Literal("a")
        val last = UiText.Literal("z")
        val inner = ResourceId("test", "inner")
        val outer = ResourceId("test", "outer")
        var text: UiText = UiText.WithFont(last, inner)
        repeat(4_096) { text = UiText.Concatenated(UiText.WithFont(text, outer)) }
        var wrapped = UiText.Concatenated(first, text)
        repeat(1_024) { wrapped = UiText.Concatenated(wrapped, last) }
        val wire = RemoteValueCodec()
        val encoded = checkNotNull(RemoteTextCodec.encodeOrNull(wrapped))
        val result = RemoteTextCodec.decode(wire.decode(wire.encode(encoded))) as UiText.Concatenated
        assertEquals(listOf(first, UiText.WithFont(last, inner)) + List(1_024) { last }, result.parts)
    }

    @Test
    fun standalonePreflightRetainsDepthWorkAndUtf8Limits() {
        var text: UiText = UiText.Literal("Nested")
        repeat(65) { text = UiText.Translated("test.nested", listOf(UiTextArgument.Text(text))) }
        assertNull(RemoteTextCodec.encodeOrNull(text))
        val failure = assertThrows(RemoteProtocolException::class.java) { RemoteTextCodec.encode(text) }
        assertEquals(RemoteFailure.ResourceLimit, failure.reason)
        val short = UiText.Concatenated(UiText.Literal("a"), UiText.Literal("b"))
        assertNull(RemoteTextCodec.encodeOrNull(short, RemoteLimits(valueDepth = 2)))
        assertNull(RemoteTextCodec.encodeOrNull(short, RemoteLimits(valueEntries = 2)))
        assertNull(RemoteTextCodec.encodeOrNull(UiText.Literal(0xD800.toChar().toString())))
        assertEquals(short, RemoteTextCodec.decode(checkNotNull(RemoteTextCodec.encodeOrNull(short))))
    }

    @Test
    fun imagesPreservePixelsAndResourceReferences() {
        val codec = RemoteImageCodec(16)
        val pixels = ImageSource.Pixels(createDrawImage(IntSize(2, 2), intArrayOf(0, -1, 0x7F00FF00, -65536)))
        assertEquals(pixels, codec.decode(codec.encode(pixels)))
        val resource = ImageSource.Resource(ResourceId("example", "textures/widget.png"))
        assertEquals(resource, codec.decode(codec.encode(resource)))
        assertThrows(IllegalArgumentException::class.java) { RemoteImageCodec(4).encode(pixels) }
    }

    @Test
    fun rejectsOverflowingImageDimensionsBeforeAllocatingPixels() {
        val record =
            ProjectionValue.Sequence(
                listOf(ProjectionValue.Integer(1), ProjectionValue.Integer(Int.MAX_VALUE.toLong()), ProjectionValue.Integer(Int.MAX_VALUE.toLong()), ProjectionValue.Bytes(byteArrayOf())),
            )
        assertThrows(IllegalArgumentException::class.java) { RemoteImageCodec().decode(record) }
    }
}
