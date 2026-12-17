package dev.s7a.strata.render

import dev.s7a.strata.geometry.FloatRect
import dev.s7a.strata.geometry.IntOffset
import dev.s7a.strata.geometry.IntRect
import dev.s7a.strata.geometry.IntSize
import dev.s7a.strata.spi.InternalStrataRuntimeApi
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertNotSame
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import java.lang.reflect.InvocationHandler
import java.lang.reflect.Modifier
import java.lang.reflect.Proxy
import java.util.concurrent.Executors

/**
 * Verifies the immutable public image value and its intentionally narrow JVM surface.
 */
internal class DrawImageContractTest {
    @OptIn(InternalStrataRuntimeApi::class)
    @Test
    fun runtimeOwnedPixelsTransferWithoutCopyAndExtractionRemainsDetached() {
        val pixels = intArrayOf(0x00123456, 0x80405060.toInt(), -1, 0)
        val image = createOwnedDrawImage(IntSize(2, 2), pixels)
        val backing = image.javaClass.declaredFields.single { it.type == IntArray::class.java }
        assertTrue(backing.trySetAccessible())
        assertSame(pixels, backing.get(image))
        val publicImage = createDrawImage(IntSize(2, 2), pixels)
        assertEquals(publicImage, image)
        assertEquals(publicImage.hashCode(), image.hashCode())
        image.copyArgb().fill(0)
        assertEquals(publicImage, image)
        assertEquals(emptyImage(IntSize(0, 3)), createOwnedDrawImage(IntSize(0, 3), intArrayOf()))
        assertThrows<IllegalArgumentException> { createOwnedDrawImage(IntSize(2, 2), intArrayOf(1)) }
        assertThrows<ArithmeticException> { createOwnedDrawImage(IntSize(Int.MAX_VALUE, 2), intArrayOf()) }
    }

    @Test
    fun generatedPixelsAreOwnedValuesAndCallbacksAreSynchronousAndRowMajor() {
        val visits = ArrayList<IntOffset>()
        val generated =
            createDrawImage(IntSize(3, 2)) { x, y ->
                visits.add(IntOffset(x, y))
                0x80000000.toInt() or (y * 3 + x)
            }
        val expected = IntArray(6) { 0x80000000.toInt() or it }
        assertEquals((0 until 6).map { IntOffset(it % 3, it / 3) }, visits)
        val copied = createDrawImage(IntSize(3, 2), expected)
        assertEquals(copied, generated)
        assertEquals(copied.hashCode(), generated.hashCode())
        generated.copyArgb().fill(0)
        assertArrayEquals(expected, generated.copyArgb())
        assertEquals(6, visits.size)
        var calls = 0
        assertEquals(
            emptyImage(IntSize(0, Int.MAX_VALUE)),
            createDrawImage(IntSize(0, Int.MAX_VALUE)) { _, _ ->
                calls++
                0
            },
        )
        assertEquals(
            emptyImage(IntSize(0, 2)),
            createDrawImage(IntSize(0, 2)) { _, _ ->
                calls++
                0
            },
        )
        assertEquals(
            emptyImage(IntSize(2, 0)),
            createDrawImage(IntSize(2, 0)) { _, _ ->
                calls++
                0
            },
        )
        assertThrows<ArithmeticException> {
            createDrawImage(IntSize(Int.MAX_VALUE, 2)) { _, _ ->
                calls++
                0
            }
        }
        assertEquals(0, calls)
        val failure = IllegalStateException("pixel failure")
        assertEquals(
            failure,
            assertThrows<IllegalStateException> {
                createDrawImage(IntSize(3, 2)) { _, _ ->
                    calls++
                    throw failure
                }
            },
        )
        assertEquals(1, calls)
    }

    @Test
    fun olderPaintScopesRejectScopedClippingWithoutInvokingItsCallback() {
        val clipMethod = PaintScope::class.java.getDeclaredMethod("withClip", IntRect::class.java, Function0::class.java)
        assertTrue(clipMethod.isDefault)
        val scope =
            Proxy.newProxyInstance(
                PaintScope::class.java.classLoader,
                arrayOf(PaintScope::class.java),
            ) { proxy, method, arguments ->
                assertEquals(clipMethod, method)
                InvocationHandler.invokeDefault(proxy, method, *arguments.orEmpty())
            } as PaintScope
        var calls = 0
        val failure = assertThrows<UnsupportedOperationException> { scope.withClip(IntRect(0, 0, 1, 1)) { calls++ } }
        assertEquals("This paint scope does not support explicit clipping.", failure.message)
        assertEquals(0, calls)
    }

