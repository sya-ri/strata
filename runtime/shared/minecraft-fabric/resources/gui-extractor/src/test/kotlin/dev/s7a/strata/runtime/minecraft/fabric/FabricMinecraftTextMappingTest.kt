package dev.s7a.strata.runtime.minecraft.fabric

import dev.s7a.strata.resource.ResourceId
import dev.s7a.strata.text.PlatformText
import dev.s7a.strata.text.TranslationFallback
import dev.s7a.strata.text.UiText
import dev.s7a.strata.text.UiTextArgument
import dev.s7a.strata.text.withFont
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.FontDescription
import net.minecraft.network.chat.contents.TranslatableContents
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

/**
 * Verifies context-free conversion from every common text variant into the supported component model.
 */
internal class FabricMinecraftTextMappingTest {
    @Test
    fun mapsResourceFontsWithoutResolvingOrLosingUnicodeContent() {
        val font = ResourceId("example", "ui/body")
        val nestedFont = ResourceId("example", "ui/icons")
        val text = UiText.concat(UiText.Literal("日本🙂").withFont(nestedFont), UiText.Literal("한국어")).withFont(font)
        val mapped = mapMinecraftText(text)
        assertEquals("日本🙂한국어", mapped.string)
        assertEquals(FontDescription.Resource(minecraftResourceLocation(font.namespace, font.path)), mapped.style.font)
        assertEquals(
            FontDescription.Resource(minecraftResourceLocation(nestedFont.namespace, nestedFont.path)),
            mapped.siblings[0].style.font,
        )
        val nested = mapMinecraftText(UiText.WithFont(UiText.WithFont(UiText.Literal("A"), nestedFont), font))
        assertEquals(
            FontDescription.Resource(minecraftResourceLocation(nestedFont.namespace, nestedFont.path)),
            nested.style.font,
        )
    }

    @Test
    fun mapsLiteralConcatenatedAndTranslatedFallbackValues() {
        assertEquals("literal", mapMinecraftText(UiText.Literal("literal")).string)

        val concatenated = mapMinecraftText(UiText.Concatenated(UiText.Literal("first"), UiText.Literal("second")))
        assertEquals("firstsecond", concatenated.string)
        assertEquals(listOf("first", "second"), concatenated.siblings.map(Component::getString))

        val useKey = mapMinecraftText(UiText.Translated("strata.key"))
        val useKeyContents = useKey.contents as TranslatableContents
        assertEquals("strata.key", useKeyContents.key)
        assertNull(useKeyContents.fallback)

        val literalFallback =
            mapMinecraftText(
                UiText.Translated(
                    "strata.fallback",
                    fallback = TranslationFallback.Literal("fallback"),
                ),
            ).contents as TranslatableContents
        assertEquals("fallback", literalFallback.fallback)
    }

    @Test
    fun mapsEveryTypedTranslationArgumentWithoutStringifyingIt() {
        val mapped =
            mapMinecraftText(
                UiText.Translated(
                    key = "strata.arguments",
                    arguments =
                        listOf(
                            UiTextArgument.Text(UiText.Literal("nested")),
                            UiTextArgument.StringValue("string"),
                            UiTextArgument.IntValue(3),
                            UiTextArgument.LongValue(4L),
                            UiTextArgument.FloatValue(5.5f),
                            UiTextArgument.DoubleValue(6.5),
                            UiTextArgument.BooleanValue(true),
                        ),
                ),
            ).contents as TranslatableContents

        val arguments = mapped.args
        assertEquals("nested", (arguments[0] as Component).string)
        assertEquals("string", arguments[1])
        assertEquals(3, arguments[2])
        assertEquals(4L, arguments[3])
        assertEquals(5.5f, arguments[4])
        assertEquals(6.5, arguments[5])
        assertEquals(true, arguments[6])
    }

    @Test
    fun substitutesOpaqueLeavesAndBoundsTheNativeTranslationGraph() {
        val opaque = UiText.Platform(TestPlatformText("value"))
        assertEquals("A\uFFFD", mapMinecraftText(UiText.concat(UiText.Literal("A"), opaque)).string)
        var deep: UiText = UiText.Literal("leaf")
        repeat(4096) { deep = UiText.Translated("key", listOf(UiTextArgument.Text(deep))) }
        assertEquals("\uFFFD", mapMinecraftText(deep).string)
        var repeated: UiText = UiText.Literal("leaf")
        repeat(30) { repeated = UiText.Concatenated(repeated, repeated) }
        assertEquals("\uFFFD", mapMinecraftText(repeated).string)
    }

    @Test
    fun resolvesFallbackArgumentsForTheComponentRenderer() {
        val text = UiText.Translated("strata.missing", listOf(UiTextArgument.IntValue(42)), "Count %s")
        assertEquals("Count 42", mapMinecraftText(text).getString(80))
    }

    private data class TestPlatformText(
        val value: String,
    ) : PlatformText
}
