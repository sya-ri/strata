@file:OptIn(InternalStrataRuntimeApi::class)

package dev.s7a.strata.runtime.minecraft

import dev.s7a.strata.component.Button
import dev.s7a.strata.component.Canvas
import dev.s7a.strata.component.CanvasBinding
import dev.s7a.strata.component.CanvasSource
import dev.s7a.strata.component.Checkbox
import dev.s7a.strata.component.CheckboxState
import dev.s7a.strata.component.CycleButton
import dev.s7a.strata.component.CycleButtonState
import dev.s7a.strata.component.Image
import dev.s7a.strata.component.ImageSource
import dev.s7a.strata.component.LoadingIndicator
import dev.s7a.strata.component.PanZoomState
import dev.s7a.strata.component.PlayerHead
import dev.s7a.strata.component.PlayerHeadScale
import dev.s7a.strata.component.PlayerSkinSource
import dev.s7a.strata.component.ProgressBar
import dev.s7a.strata.component.ScrollArea
import dev.s7a.strata.component.ScrollState
import dev.s7a.strata.component.Scrollbar
import dev.s7a.strata.component.SelectionList
import dev.s7a.strata.component.SelectionListState
import dev.s7a.strata.component.Slider
import dev.s7a.strata.component.SliderState
import dev.s7a.strata.component.Slot
import dev.s7a.strata.component.Spacer
import dev.s7a.strata.component.Tab
import dev.s7a.strata.component.Text
import dev.s7a.strata.component.TextArea
import dev.s7a.strata.component.TextAreaState
import dev.s7a.strata.component.TextAreaViewport
import dev.s7a.strata.component.TextField
import dev.s7a.strata.component.TextFieldState
import dev.s7a.strata.component.TiledImage
import dev.s7a.strata.component.TiledImageLevel
import dev.s7a.strata.component.TiledImageSource
import dev.s7a.strata.component.TiledImageTile
import dev.s7a.strata.component.TiledImageTileId
import dev.s7a.strata.component.UiScope
import dev.s7a.strata.component.VirtualList
import dev.s7a.strata.component.VirtualListState
import dev.s7a.strata.component.canvasSource
import dev.s7a.strata.geometry.IntRect
import dev.s7a.strata.geometry.IntSize
import dev.s7a.strata.geometry.LongRect
import dev.s7a.strata.modifier.Modifier
import dev.s7a.strata.modifier.containerBackground
import dev.s7a.strata.modifier.size
import dev.s7a.strata.render.PaintScope
import dev.s7a.strata.render.PlatformDrawCommand
import dev.s7a.strata.render.createDrawImage
import dev.s7a.strata.spi.InternalStrataRuntimeApi
import dev.s7a.strata.state.StateRevision
import dev.s7a.strata.state.StateSnapshot
import dev.s7a.strata.state.StateSource
import dev.s7a.strata.state.StateSubscription
import dev.s7a.strata.state.mutableStateOf

/**
 * One caller-owned declaration and its live resources, reused while parent constraints change.
 */