    @Test
    fun olderPaintScopesInheritAnExplicitUnsupportedSamplingDefault() {
        val sampledMethod =
            PaintScope::class.java.methods.single {
                FloatRect::class.java in it.parameterTypes &&
                    (SampledImageOrientation::class.java in it.parameterTypes).not() && Modifier.isStatic(it.modifiers).not()
            }
        assertTrue(sampledMethod.isDefault)
        val scope =
            Proxy.newProxyInstance(
                PaintScope::class.java.classLoader,
                arrayOf(PaintScope::class.java),
            ) { proxy, method, arguments ->
                assertEquals(sampledMethod, method)
                InvocationHandler.invokeDefault(proxy, method, *arguments.orEmpty())
            } as PaintScope
        val image = createDrawImage(IntSize(1, 1), intArrayOf(-1))
        val bounds = FloatRect(0f, 0f, 1f, 1f)
        val failure = assertThrows<UnsupportedOperationException> { scope.sampledImage(image, bounds, bounds) }
        assertEquals("This paint scope does not support sampled images.", failure.message)
    }

    @Test
    fun ordinarySamplingImplementationsInheritNormalOrientationDelegation() {
        val orientedMethod = PaintScope::class.java.methods.single { SampledImageOrientation::class.java in it.parameterTypes && Modifier.isStatic(it.modifiers).not() }
        assertTrue(orientedMethod.isDefault)
        var calls = 0
        val scope =
            Proxy.newProxyInstance(
                PaintScope::class.java.classLoader,
                arrayOf(PaintScope::class.java),
            ) { proxy, method, arguments ->
                if (method == orientedMethod) {
                    InvocationHandler.invokeDefault(proxy, method, *arguments.orEmpty())
                } else {
                    assertTrue(FloatRect::class.java in method.parameterTypes)
                    assertFalse(SampledImageOrientation::class.java in method.parameterTypes)
                    calls++
                    null
                }
            } as PaintScope
        val image = createDrawImage(IntSize(1, 1), intArrayOf(-1))
        val bounds = FloatRect(0f, 0f, 1f, 1f)
        scope.sampledImage(image, bounds, bounds, SampledImageOrientation.Normal)
        assertEquals(1, calls)
        SampledImageOrientation.entries.filter { it != SampledImageOrientation.Normal }.forEach { orientation ->
            assertThrows<UnsupportedOperationException> { scope.sampledImage(image, bounds, bounds, orientation) }
        }
        assertEquals(1, calls)
    }

    @Test
    fun fractionalRectanglesPreserveFiniteGeometryAndTranslation() {
        val rectangle = FloatRect(-0.25f, 1.5f, 2.75f, 3.25f)
        assertEquals(3f, rectangle.width)
        assertEquals(1.75f, rectangle.height)
        assertEquals(FloatRect(2.75f, -0.5f, 5.75f, 1.25f), rectangle + IntOffset(3, -2))
        assertEquals(FloatRect(-0.25f, 1.5f, 2.75f, 3.25f), rectangle)
        assertEquals(0f, FloatRect(1f, 2f, 1f, 2f).width)

        listOf(Float.NaN, Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY).forEach { invalid ->
            assertThrows<IllegalArgumentException> { FloatRect(invalid, 0f, 1f, 1f) }
            assertThrows<IllegalArgumentException> { FloatRect(0f, invalid, 1f, 1f) }
            assertThrows<IllegalArgumentException> { FloatRect(0f, 0f, invalid, 1f) }
            assertThrows<IllegalArgumentException> { FloatRect(0f, 0f, 1f, invalid) }
        }
        assertThrows<IllegalArgumentException> { FloatRect(1f, 0f, 0f, 1f) }
        assertThrows<IllegalArgumentException> { FloatRect(0f, 1f, 1f, 0f) }
        assertThrows<IllegalArgumentException> { FloatRect(-Float.MAX_VALUE, 0f, Float.MAX_VALUE, 1f) }
        assertThrows<IllegalArgumentException> { FloatRect(0f, -Float.MAX_VALUE, 1f, Float.MAX_VALUE) }
    }

    @Test
    fun zeroAndPositiveImagesValidateAndPreserveValueSemantics() {
        val empty = createDrawImage(IntSize(0, 4), intArrayOf())
        val emptyHeight = createDrawImage(IntSize(4, 0), intArrayOf())
        val emptyBoth = createDrawImage(IntSize(0, 0), intArrayOf())
        assertEquals(IntSize(0, 4), empty.size)
        assertEquals(IntSize(4, 0), emptyHeight.size)
        assertEquals(IntSize(0, 0), emptyBoth.size)
        assertArrayEquals(intArrayOf(), empty.copyArgb())

        val pixels = intArrayOf(0xFF010203.toInt(), 0x80405060.toInt())
        val first = createDrawImage(IntSize(2, 1), pixels)
        val second = createDrawImage(IntSize(2, 1), pixels.copyOf())
        val shapeDifferentPixels = first.copyArgb()
        pixels[0] = 0

        assertEquals(0xFF010203.toInt(), first.argbAt(0, 0))
        assertEquals(first, first)
        assertEquals(first, second)
        assertEquals(first.hashCode(), second.hashCode())
        assertNotEquals(first, createDrawImage(IntSize(1, 2), shapeDifferentPixels))
        assertNotEquals(first, createDrawImage(IntSize(2, 1), intArrayOf(0, 0)))
        // Invoke equals for null as well; a null-check optimization would skip the implementation.
        val isEqualTo = first::equals
        assertFalse(isEqualTo(null))
        assertFalse(isEqualTo("not an image"))
        val copy = first.copyArgb()
        assertNotSame(copy, first.copyArgb())
        copy[0] = 0
        assertEquals(0xFF010203.toInt(), first.argbAt(0, 0))
    }

