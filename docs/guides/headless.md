# Test a Strata UI on the JVM

Use a regular JVM test to check the pixels and accessibility information a layout produces.
For a screen that changes in response to input, keep a host open and compare the frames before and after the action.
Neither example needs a running Minecraft client, a window or a GPU.

## Choose the rendering boundary

| What you have | What to call | What you can check |
| --- | --- | --- |
| An immutable `Element` | [`renderHeadless`](#check-a-layout-at-two-times-scale) | A single image and logical semantics for a layout or custom primitive |
| A list of portable `DrawCommand` values | `rasterizeHeadless` | The image produced by an existing frame, including clipping and blending |
| A `UiDefinition` using `Button`, `Text` or other profile-backed controls | [`createMinecraftUiHost`](#press-a-button-and-check-the-next-frame) with a complete profile | Focus, actions, state changes and successive frames |

Keep the opt-in [runtime bridge](../../runtime/minecraft/src/main/kotlin/dev/s7a/strata/runtime/minecraft/MinecraftRuntimeFactories.kt) in test code.
Application screens still use [`UiDefinition`](screens-and-state.md#declare-and-open-a-screen) and the platform's normal opening method.

## Check a layout at two times scale

In a Kotlin/JVM project, add the headless runtime to the test classpath.
Use the same `<strata-version>` as your application and your project's JUnit Jupiter version for `<junit-version>`.
If JUnit Jupiter is already configured, only add the Strata dependency.

```kotlin
repositories {
    mavenCentral()
}

dependencies {
    testImplementation("dev.s7a.strata:strata-runtime-headless:<strata-version>")
    testImplementation("org.junit.jupiter:junit-jupiter:<junit-version>")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

tasks.test {
    useJUnitPlatform()
}
```

Save this as `src/test/kotlin/HeadlessLayoutTest.kt`.
The first rectangle is three logical pixels wide.
A one-pixel gap separates it from a second rectangle with the accessible label **Goal**.

```kotlin
import dev.s7a.strata.component.Row
import dev.s7a.strata.component.Spacer
import dev.s7a.strata.component.evaluateComponentTree
import dev.s7a.strata.geometry.IntRect
import dev.s7a.strata.geometry.IntSize
import dev.s7a.strata.modifier.Modifier
import dev.s7a.strata.modifier.background
import dev.s7a.strata.modifier.semantics
import dev.s7a.strata.modifier.size
import dev.s7a.strata.render.ArgbColor
import dev.s7a.strata.runtime.headless.renderHeadless
import dev.s7a.strata.semantics.Semantics
import dev.s7a.strata.spi.InternalStrataRuntimeApi
import dev.s7a.strata.text.UiText
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/** Checks the physical gap and the logical position of the goal. */
internal class HeadlessLayoutTest {
    @Test
    @OptIn(InternalStrataRuntimeApi::class)
    fun scaledPixelsKeepLogicalBounds() {
        val blue = 0xFF2050A0.toInt()
        val green = 0xFF30B070.toInt()
        val goal = UiText.Literal("Goal")
        val root = evaluateComponentTree {
            Row(spacing = 1) {
                Spacer(Modifier.size(3, 2).background(ArgbColor(blue)))
                Spacer(
                    Modifier.size(2, 2)
                        .background(ArgbColor(green))
                        .semantics(Semantics(label = goal)),
                )
            }
        }

        val frame = renderHeadless(root, viewport = IntSize(6, 2), scale = 2)
        assertEquals(IntSize(12, 4), frame.image.size)
        assertEquals(blue, frame.image.argbAt(5, 0))
        assertEquals(0, frame.image.argbAt(6, 0))
        assertEquals(0, frame.image.argbAt(7, 0))
        assertEquals(green, frame.image.argbAt(8, 0))
        val entry = frame.semantics.single()
        assertEquals(goal, entry.semantics.label)
        assertEquals(IntRect(4, 0, 6, 2), entry.bounds)
    }
}
```

Run `./gradlew test --tests HeadlessLayoutTest` from the project root.
The test should pass.
In the image, columns 0 through 5 are blue, 6 and 7 are transparent and 8 through 11 are green.
The goal still begins at logical x = 4.
Try changing only `spacing` to zero.
The assertion at physical x = 6 now finds green where it expected transparency.

`evaluateComponentTree` builds a single root without installing a Minecraft profile.
The [headless tests](../../runtime/headless/src/test/kotlin/dev/s7a/strata/runtime/headless/HeadlessRenderTest.kt) also use this approach for portable [CPU canvases](canvas.md#cpu-sources).
For controls that need a font or widget sprites, use the next example.

## Press a button and check the next frame

1. Keep the test setup above and add `testImplementation("dev.s7a.strata:strata-runtime-minecraft:<strata-version>")` to the dependencies.
2. Copy [`MinecraftProfileFixture.kt`](../../runtime/minecraft/src/test/kotlin/dev/s7a/strata/runtime/minecraft/MinecraftProfileFixture.kt) from the matching checkout into `src/test/kotlin`, keeping its package declaration.
   This test helper generates simple textures and ASCII glyphs in memory.
   It lives in the repository's tests and is absent from the published JAR.
3. Save the following test as `src/test/kotlin/CounterHostTest.kt`.

```kotlin
import dev.s7a.strata.component.Button
import dev.s7a.strata.component.Column
import dev.s7a.strata.geometry.IntSize
import dev.s7a.strata.input.InputResult
import dev.s7a.strata.input.KeyCode
import dev.s7a.strata.input.KeyboardEvent
import dev.s7a.strata.modifier.Modifier
import dev.s7a.strata.modifier.initialFocus
import dev.s7a.strata.modifier.onActivate
import dev.s7a.strata.runtime.headless.rasterizeHeadless
import dev.s7a.strata.runtime.minecraft.MinecraftProfileFixture
import dev.s7a.strata.runtime.minecraft.createMinecraftUiHost
import dev.s7a.strata.spi.InternalStrataRuntimeApi
import dev.s7a.strata.state.mutableStateOf
import dev.s7a.strata.text.UiText
import dev.s7a.strata.ui.UiDefinition
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/** Drives the same focused button through two frames of a single opening. */
internal class CounterHostTest {
    @Test
    @OptIn(InternalStrataRuntimeApi::class)
    fun enterChangesTheButtonLabel() {
        val count = mutableStateOf(0)
        val screen = UiDefinition("Counter") {
            Column {
                Button(
                    "Count: ${count.value}",
                    width = 100,
                    modifier = Modifier.initialFocus().onActivate { count.value += 1 },
                )
            }
        }
        val viewport = IntSize(120, 40)
        createMinecraftUiHost(screen, MinecraftProfileFixture.create()).use { host ->
            host.attach()
            val before = host.frame(viewport)
            assertEquals(UiText.Literal("Count: 0"), before.semantics.single().semantics.label)

            val enter = KeyboardEvent.Press(KeyCode.Enter, scanCode = 0)
            assertEquals(InputResult.Consumed, host.dispatchKeyboard(enter))
            val after = host.frame(viewport)
            assertEquals(UiText.Literal("Count: 1"), after.semantics.single().semantics.label)

            val image = rasterizeHeadless(after.drawCommands, viewport, scale = 2)
            assertEquals(IntSize(240, 80), image.size)
        }
    }
}
```

Run `./gradlew test --tests CounterHostTest`.
The first frame establishes the layout and initial focus.
The attached host ignores keyboard input until it has a frame.
The next frame exposes **Count: 1** through the button's semantics.
The synthetic glyphs make layout repeatable, so the test checks the label directly instead of trying to recognize characters from pixels.

Use the same sequence with your own screen factory.
Let the test host consume the definition directly and keep the host on its creating thread.
Calling `open()` first would transfer the definition to another presenter.
The [external host tests](../../integration/api/src/test/kotlin/dev/s7a/strata/integration/external/ExternalMinecraftUiHostIntegrationTest.kt) demonstrate editors, pointer input and image sources.

## Supply a viewport and resources

Choose a positive logical viewport and a positive integer scale.
A 160 by 90 viewport at scale 2 produces a 320 by 180 image.
Change the viewport to test [responsive layout](layout.md#center-a-responsive-panel).
Change the scale to test physical sampling at the same logical size.

For resource-pack text, build a complete profile with [offline fonts](fonts.md) and supply its backend when creating the host.
A font snapshot supplies only the font part of that profile.
The [documentation renderer](../development/documentation.md#headless-showcase-generation) uses caller-supplied resources to render whole screens.

## Inspect the result

Read physical ARGB values from the top-left corner with `image.argbAt(x, y)`.
Coordinates increase to the right and downward.
Drawing starts on transparent black and follows command order.
The viewport and explicit child clips restrict visible pixels.
The detached semantics entries keep logical, unscaled, unclipped bounds in emission order.

Use `image.copyArgb()` for an independent row-major pixel array.
To save the counter frame, import `java.nio.file.Files` and `java.nio.file.Path` and add these lines immediately after creating `image` in the test.

```kotlin
val directory = Files.createDirectories(Path.of("build", "ui-test"))
Files.write(directory.resolve("counter.png"), image.encodePng())
```

Each run replaces `build/ui-test/counter.png` relative to the test's working directory.
Equal dimensions and pixels produce identical PNG bytes.
See [headless rasterization](../development/rendering.md#headless-rasterization) for sampling, alpha blending and encoding.

### Diagnose rejected output

| Observation | Check |
| --- | --- |
| A layout test fails during construction | Check for more than one root or a profile-backed component in `evaluateComponentTree`. |
| A screen ignores input | Attach the host, complete the first frame and check focus or the pointer target. |
| The image is too large | Compute the physical area as `width × height × scale²`. Lower the scale or reduce the viewport. |
| A preview returns null | Check dimensions, pixel budget, balanced clip commands and any native drawing payloads. |

Use strict `renderHeadless` or `rasterizeHeadless` in tests where missing output should fail.
For previews, `renderHeadlessOrNull` and `rasterizeHeadlessOrNull` accept a physical `maxPixels` budget, defaulting to 16,777,216.
They return null for invalid dimensions, excessive area, unsupported platform commands or unbalanced clips.
Size checks run before temporary tree creation or pixel allocation.
The strict functions throw on arithmetic overflow.
Exceptions from application callbacks and cleanup still propagate.

One-shot rendering closes the temporary tree on the calling thread.
If both rendering and cleanup fail, the original rendering exception remains primary and distinct cleanup failures are suppressed.
The returned frame retains the image and semantics without retaining a live tree.

## Keep native evidence separate

Portable output cannot establish how Minecraft draws a server-bound inventory item or an opaque GPU command.
A [native Canvas capture](canvas.md#capture-a-presented-frame) needs an exact snapshot for each presented generation before portable rasterization.
For native comparisons, use the [loaded-client checks](../development/build.md#loaded-client-verification) and [independent font verification](../development/font-verification.md).