internal class MinecraftAllocationSample(
    val kind: Kind,
) {
    /**
     * Preferred sizes drive independent width and height boundaries in the common allocation suite.
     */
    enum class Kind(
        val preferred: IntSize,
    ) {
        Text(IntSize(8, 9)),
        Button(IntSize(40, 20)),
        Checkbox(IntSize(40, 20)),
        CycleButton(IntSize(40, 20)),
        Slider(IntSize(40, 20)),
        Tab(IntSize(40, 20)),
        Image(IntSize(20, 12)),
        Canvas(IntSize(20, 12)),
        NativeCanvas(IntSize(20, 12)),
        TiledImage(IntSize(20, 12)),
        PlayerHead(IntSize(16, 16)),
        LoadingIndicator(IntSize(10, 4)),
        ProgressBar(IntSize(32, 12)),
        Slot(IntSize(18, 18)),
        Container(IntSize(176, 132)),
        TextField(IntSize(40, 20)),
        TextArea(IntSize(40, 26)),
        ScrollArea(IntSize(40, 30)),
        Scrollbar(IntSize(6, 40)),
        VirtualList(IntSize(40, 26)),
        SelectionList(IntSize(40, 26)),
    }

    private val check = CheckboxState()
    private val slider = SliderState(0.5)
    private val cycle = CycleButtonState(listOf("A", "B"), "A")
    private val field = TextFieldState("A")
    private val area = TextAreaState("A")
    private val scroll = ScrollState()
    private val list = VirtualListState<Int>()
    private val selection = SelectionListState<Int>()
    private val navigation = PanZoomState()
    private val image = createDrawImage(IntSize(4, 4), IntArray(16) { -1 })
    private val skin = PlayerSkinSource.Pixels(createDrawImage(IntSize(64, 64), IntArray(4096) { -1 }))
    private val canvas = canvasSource(source(image))
    private val native =
        CanvasSource {
            liveResources++
            object : CanvasBinding {
                override fun paint(scope: PaintScope) {
                    scope.drawPlatform(payload, IntRect(0, 0, scope.size.width, scope.size.height))
                }

                override fun close() {
                    liveResources--
                }
            }
        }
    private val tiles =
        object : TiledImageSource {
            override val bounds = LongRect(0, 0, 4, 4)
            override val levels = listOf(TiledImageLevel(image.size, 1))

            override fun tile(id: TiledImageTileId): StateSource<TiledImageTile> = source(TiledImageTile.Ready(image))
        }

    private val expanded = mutableStateOf(false)
    val payload: PlatformDrawCommand = object : PlatformDrawCommand {}
    var liveResources = 0
        private set

    private fun <T : Any> source(value: T): StateSource<T> =
        StateSource {
            liveResources++
            StateSubscription(StateSnapshot(StateRevision(0), value)) { liveResources-- }
        }

    /**
     * Changes label, editor value and row membership at an unchanged allocation.
     */
    fun expand() {
        expanded.value = true
        field.value = "A longer field value"
        area.value = "A longer line\nAnd a second line"
    }

    /**
     * Emits a real built-in using the modifier chain supplied by the layout under test.
     */
    @Suppress("CyclomaticComplexMethod") // The exhaustive mapping keeps every fixture in the same parent and input matrix.
    fun emit(
        scope: UiScope,
        modifier: Modifier,
    ): Unit =
        with(scope) {
            val size = kind.preferred
            val label = if (expanded.value) "A longer label than the viewport" else "AAAA"
            val items = if (expanded.value) listOf(1, 2, 3) else emptyList()
            when (kind) {
                Kind.Text -> Text(label, modifier = modifier)
                Kind.Button -> Button(label, size.width, modifier = modifier)
                Kind.Checkbox -> Checkbox(label, check, size.width, modifier = modifier)
                Kind.CycleButton -> CycleButton(cycle, size.width, modifier = modifier)
                Kind.Slider -> Slider(label, slider, size.width, modifier = modifier)
                Kind.Tab -> Tab(label, true, size.width, modifier = modifier)
                Kind.Image -> Image(ImageSource.Pixels(image), size, modifier)
                Kind.Canvas -> Canvas(canvas, size, modifier)
                Kind.NativeCanvas -> Canvas(native, size, modifier)
                Kind.TiledImage -> TiledImage(tiles, navigation, size, modifier = modifier)
                Kind.PlayerHead -> PlayerHead(skin, PlayerHeadScale(2), modifier = modifier)
                Kind.LoadingIndicator -> LoadingIndicator(size, modifier)
                Kind.ProgressBar -> ProgressBar(0.5, size, modifier)
                Kind.Slot -> Slot(modifier = modifier) { Image(ImageSource.Pixels(image)) }
                Kind.Container -> Spacer(modifier.containerBackground(1))
                Kind.TextField -> TextField(field, size, modifier = modifier)
                Kind.TextArea -> TextArea(area, TextAreaViewport.Size(size), modifier = modifier)
                Kind.ScrollArea -> ScrollArea(scroll, modifier) { Spacer(Modifier.size(40, 60)) }
                Kind.Scrollbar -> Scrollbar(scroll, modifier)
                Kind.VirtualList -> VirtualList(items, { it }, list, size, 12, modifier = modifier) { Text(label) }
                Kind.SelectionList -> SelectionList(items, { it }, selection, size, 12, modifier = modifier) { Text(label) }
            }
        }
}