    @Test
    fun areaAndCoordinateChecksAreExplicit() {
        assertThrows<IllegalArgumentException> {
            createDrawImage(IntSize(2, 2), intArrayOf(1, 2, 3))
        }
        assertThrows<ArithmeticException> {
            createDrawImage(IntSize(Int.MAX_VALUE, 2), intArrayOf())
        }
        val image = createDrawImage(IntSize(2, 2), IntArray(4))
        listOf(
            { image.argbAt(-1, 0) },
            { image.argbAt(2, 0) },
            { image.argbAt(0, -1) },
            { image.argbAt(0, 2) },
        ).forEach { read ->
            assertThrows<IllegalArgumentException> { val _ = read() }
        }
        listOf(emptyImage(IntSize(0, 4)), emptyImage(IntSize(4, 0)), emptyImage(IntSize(0, 0))).forEach { zero ->
            assertThrows<IllegalArgumentException> { zero.argbAt(0, 0) }
        }
    }

    @Test
    fun immutablePixelsRemainSafeAcrossConcurrentReadsAndCopies() {
        val image = createDrawImage(IntSize(2, 1), intArrayOf(0xFF010203.toInt(), 0xFF040506.toInt()))
        val executor = Executors.newFixedThreadPool(4)
        try {
            val futures =
                (0 until 4).map {
                    executor.submit {
                        repeat(100) {
                            assertEquals(0xFF010203.toInt(), image.argbAt(0, 0))
                            assertArrayEquals(intArrayOf(0xFF010203.toInt(), 0xFF040506.toInt()), image.copyArgb())
                        }
                    }
                }
            futures.forEach { future -> future.get() }
        } finally {
            executor.shutdownNow()
        }
    }

    @Test
    fun imageAndFactoryExposeOnlyTheDeclaredPublicSurface() {
        val imageType = DrawImage::class.java
        assertTrue(imageType.isSealed)
        assertTrue(imageType.isInterface)
        assertEquals(setOf("getSize", "argbAt", "copyArgb"), imageType.declaredMethods.map { method -> method.name }.toSet())
        assertTrue(imageType.declaredConstructors.isEmpty())
        assertTrue(imageType.declaredFields.isEmpty())
        assertTrue(imageType.declaredClasses.isEmpty())
        imageType.declaredMethods.forEach { method ->
            assertTrue(Modifier.isPublic(method.modifiers))
            assertTrue(Modifier.isAbstract(method.modifiers))
            assertFalse(method.isSynthetic)
        }
        val implementations = imageType.permittedSubclasses.toList()
        assertEquals(1, implementations.size)
        val implementation = implementations.single()
        assertFalse(Modifier.isPublic(implementation.modifiers))
        assertFalse(Modifier.isProtected(implementation.modifiers))
        val pixelFields = implementation.declaredFields.filter { field -> field.type == IntArray::class.java }
        assertEquals(1, pixelFields.size)
        assertTrue(Modifier.isPrivate(pixelFields.single().modifiers))
        val sizeFields = implementation.declaredFields.filter { field -> field.type == IntSize::class.java }
        assertEquals(1, sizeFields.size)
        assertTrue(Modifier.isPrivate(sizeFields.single().modifiers))

        val factoryName = "${imageType.packageName}.DrawImages"
        val factory = imageType.classLoader.loadClass(factoryName)
        val methods =
            factory.declaredMethods.filter { method ->
                Modifier.isPublic(method.modifiers) && method.isSynthetic.not()
            }
        assertEquals(4, methods.size)
        methods.forEach { method ->
            assertTrue(Modifier.isStatic(method.modifiers))
            assertEquals(DrawImage::class.java, method.returnType)
        }
        val limit = Int::class.javaPrimitiveType
        assertEquals(
            setOf(
                "createDrawImage" to listOf(IntSize::class.java, IntArray::class.java),
                "createDrawImage" to listOf(IntSize::class.java, Function2::class.java),
                "createDrawImageOrNull" to listOf(IntSize::class.java, IntArray::class.java, limit),
                "createDrawImageOrNull" to listOf(IntSize::class.java, limit, Function2::class.java),
            ),
            methods.map { it.name to it.parameterTypes.toList() }.toSet(),
        )
    }

    private fun emptyImage(size: IntSize): DrawImage = createDrawImage(size, intArrayOf())
}
