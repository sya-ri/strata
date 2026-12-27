<!-- Generated file. Do not edit. -->

# Component catalog

The tables link to a Kotlin example for each component and its API reference.
For layouts that combine several controls, see the [complete screen examples](../examples/screens.md).

## Choose a component

### Layout

| Component | Purpose | API |
| --- | --- | --- |
| [Row](#row) | Place controls side by side on one line. | [Reference](https://strata.s7a.dev/api/api/dev.s7a.strata.component/-row.html) |
| [FlowRow](#flow-row) | Move controls onto a new line when they no longer fit. | [Reference](https://strata.s7a.dev/api/api/dev.s7a.strata.component/-flow-row.html) |
| [Column](#column) | Place controls one below another. | [Reference](https://strata.s7a.dev/api/api/dev.s7a.strata.component/-column.html) |
| [Stack](#stack) | Layer a label or icon over another element. | [Reference](https://strata.s7a.dev/api/api/dev.s7a.strata.component/-stack.html) |
| [Grid](#grid) | Align repeated content in a fixed number of columns. | [Reference](https://strata.s7a.dev/api/api/dev.s7a.strata.component/-grid.html) |
| [Spacer](#spacer) | Leave a fixed or flexible gap. | [Reference](https://strata.s7a.dev/api/api/dev.s7a.strata.component/-spacer.html) |
| [Observe](#observe) | Update part of a screen when one of its state sources changes. | [Reference](https://strata.s7a.dev/api/api/dev.s7a.strata.component/-observe.html) |

### Text and editing

| Component | Purpose | API |
| --- | --- | --- |
| [Text](#text) | Display labels, messages, or wrapped read-only text. | [Reference](https://strata.s7a.dev/api/api/dev.s7a.strata.component/-text.html) |
| [TextField](#text-field) | Edit one line of text. | [Reference](https://strata.s7a.dev/api/api/dev.s7a.strata.component/-text-field.html) |
| [TextArea](#text-area) | Edit multiline text inside a scrollable viewport. | [Reference](https://strata.s7a.dev/api/api/dev.s7a.strata.component/-text-area.html) |

### Actions and choices

| Component | Purpose | API |
| --- | --- | --- |
| [Button](#button) | Show an action and handle it with `onActivate`. | [Reference](https://strata.s7a.dev/api/api/dev.s7a.strata.component/-button.html) |
| [Checkbox](#checkbox) | Turn a setting on or off. | [Reference](https://strata.s7a.dev/api/api/dev.s7a.strata.component/-checkbox.html) |
| [CycleButton](#cycle-button) | Cycle through a finite set of choices. | [Reference](https://strata.s7a.dev/api/api/dev.s7a.strata.component/-cycle-button.html) |
| [Slider](#slider) | Adjust a value within a bounded numeric range. | [Reference](https://strata.s7a.dev/api/api/dev.s7a.strata.component/-slider.html) |
| [Tab](#tab) | Show which page is selected. | [Reference](https://strata.s7a.dev/api/api/dev.s7a.strata.component/-tab.html) |

### Scrolling and lists

| Component | Purpose | API |
| --- | --- | --- |
| [ScrollArea](#scroll-area) | Scroll content that extends beyond its viewport. | [Reference](https://strata.s7a.dev/api/api/dev.s7a.strata.component/-scroll-area.html) |
| [Scrollbar](#scrollbar) | Show the current scroll position and let the player drag the thumb. | [Reference](https://strata.s7a.dev/api/api/dev.s7a.strata.component/-scrollbar.html) |
| [VirtualList](#virtual-list) | Build the visible rows of a long list and a few nearby rows. | [Reference](https://strata.s7a.dev/api/api/dev.s7a.strata.component/-virtual-list.html) |
| [SelectionList](#selection-list) | Select entries in a virtualized list. | [Reference](https://strata.s7a.dev/api/api/dev.s7a.strata.component/-selection-list.html) |

### Images and external rendering

| Component | Purpose | API |
| --- | --- | --- |
| [Image](#image) | Display an immutable image or a region of that image. | [Reference](https://strata.s7a.dev/api/api/dev.s7a.strata.component/-image.html) |
| [Canvas](#canvas) | Present frames from an external renderer or image producer. | [Reference](https://strata.s7a.dev/api/api/dev.s7a.strata.component/-canvas.html) |
| [TiledImage](#tiled-image) | Navigate large maps or images supplied as independent tiles. | [Reference](https://strata.s7a.dev/api/api/dev.s7a.strata.component/-tiled-image.html) |
| [PlayerHead](#player-head) | Display a player's skin face and hat layers. | [Reference](https://strata.s7a.dev/api/api/dev.s7a.strata.component/-player-head.html) |

### Inventory

| Component | Purpose | API |
| --- | --- | --- |
| [Slot](#slot) | Show an inventory slot bound to a typed slot source. | [Reference](https://strata.s7a.dev/api/api/dev.s7a.strata.component/-slot.html) |

### Progress feedback

| Component | Purpose | API |
| --- | --- | --- |
| [LoadingIndicator](#loading-indicator) | Indicate that work is in progress when the total is unknown. | [Reference](https://strata.s7a.dev/api/api/dev.s7a.strata.component/-loading-indicator.html) |
| [ProgressBar](#progress-bar) | Show how much of a task is complete. | [Reference](https://strata.s7a.dev/api/api/dev.s7a.strata.component/-progress-bar.html) |

## Rendered examples

Each image shows the result of the Kotlin code below it.
Menu and container backgrounds are modifiers on layout components.

<a id="row"></a>

## Row

![Row example](../components/row.png)

`Row` lays out its children from left to right. Set the gaps and vertical alignment for the whole row, then override alignment on individual children.

[API reference](https://strata.s7a.dev/api/api/dev.s7a.strata.component/-row.html)

```kotlin
import dev.s7a.strata.component.Button
import dev.s7a.strata.component.Row
import dev.s7a.strata.layout.Arrangement
import dev.s7a.strata.layout.VerticalAlignment
import dev.s7a.strata.modifier.Modifier
import dev.s7a.strata.modifier.background
import dev.s7a.strata.modifier.size
import dev.s7a.strata.render.ArgbColor
import dev.s7a.strata.ui.UiDefinition

/**
 * Builds a self-contained Row showcase whose complete frame demonstrates horizontal placement.
 *
 * @return one-shot definition containing two Minecraft-profile buttons centered by the Row itself.
 */
internal fun createRowShowcaseScreenDefinition(): UiDefinition =
    UiDefinition("Row showcase") {
        Row(
            modifier =
                Modifier
                    .size(136, 64)
                    .background(ArgbColor(0xFF000000.toInt())),
            spacing = 4,
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = VerticalAlignment.Center,
        ) {
            Button("Yes", width = 60)
            Button("No", width = 60)
        }
    }
```

### Modifiers

Size, pad or paint the entire row with a modifier. Use `spacing` and `horizontalArrangement` to position children. Attach an input modifier to the row if the whole row should respond.

### Parent scope

Direct children can use `RowScope.align` for vertical alignment and `weight` to share the remaining width. The scope expires when the callback returns.

<details><summary>Component tree</summary>

```text
`- Row [Size(width=136, height=64), Background(color=0xFF000000), Spacing(value=4), Arrangement(value=Center), RowDefaultAlignment(alignment=Center)]
  |- Button [Size(width=60, height=20)]
  `- Button [Size(width=60, height=20)]
```

</details>

136 by 64 PNG, 136 by 64 logical viewport at GUI scale 1. [Image verification](#image-verification).

<a id="flow-row"></a>

## FlowRow

![FlowRow example](../components/flow-row.png)

FlowRow wraps an ordered sibling sequence at the available width and arranges each row independently.

[API reference](https://strata.s7a.dev/api/api/dev.s7a.strata.component/-flow-row.html)

```kotlin
import dev.s7a.strata.component.Button
import dev.s7a.strata.component.FlowRow
import dev.s7a.strata.layout.Arrangement
import dev.s7a.strata.layout.VerticalAlignment
import dev.s7a.strata.modifier.Modifier
import dev.s7a.strata.modifier.background
import dev.s7a.strata.modifier.padding
import dev.s7a.strata.modifier.size
import dev.s7a.strata.render.ArgbColor
import dev.s7a.strata.ui.UiDefinition

/**
 * Builds a self-contained FlowRow showcase with four differently sized Minecraft-profile buttons.
 *
 * @return one-shot definition whose 168 by 60 root captures two independently centered rows without synthetic row parents.
 */
internal fun createFlowRowShowcaseScreenDefinition(): UiDefinition =
    UiDefinition("FlowRow showcase") {
        FlowRow(
            modifier =
                Modifier
                    .size(168, 60)
                    .background(ArgbColor(0xFF000000.toInt()))
                    .padding(8),
            horizontalSpacing = 4,
            verticalSpacing = 4,
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = VerticalAlignment.Center,
        ) {
            Button("Continue", width = 72)
            Button("Back", width = 56)
            Button("Options", width = 92)
            Button("Done", width = 52)
        }
    }
```

### Modifiers

Use `fillMaxWidth()` to arrange rows across the available width; `horizontalSpacing` and `verticalSpacing` set gaps. `FlowRowScope.align` overrides one child's vertical alignment.

### Parent scope

`FlowRow` evaluates a callback-lifetime `FlowRowScope` and exposes only vertical alignment parent data. Wrapping preserves its direct children's retained identity and focus without synthetic Row parents. It has no weight, row-count limit, implicit clipping, or truncation; with unbounded width it produces one row.

<details><summary>Component tree</summary>

```text
`- FlowRow [Size(width=168, height=60), Background(color=0xFF000000), Padding(all=8), FlowRowSpacing(horizontal=4, vertical=4), Arrangement(value=Center), FlowRowDefaultAlignment(alignment=Center)]
  |- Button [Size(width=72, height=20)]
  |- Button [Size(width=56, height=20)]
  |- Button [Size(width=92, height=20)]
  `- Button [Size(width=52, height=20)]
```

</details>

168 by 60 PNG, 168 by 60 logical viewport at GUI scale 1. [Image verification](#image-verification).

<a id="column"></a>

## Column

![Column example](../components/column.png)

`Column` lays out its children from top to bottom. Set the gaps and horizontal alignment for the whole column, then override alignment on individual children.

[API reference](https://strata.s7a.dev/api/api/dev.s7a.strata.component/-column.html)

```kotlin
import dev.s7a.strata.component.Button
import dev.s7a.strata.component.Column
import dev.s7a.strata.layout.Arrangement
import dev.s7a.strata.layout.HorizontalAlignment
import dev.s7a.strata.modifier.Modifier
import dev.s7a.strata.modifier.background
import dev.s7a.strata.modifier.size
import dev.s7a.strata.render.ArgbColor
import dev.s7a.strata.ui.UiDefinition

/**
 * Builds a self-contained Column showcase whose complete frame demonstrates vertical placement.
 *
 * @return one-shot definition containing two Minecraft-profile buttons centered by the Column itself.
 */
internal fun createColumnShowcaseScreenDefinition(): UiDefinition =
    UiDefinition("Column showcase") {
        Column(
            modifier =
                Modifier
                    .size(120, 64)
                    .background(ArgbColor(0xFF000000.toInt())),
            spacing = 4,
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = HorizontalAlignment.Center,
        ) {
            Button("First", width = 96)
            Button("Second", width = 96)
        }
    }
```

### Modifiers

Apply sizing, padding, background and input modifiers to the column. Use `spacing` and `verticalArrangement` to position children.

### Parent scope

Direct children can use `ColumnScope.align` for horizontal alignment and `weight` to share the remaining height. The scope expires when the callback returns.

<details><summary>Component tree</summary>

```text
`- Column [Size(width=120, height=64), Background(color=0xFF000000), Spacing(value=4), Arrangement(value=Center), ColumnDefaultAlignment(alignment=Center)]
  |- Button [Size(width=96, height=20)]
  `- Button [Size(width=96, height=20)]
```

</details>

120 by 64 PNG, 120 by 64 logical viewport at GUI scale 1. [Image verification](#image-verification).

<a id="stack"></a>

## Stack

![Stack example](../components/stack.png)

`Stack` places children in the same rectangle and draws them in declaration order. Align each overlay on both axes. For a single background behind a row of buttons, apply a background modifier to the row.

[API reference](https://strata.s7a.dev/api/api/dev.s7a.strata.component/-stack.html)

```kotlin
import dev.s7a.strata.component.Button
import dev.s7a.strata.component.Spacer
import dev.s7a.strata.component.Stack
import dev.s7a.strata.layout.Alignment
import dev.s7a.strata.modifier.Modifier
import dev.s7a.strata.modifier.background
import dev.s7a.strata.modifier.size
import dev.s7a.strata.render.ArgbColor
import dev.s7a.strata.ui.UiDefinition

/**
 * Builds a self-contained Stack showcase with a status badge painted over a Minecraft-profile button.
 *
 * @return one-shot definition demonstrating declaration-order painting from the button to the foreground badge.
 */
internal fun createStackShowcaseScreenDefinition(): UiDefinition =
    UiDefinition("Stack showcase") {
        Stack(
            modifier =
                Modifier
                    .size(64, 64)
                    .background(ArgbColor(0xFF000000.toInt())),
            contentAlignment = Alignment.Center,
        ) {
            Button("Open", width = 56)
            Spacer(
                modifier =
                    Modifier
                        .size(10, 10)
                        .background(ArgbColor(0xFFE53935.toInt()))
                        .align(Alignment.CenterEnd),
            )
        }
    }
```

### Modifiers

Size the stack and give it a background with modifiers. Use `StackScope.align` to position an overlay at a corner or in the center.

### Parent scope

`StackScope.align` positions direct overlays, which paint in declaration order.

<details><summary>Component tree</summary>

```text
`- Stack [Size(width=64, height=64), Background(color=0xFF000000), StackContentAlignment(alignment=Center)]
  |- Button [Size(width=56, height=20)]
  `- Spacer [Size(width=10, height=10), Background(color=0xFFE53935), StackAlign(alignment=CenterEnd)]
```

</details>

64 by 64 PNG, 64 by 64 logical viewport at GUI scale 1. [Image verification](#image-verification).

<a id="grid"></a>

## Grid

![Grid example](../components/grid.png)

`Grid` fills a fixed number of columns one row at a time. The widest child sets each column's width and the tallest child sets each row's height. An incomplete final row needs no placeholders.

[API reference](https://strata.s7a.dev/api/api/dev.s7a.strata.component/-grid.html)

```kotlin
import dev.s7a.strata.component.Button
import dev.s7a.strata.component.Grid
import dev.s7a.strata.modifier.Modifier
import dev.s7a.strata.modifier.background
import dev.s7a.strata.modifier.size
import dev.s7a.strata.render.ArgbColor
import dev.s7a.strata.ui.UiDefinition

/**
 * Builds a self-contained Grid showcase with a complete three-by-three set of Minecraft-profile buttons.
 *
 * @return one-shot definition whose 64 by 64 root is also the complete captured frame.
 */
internal fun createGridShowcaseScreenDefinition(): UiDefinition =
    UiDefinition("Grid showcase") {
        Grid(
            columns = 3,
            modifier =
                Modifier
                    .size(64, 64)
                    .background(ArgbColor(0xFF000000.toInt())),
            horizontalSpacing = 2,
            verticalSpacing = 2,
        ) {
            repeat(9) { index ->
                Button((index + 1).toString(), width = 20)
            }
        }
    }
```

### Modifiers

Apply size, padding and paint to the grid. Set gaps independently for rows and columns, and use `GridScope.align` to position a child inside its cell.

### Parent scope

`GridScope.align` positions a direct child within its measured cell.

<details><summary>Component tree</summary>

```text
`- Grid [Size(width=64, height=64), Background(color=0xFF000000), GridColumns(value=3), GridSpacing(horizontal=2, vertical=2)]
  |- Button [Size(width=20, height=20)]
  |- Button [Size(width=20, height=20)]
  |- Button [Size(width=20, height=20)]
  |- Button [Size(width=20, height=20)]
  |- Button [Size(width=20, height=20)]
  |- Button [Size(width=20, height=20)]
  |- Button [Size(width=20, height=20)]
  |- Button [Size(width=20, height=20)]
  `- Button [Size(width=20, height=20)]
```

</details>

64 by 64 PNG, 64 by 64 logical viewport at GUI scale 1. [Image verification](#image-verification).

<a id="spacer"></a>

## Spacer

![Spacer example](../components/spacer.png)

A `Spacer` takes up space without drawing content of its own. It can separate groups, connect two milestones or fill the space left over in a row.

[API reference](https://strata.s7a.dev/api/api/dev.s7a.strata.component/-spacer.html)

```kotlin
import dev.s7a.strata.component.Button
import dev.s7a.strata.component.Row
import dev.s7a.strata.component.Spacer
import dev.s7a.strata.layout.Arrangement
import dev.s7a.strata.layout.VerticalAlignment
import dev.s7a.strata.modifier.Modifier
import dev.s7a.strata.modifier.background
import dev.s7a.strata.modifier.size
import dev.s7a.strata.render.ArgbColor
import dev.s7a.strata.ui.UiDefinition

/**
 * Builds a self-contained Spacer showcase that reserves visible space between two siblings.
 *
 * @return one-shot definition in which the Spacer, rather than parent spacing or child padding, owns the 16-pixel gap.
 */
internal fun createSpacerShowcaseScreenDefinition(): UiDefinition =
    UiDefinition("Spacer showcase") {
        Row(
            modifier =
                Modifier
                    .size(160, 64)
                    .background(ArgbColor(0xFF000000.toInt())),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = VerticalAlignment.Center,
        ) {
            Button("Left", width = 60)
            Spacer(modifier = Modifier.size(16, 20))
            Button("Right", width = 60)
        }
    }
```

### Modifiers

Give a spacer a size or weight and add a background for a visible separator. For a uniform gap between all children, set the parent's spacing.

### Parent scope

A spacer has no children. Its modifiers determine how much room it takes.

<details><summary>Component tree</summary>

```text
`- Row [Size(width=160, height=64), Background(color=0xFF000000), Arrangement(value=Center), RowDefaultAlignment(alignment=Center)]
  |- Button [Size(width=60, height=20)]
  |- Spacer [Size(width=16, height=20)]
  `- Button [Size(width=60, height=20)]
```

</details>

160 by 64 PNG, 160 by 64 logical viewport at GUI scale 1. [Image verification](#image-verification).

<a id="observe"></a>

## Observe

![Observe example](../components/observe.png)

`Observe` updates one region when any of up to 22 typed `StateSource` values change. Use it to add or remove a child or change its layout or style. Compatible nodes with stable keys survive an update.

[API reference](https://strata.s7a.dev/api/api/dev.s7a.strata.component/-observe.html)

```kotlin
import dev.s7a.strata.component.Column
import dev.s7a.strata.component.Observe
import dev.s7a.strata.component.Text
import dev.s7a.strata.modifier.Modifier
import dev.s7a.strata.modifier.background
import dev.s7a.strata.modifier.padding
import dev.s7a.strata.modifier.size
import dev.s7a.strata.render.ArgbColor
import dev.s7a.strata.state.StateRevision
import dev.s7a.strata.state.StateSnapshot
import dev.s7a.strata.state.StateSource
import dev.s7a.strata.state.StateSubscription
import dev.s7a.strata.ui.UiDefinition

/**
 * Creates a deterministic observed status region; live applications supply their own revisioned sources.
 */
internal fun createObserveShowcaseScreenDefinition(): UiDefinition {
    val status =
        StateSource {
            StateSubscription(StateSnapshot(StateRevision(0), "Connected")) {}
        }
    return UiDefinition("Observe showcase") {
        Observe(
            status,
            modifier =
                Modifier
                    .size(160, 48)
                    .background(ArgbColor(0xFF000000.toInt()))
                    .padding(8),
        ) { value ->
            Column(spacing = 4) {
                Text(value)
                Text(status)
            }
        }
    }
}
```

### Modifiers

Observe is one child of its containing layout. Apply weight, alignment, sizing, and event modifiers to the region itself. Use an inner Row or Column for multiple children. A callback with zero or multiple roots leaves an empty region that still obeys incoming constraints.

### Parent scope

The callback runs on the execution owner and may emit zero or one root. Create editing and navigation state outside the callback so updates preserve it.

<details><summary>Component tree</summary>

```text
`- Observe [Size(width=160, height=48), Background(color=0xFF000000), Padding(all=8)]
  `- Column [Spacing(value=4)]
    |- Text
    `- Text
```

</details>

160 by 48 PNG, 160 by 48 logical viewport at GUI scale 1. [Image verification](#image-verification).

<a id="text"></a>

## Text

![Text example](../components/text.png)

Text renders Unicode literals and composed text from the selected resource pack. Use `TextLayout.Multiline` for hard breaks, wrapping, line limits, and overflow.

[API reference](https://strata.s7a.dev/api/api/dev.s7a.strata.component/-text.html)

```kotlin
import dev.s7a.strata.component.Stack
import dev.s7a.strata.component.Text
import dev.s7a.strata.layout.Alignment
import dev.s7a.strata.modifier.Modifier
import dev.s7a.strata.modifier.background
import dev.s7a.strata.modifier.padding
import dev.s7a.strata.modifier.size
import dev.s7a.strata.modifier.tooltip
import dev.s7a.strata.render.ArgbColor
import dev.s7a.strata.text.TextLayout
import dev.s7a.strata.text.TextOverflow
import dev.s7a.strata.text.TextWrap
import dev.s7a.strata.ui.UiDefinition

/**
 * Builds a complete resource-font Text showcase with explicit line breaks and bounded wrapping.
 *
 * The active profile must provide resource fonts for the illustrated Japanese, Korean, and emoji glyphs.
 * @return one-shot definition whose complete frame shows at most four lines without changing the original semantic label.
 */
internal fun createTextShowcaseScreenDefinition(): UiDefinition =
    UiDefinition("Text showcase") {
        Stack(
            modifier =
                Modifier
                    .size(192, 88)
                    .background(ArgbColor(0xFF000000.toInt()))
                    .padding(8),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                "日本語 / 한글 / 🙂\n" +
                    "This paragraph wraps to the available width.\n" +
                    "Explicit newlines stay separate.\n" +
                    "Only four lines are visible; extra text receives an ellipsis.",
                modifier = Modifier.tooltip("Resource-font text with bounded wrapping"),
                layout = TextLayout.Multiline(wrap = TextWrap.Word, maxLines = 4, overflow = TextOverflow.Ellipsis, lineSpacing = 2),
            )
        }
    }
```

### Modifiers

Single-line text clips to its allocation and keeps its complete label. Use `TextLayout.Multiline` to wrap, limit lines or show an ellipsis. `UiText.withFont` selects fonts within composed labels, with inner selections taking precedence. Add `Modifier.tooltip` for a delayed explanation or a component preview; `decorated = false` displays only the content without the standard tooltip surface or inset.

### Parent scope

No children. Fixed and source-backed labels share font and geometry rules; source values commit at frame boundaries.

<details><summary>Component tree</summary>

```text
`- Stack [Size(width=192, height=88), Background(color=0xFF000000), Padding(all=8), StackContentAlignment(alignment=Center)]
  `- Text [TextLayout.Multiline(wrap=Word, maxLines=4, overflow=Ellipsis, lineSpacing=2)]
```

</details>

384 by 176 PNG, 192 by 88 logical viewport at GUI scale 2. [Image verification](#image-verification).

<a id="text-field"></a>

## TextField

![TextField example](../components/text-field.png)

TextField uses the 200 by 20 Minecraft EditBox sprites with Unicode scalar editing and inline IME composition.

[API reference](https://strata.s7a.dev/api/api/dev.s7a.strata.component/-text-field.html)

```kotlin
import dev.s7a.strata.component.Stack
import dev.s7a.strata.component.TextField
import dev.s7a.strata.component.TextFieldState
import dev.s7a.strata.layout.Alignment
import dev.s7a.strata.modifier.Modifier
import dev.s7a.strata.modifier.background
import dev.s7a.strata.modifier.size
import dev.s7a.strata.render.ArgbColor
import dev.s7a.strata.ui.UiDefinition

/**
 * Builds a self-contained TextField showcase from one caller-selected initial value.
 *
 * @param initialValue well-formed single-line Unicode value copied into owner-thread field state before the definition is retained.
 * @return one-shot definition containing the complete Minecraft-profile text-field frame.
 * @throws IllegalArgumentException when [initialValue] is unsupported or exceeds the showcase limit.
 */
internal fun createTextFieldShowcaseScreenDefinition(
    initialValue: String = "play.example.net",
): UiDefinition {
    val state = TextFieldState(initialValue, maxLength = 128)
    return UiDefinition("TextField showcase") {
        Stack(
            modifier =
                Modifier
                    .size(216, 64)
                    .background(ArgbColor(0xFF000000.toInt())),
            contentAlignment = Alignment.Center,
        ) {
            TextField(state)
        }
    }
}
```

### Modifiers

A focused modifier can consume pointer, keyboard, committed-character, preedit or focus events before the editor handles them. The `font: ResourceId` overload uses the same font for drawing, cursor placement and horizontal scrolling.

### Parent scope

Keep caller-owned `TextFieldState` inside its execution owner with a positive UTF-16 maximum length. Editing uses scalars, not grapheme clusters. Preedit stays separate until committed; it does not reproduce Minecraft's native IME popup.

<details><summary>Component tree</summary>

```text
`- Stack [Size(width=216, height=64), Background(color=0xFF000000), StackContentAlignment(alignment=Center)]
  `- TextField [Size(width=200, height=20)]
```

</details>

432 by 128 PNG, 216 by 64 logical viewport at GUI scale 2. [Image verification](#image-verification).

<a id="text-area"></a>

## TextArea

![TextArea example](../components/text-area.png)

TextArea supports note editing and message drafts with multiline scalar navigation, inline IME composition, and independent scrolling.

[API reference](https://strata.s7a.dev/api/api/dev.s7a.strata.component/-text-area.html)

```kotlin
import dev.s7a.strata.component.Row
import dev.s7a.strata.component.Scrollbar
import dev.s7a.strata.component.TextArea
import dev.s7a.strata.component.TextAreaState
import dev.s7a.strata.component.TextAreaViewport
import dev.s7a.strata.geometry.IntSize
import dev.s7a.strata.layout.Arrangement
import dev.s7a.strata.layout.VerticalAlignment
import dev.s7a.strata.modifier.Modifier
import dev.s7a.strata.modifier.background
import dev.s7a.strata.modifier.size
import dev.s7a.strata.render.ArgbColor
import dev.s7a.strata.ui.UiDefinition

/**
 * Builds one complete multiline editor frame with an independently placed scrollbar.
 *
 * The caller creates this definition on the editor's owner thread; the captured state owns committed text and vertical scrolling.
 * The resource-font profile supplies the illustrated Unicode glyphs, while soft wrapping leaves the stored value unchanged.
 * @return one-shot definition containing a 200 by 64 editor and its separately composed scrollbar.
 */
internal fun createTextAreaShowcaseScreenDefinition(): UiDefinition {
    val size = IntSize(200, 64)
    val state =
        TextAreaState(
            initialValue =
                "Write multiple lines.\n" +
                    "日本語と 한글\n" +
                    "Emoji: 🙂\n" +
                    "Long sentences wrap within this viewport.\n" +
                    "More text keeps scrolling.\n" +
                    "The scrollbar is optional.\n" +
                    "The original value keeps its newlines.",
            maxLength = 2048,
        )
    return UiDefinition("TextArea showcase") {
        Row(
            modifier = Modifier.size(226, 80).background(ArgbColor(0xFF000000.toInt())),
            spacing = 4,
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = VerticalAlignment.Center,
        ) {
            TextArea(state, viewport = TextAreaViewport.Size(size))
            Scrollbar(state.scrollState, modifier = Modifier.size(6, size.height))
        }
    }
}
```

### Modifiers

Choose `TextAreaViewport.Size` or `Lines` for a preferred size. Minecraft uses a fixed 9-pixel logical line box with optional spacing and four-pixel frame insets. Editors may share committed text and scroll position while keeping separate cursors and compositions. Link a `Scrollbar(state.scrollState)` independently.

### Parent scope

One attached editor per owner-thread `TextAreaState`; reuse after detach is allowed. State stores LF text and a positive UTF-16 limit. `SemanticsRole.TextArea` and `Semantics.value` expose committed text; selection, clipboard, typed accessibility edit actions, and grapheme editing are unavailable.

<details><summary>Component tree</summary>

```text
`- Row [Size(width=226, height=80), Background(color=0xFF000000), Spacing(value=4), Arrangement(value=Center), RowDefaultAlignment(alignment=Center)]
  |- TextArea [Size(width=200, height=64)]
  `- Scrollbar [Size(width=6, height=64)]
```

</details>

452 by 160 PNG, 226 by 80 logical viewport at GUI scale 2. [Image verification](#image-verification).

<a id="button"></a>

## Button

![Button example](../components/button.png)

Button renders a label and enabled state. It owns no implicit focus or activation. In Strata, reusable input actions live in modifiers. An enabled Minecraft button uses its highlighted sprite for hover or focus supplied by a modifier such as `onActivate`.

[API reference](https://strata.s7a.dev/api/api/dev.s7a.strata.component/-button.html)

```kotlin
import dev.s7a.strata.component.Button
import dev.s7a.strata.component.Stack
import dev.s7a.strata.layout.Alignment
import dev.s7a.strata.modifier.Modifier
import dev.s7a.strata.modifier.background
import dev.s7a.strata.modifier.onActivate
import dev.s7a.strata.modifier.onHover
import dev.s7a.strata.modifier.size
import dev.s7a.strata.render.ArgbColor
import dev.s7a.strata.ui.UiDefinition

/**
 * Builds a self-contained Button showcase with shared pointer and keyboard activation attached through its modifier.
 *
 * @return one-shot definition containing the complete normal Button frame and no surrounding application screen.
 */
internal fun createButtonShowcaseScreenDefinition(): UiDefinition =
    UiDefinition("Button showcase") {
        val enabled = true
        Stack(
            modifier =
                Modifier
                    .size(166, 64)
                    .background(ArgbColor(0xFF000000.toInt())),
            contentAlignment = Alignment.Center,
        ) {
            Button(
                "Continue",
                enabled = enabled,
                modifier =
                    Modifier
                        .onActivate(enabled) {}
                        .onHover {},
            )
        }
    }
```

### Modifiers

Give `onActivate` and the button the same enabled value. The Boolean overload omits the action when false. The source overload follows the committed value. Use `onPointerEvent`, `onPress`, `onRelease`, `onMove`, `onDrag`, `onScroll`, or `onHover` for pointer-specific behavior.

### Parent scope

The screen runtime installs its selected Minecraft profile only for the definition callback. Button has no child scope.

<details><summary>Component tree</summary>

```text
`- Stack [Size(width=166, height=64), Background(color=0xFF000000), StackContentAlignment(alignment=Center)]
  `- Button [Size(width=150, height=20)]
```

</details>

166 by 64 PNG, 166 by 64 logical viewport at GUI scale 1. [Image verification](#image-verification).

<a id="checkbox"></a>

## Checkbox

![Checkbox example](../components/checkbox.png)

The caller supplies a Boolean state. `Checkbox` draws Minecraft's 20-pixel box and label, handles focused input and reports the checked state to accessibility tools.

[API reference](https://strata.s7a.dev/api/api/dev.s7a.strata.component/-checkbox.html)

```kotlin
import dev.s7a.strata.component.Checkbox
import dev.s7a.strata.component.CheckboxState
import dev.s7a.strata.component.Stack
import dev.s7a.strata.layout.Alignment
import dev.s7a.strata.modifier.Modifier
import dev.s7a.strata.modifier.background
import dev.s7a.strata.modifier.size
import dev.s7a.strata.render.ArgbColor
import dev.s7a.strata.ui.UiDefinition

/**
 * Builds the complete minimal Checkbox showcase frame.
 */
internal fun createCheckboxShowcaseScreenDefinition(): UiDefinition {
    val state = CheckboxState(initialChecked = true)
    return UiDefinition("Checkbox showcase") {
        Stack(
            modifier = Modifier.size(166, 36).background(ArgbColor(0xFF000000.toInt())),
            contentAlignment = Alignment.Center,
        ) {
            Checkbox("Allow invites", state)
        }
    }
}
```

### Modifiers

Use typed checked-change modifiers with caller-owned boolean state.

### Parent scope

No children. Retain `CheckboxState` inside its execution owner.

<details><summary>Component tree</summary>

```text
`- Stack [Size(width=166, height=36), Background(color=0xFF000000), StackContentAlignment(alignment=Center)]
  `- Checkbox [Size(width=150, height=20)]
```

</details>

166 by 36 PNG, 166 by 36 logical viewport at GUI scale 1. [Image verification](#image-verification).

<a id="cycle-button"></a>

## CycleButton

![CycleButton example](../components/cycle-button.png)

`CycleButton` displays one option at a time on a Minecraft button. Players can move forward or backward through the choices with a click, the mouse wheel or the keyboard.

[API reference](https://strata.s7a.dev/api/api/dev.s7a.strata.component/-cycle-button.html)

```kotlin
import dev.s7a.strata.component.CycleButton
import dev.s7a.strata.component.CycleButtonState
import dev.s7a.strata.component.Stack
import dev.s7a.strata.layout.Alignment
import dev.s7a.strata.modifier.Modifier
import dev.s7a.strata.modifier.background
import dev.s7a.strata.modifier.size
import dev.s7a.strata.render.ArgbColor
import dev.s7a.strata.ui.UiDefinition

/**
 * Difficulty options rendered by the typed CycleButton showcase.
 */
private enum class Difficulty(
    val label: String,
) {
    Peaceful("Peaceful"),
    Easy("Easy"),
    Normal("Normal"),
    Hard("Hard"),
}

/**
 * Builds the complete minimal CycleButton showcase frame.
 */
internal fun createCycleButtonShowcaseScreenDefinition(): UiDefinition {
    val state = CycleButtonState(Difficulty.Normal) { value -> "Difficulty: ${value.label}" }
    return UiDefinition("CycleButton showcase") {
        Stack(
            modifier = Modifier.size(166, 36).background(ArgbColor(0xFF000000.toInt())),
            contentAlignment = Alignment.Center,
        ) {
            CycleButton(state = state)
        }
    }
}
```

### Modifiers

Use `onCycle(state)` for a handler tied to this option set. `CycleButtonState.createOrNull` returns null for an empty option set, duplicates or a missing initial choice.

### Parent scope

No children. Labels are snapshotted for the validated option set.

<details><summary>Component tree</summary>

```text
`- Stack [Size(width=166, height=36), Background(color=0xFF000000), StackContentAlignment(alignment=Center)]
  `- CycleButton [Size(width=150, height=20)]
```

</details>

166 by 36 PNG, 166 by 36 logical viewport at GUI scale 1. [Image verification](#image-verification).

<a id="slider"></a>

## Slider

![Slider example](../components/slider.png)

`Slider` maps the caller's finite numeric range to a Minecraft track and handle. Its state normalizes values and can round them to discrete steps.

[API reference](https://strata.s7a.dev/api/api/dev.s7a.strata.component/-slider.html)

```kotlin
import dev.s7a.strata.component.Slider
import dev.s7a.strata.component.SliderState
import dev.s7a.strata.component.Stack
import dev.s7a.strata.layout.Alignment
import dev.s7a.strata.modifier.Modifier
import dev.s7a.strata.modifier.background
import dev.s7a.strata.modifier.size
import dev.s7a.strata.render.ArgbColor
import dev.s7a.strata.ui.UiDefinition

/**
 * Builds the complete minimal Slider showcase frame.
 */
internal fun createSliderShowcaseScreenDefinition(): UiDefinition {
    val state = SliderState(initialValue = 0.65)
    return UiDefinition("Slider showcase") {
        Stack(
            modifier = Modifier.size(166, 36).background(ArgbColor(0xFF000000.toInt())),
            contentAlignment = Alignment.Center,
        ) {
            Slider("Volume", state)
        }
    }
}
```

### Modifiers

Use typed value-change modifiers with caller-owned range and step state.

### Parent scope

No children. `SliderState` owns normalization and quantization.

<details><summary>Component tree</summary>

```text
`- Stack [Size(width=166, height=36), Background(color=0xFF000000), StackContentAlignment(alignment=Center)]
  `- Slider [Size(width=150, height=20)]
```

</details>

166 by 36 PNG, 166 by 36 logical viewport at GUI scale 1. [Image verification](#image-verification).

<a id="tab"></a>

## Tab

![Tab example](../components/tab.png)

`Tab` draws a Minecraft button with external selection semantics. The caller supplies the selected state and can mark it with an underline or custom indicator. Add a modifier for focus and activation.

[API reference](https://strata.s7a.dev/api/api/dev.s7a.strata.component/-tab.html)

```kotlin
import dev.s7a.strata.component.Row
import dev.s7a.strata.component.Tab
import dev.s7a.strata.component.TabSelectionIndicator
import dev.s7a.strata.layout.Arrangement
import dev.s7a.strata.layout.VerticalAlignment
import dev.s7a.strata.modifier.Modifier
import dev.s7a.strata.modifier.background
import dev.s7a.strata.modifier.onActivate
import dev.s7a.strata.modifier.size
import dev.s7a.strata.render.ArgbColor
import dev.s7a.strata.ui.UiDefinition

/**
 * Builds a self-contained Tab showcase with selected and unselected states side by side.
 *
 * @return one-shot definition whose selected All tab displays the standard underline indicator.
 */
internal fun createTabShowcaseScreenDefinition(): UiDefinition =
    UiDefinition("Tab showcase") {
        Row(
            modifier =
                Modifier
                    .size(160, 64)
                    .background(ArgbColor(0xFF000000.toInt())),
            spacing = 1,
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = VerticalAlignment.Center,
        ) {
            Tab(
                "All",
                selected = true,
                width = 73,
                indicator = TabSelectionIndicator.Underline,
                modifier = Modifier.onActivate {},
            )
            Tab(
                "Hidden",
                selected = false,
                width = 73,
                modifier = Modifier.onActivate {},
            )
        }
    }
```

### Modifiers

Use `Underline` or `Custom` to mark the selected tab. Add `onActivate(enabled)` for the primary pointer button and for Enter or Space while focused. Use pointer modifiers for individual events.

### Parent scope

`Tab` is a top-level extension on the active `UiScope`. A custom selected indicator appears when it emits exactly one nested root. The application owns selection and event actions.

<details><summary>Component tree</summary>

```text
`- Row [Size(width=160, height=64), Background(color=0xFF000000), Spacing(value=1), Arrangement(value=Center), RowDefaultAlignment(alignment=Center)]
  |- Tab [Size(width=73, height=20)]
  `- Tab [Size(width=73, height=20)]
```

</details>

160 by 64 PNG, 160 by 64 logical viewport at GUI scale 1. [Image verification](#image-verification).

<a id="scroll-area"></a>

## ScrollArea

![ScrollArea example](../components/scroll-area.png)

`ScrollArea` clips its content and handles the mouse wheel. It draws the Minecraft menu list background and separators. Place a scrollbar separately if needed.

[API reference](https://strata.s7a.dev/api/api/dev.s7a.strata.component/-scroll-area.html)

```kotlin
import dev.s7a.strata.component.Column
import dev.s7a.strata.component.ScrollArea
import dev.s7a.strata.component.ScrollState
import dev.s7a.strata.component.Text
import dev.s7a.strata.layout.HorizontalAlignment
import dev.s7a.strata.modifier.Modifier
import dev.s7a.strata.modifier.background
import dev.s7a.strata.modifier.size
import dev.s7a.strata.render.ArgbColor
import dev.s7a.strata.ui.UiDefinition

/**
 * Builds a ScrollArea showcase without a scrollbar.
 */
internal fun createScrollAreaShowcaseScreenDefinition(): UiDefinition {
    val state = ScrollState()
    return UiDefinition("ScrollArea showcase") {
        ScrollArea(
            state = state,
            modifier = Modifier.size(120, 48).background(ArgbColor(0xFF000000.toInt())),
        ) {
            Column(modifier = Modifier.size(120, 72), horizontalAlignment = HorizontalAlignment.Center) {
                repeat(4) { index -> Text("Entry ${index + 1}") }
            }
        }
    }
}
```

### Modifiers

Size and position the clipped viewport with modifiers. Give a separate scrollbar the same `ScrollState` to keep the two in sync.

### Parent scope

The `UiScope` callback must emit exactly one content root. The scope expires when the callback returns. Keep the scroll state with the caller, even when there is no scrollbar.

<details><summary>Component tree</summary>

```text
`- ScrollArea [Size(width=120, height=48), Background(color=0xFF000000), ScrollRate(value=9)]
  `- Column [Size(width=120, height=72), ColumnDefaultAlignment(alignment=Center)]
    |- Text
    |- Text
    |- Text
    `- Text
```

</details>

120 by 48 PNG, 120 by 48 logical viewport at GUI scale 1. [Image verification](#image-verification).

<a id="scrollbar"></a>

## Scrollbar

![Scrollbar example](../components/scrollbar.png)

`Scrollbar` uses a tiled track. The size and position of its thumb reflect the visible fraction of the content and the current scroll offset.

[API reference](https://strata.s7a.dev/api/api/dev.s7a.strata.component/-scrollbar.html)

```kotlin
import dev.s7a.strata.component.Column
import dev.s7a.strata.component.Row
import dev.s7a.strata.component.ScrollArea
import dev.s7a.strata.component.ScrollState
import dev.s7a.strata.component.Scrollbar
import dev.s7a.strata.component.Text
import dev.s7a.strata.modifier.Modifier
import dev.s7a.strata.modifier.background
import dev.s7a.strata.modifier.size
import dev.s7a.strata.render.ArgbColor
import dev.s7a.strata.ui.UiDefinition

/**
 * Builds a Scrollbar with the smallest linked viewport needed to establish its metrics.
 */
internal fun createScrollbarShowcaseScreenDefinition(): UiDefinition {
    val state = ScrollState(initialOffset = 18.0)
    return UiDefinition("Scrollbar showcase") {
        Row(
            spacing = 8,
            modifier = Modifier.size(94, 48).background(ArgbColor(0xFF000000.toInt())),
        ) {
            ScrollArea(state = state, modifier = Modifier.size(80, 48)) {
                Column(modifier = Modifier.size(80, 96)) {
                    repeat(6) { index -> Text("Row ${index + 1}") }
                }
            }
            Scrollbar(state = state, modifier = Modifier.size(6, 48))
        }
    }
}
```

### Modifiers

Place the bar anywhere in the layout and share its `ScrollState` with the viewport.

### Parent scope

A scrollbar has no children. Disposal stops observation of the caller's `ScrollState`.

<details><summary>Component tree</summary>

```text
`- Row [Size(width=94, height=48), Background(color=0xFF000000), Spacing(value=8)]
  |- ScrollArea [Size(width=80, height=48), ScrollRate(value=9)]
  | `- Column [Size(width=80, height=96)]
  |   |- Text
  |   |- Text
  |   |- Text
  |   |- Text
  |   |- Text
  |   `- Text
  `- Scrollbar [Size(width=6, height=48)]
```

</details>

94 by 48 PNG, 94 by 48 logical viewport at GUI scale 1. [Image verification](#image-verification).

<a id="virtual-list"></a>

## VirtualList

![VirtualList example](../components/virtual-list.png)

VirtualList retains only visible fixed-height rows plus bounded overscan, supports prepended and appended loading, and can jump by index or stable key.

[API reference](https://strata.s7a.dev/api/api/dev.s7a.strata.component/-virtual-list.html)

```kotlin
import dev.s7a.strata.component.Stack
import dev.s7a.strata.component.Text
import dev.s7a.strata.component.VirtualList
import dev.s7a.strata.component.VirtualListState
import dev.s7a.strata.geometry.IntSize
import dev.s7a.strata.layout.Alignment
import dev.s7a.strata.modifier.Modifier
import dev.s7a.strata.modifier.background
import dev.s7a.strata.modifier.size
import dev.s7a.strata.render.ArgbColor
import dev.s7a.strata.ui.UiDefinition

/**
 * Builds a finite VirtualList while materializing only visible rows.
 */
internal fun createVirtualListShowcaseScreenDefinition(): UiDefinition {
    val items = (1..100).map { index -> "Log entry $index" }
    val state = VirtualListState<String>()
    return UiDefinition("VirtualList showcase") {
        VirtualList(items, { item -> item }, state, IntSize(120, 48), rowHeight = 16) { item ->
            Stack(
                modifier = Modifier.size(120, 16).background(ArgbColor(0xFF202020.toInt())),
                contentAlignment = Alignment.CenterStart,
            ) {
                Text(item)
            }
        }
    }
}
```

### Modifiers

Omit `viewportSize` to fill bounded axes, including height assigned by a Column's `weight`. Unbounded width follows measured rows. Unbounded height and declaration-only remote projection start with one row. An explicit size is a preference within parent constraints.

### Parent scope

Row callbacks run for the visible rows and a bounded number of nearby rows. Give each row a stable key to preserve identity. The caller supplies the data and navigation state.

<details><summary>Component tree</summary>

```text
`- VirtualList [Size(width=120, height=48)]
```

</details>

120 by 48 PNG, 120 by 48 logical viewport at GUI scale 1. [Image verification](#image-verification).

<a id="selection-list"></a>

## SelectionList

![SelectionList example](../components/selection-list.png)

SelectionList adds caller-owned selection and typed change actions to virtual rows.

[API reference](https://strata.s7a.dev/api/api/dev.s7a.strata.component/-selection-list.html)

```kotlin
import dev.s7a.strata.component.SelectionList
import dev.s7a.strata.component.SelectionListState
import dev.s7a.strata.component.Stack
import dev.s7a.strata.component.Text
import dev.s7a.strata.geometry.IntSize
import dev.s7a.strata.layout.Alignment
import dev.s7a.strata.modifier.Modifier
import dev.s7a.strata.modifier.background
import dev.s7a.strata.modifier.size
import dev.s7a.strata.render.ArgbColor
import dev.s7a.strata.ui.UiDefinition

/**
 * Builds a selected-row SelectionList showcase.
 */
internal fun createSelectionListShowcaseScreenDefinition(): UiDefinition {
    val items = listOf("Friends", "Blocked", "Invites", "Recent")
    val state = SelectionListState(initialSelection = "Blocked")
    return UiDefinition("SelectionList showcase") {
        SelectionList(items, { item -> item }, state, IntSize(120, 48), rowHeight = 16) { item ->
            val color = if (state.selectedKey == item) ArgbColor(0xFF4A4A4A.toInt()) else ArgbColor(0xFF202020.toInt())
            Stack(
                modifier = Modifier.size(120, 16).background(color),
                contentAlignment = Alignment.CenterStart,
            ) {
                Text(item)
            }
        }
    }
}
```

### Modifiers

Compose row visuals and use `onSelectionChange(selection)` for a handler tied to the caller-owned selection state.

### Parent scope

Supply one content root per visible row. The list handles presses and exposes the row's selection state.

<details><summary>Component tree</summary>

```text
`- SelectionList [Size(width=120, height=48)]
```

</details>

120 by 48 PNG, 120 by 48 logical viewport at GUI scale 1. [Image verification](#image-verification).

<a id="image"></a>

## Image

![Image example](../components/image.png)

Image maps immutable pixels or a resource to the allocated rectangle using nearest sampling. An unavailable image or invalid region leaves the area transparent.

[API reference](https://strata.s7a.dev/api/api/dev.s7a.strata.component/-image.html)

```kotlin
import dev.s7a.strata.component.Column
import dev.s7a.strata.component.Image
import dev.s7a.strata.component.ImageSource
import dev.s7a.strata.component.Stack
import dev.s7a.strata.component.Text
import dev.s7a.strata.geometry.IntSize
import dev.s7a.strata.layout.Alignment
import dev.s7a.strata.modifier.Modifier
import dev.s7a.strata.modifier.background
import dev.s7a.strata.modifier.size
import dev.s7a.strata.modifier.tooltip
import dev.s7a.strata.render.ArgbColor
import dev.s7a.strata.render.createDrawImage
import dev.s7a.strata.ui.UiDefinition

/**
 * Builds a self-contained Image showcase from caller-provided deterministic pixels or an active resource.
 *
 * @param source immutable pixel snapshot or resource-pack identifier rendered by the Image component itself.
 * @return one-shot definition containing the complete 32 by 32 nearest-sampled image inside a minimal canvas.
 */
internal fun createImageShowcaseScreenDefinition(source: ImageSource): UiDefinition =
    UiDefinition("Image showcase") {
        Stack(
            modifier =
                Modifier
                    .size(64, 64)
                    .background(ArgbColor(0xFF000000.toInt())),
            contentAlignment = Alignment.Center,
        ) {
            Image(
                source,
                size = IntSize(32, 32),
                modifier =
                    Modifier.tooltip(decorated = false) {
                        Column {
                            Text("Image preview")
                            Image(ImageSource.Pixels(createDrawImage(IntSize(2, 2), intArrayOf(-65536, -16711936, -16776961, -1))), size = IntSize(16, 16))
                        }
                    },
            )
        }
    }
```

### Modifiers

Use Image as a child; use `imageBackground` to paint the same resource behind a container.

### Parent scope

An image has no children. It retains a copy of the pixels independent of the mapped Minecraft resource.

<details><summary>Component tree</summary>

```text
`- Stack [Size(width=64, height=64), Background(color=0xFF000000), StackContentAlignment(alignment=Center)]
  `- Image [Size(width=32, height=32)]
```

</details>

64 by 64 PNG, 64 by 64 logical viewport at GUI scale 1. [Image verification](#image-verification).

<a id="canvas"></a>

## Canvas

![Canvas example](../components/canvas.png)

`Canvas` shows CPU frames or native drawing from an external renderer. Your application decodes and draws each frame. Strata places the canvas and manages its attachment to the source.

[API reference](https://strata.s7a.dev/api/api/dev.s7a.strata.component/-canvas.html)

```kotlin
import dev.s7a.strata.component.Canvas
import dev.s7a.strata.component.Stack
import dev.s7a.strata.component.canvasSource
import dev.s7a.strata.geometry.IntSize
import dev.s7a.strata.layout.Alignment
import dev.s7a.strata.modifier.Modifier
import dev.s7a.strata.modifier.background
import dev.s7a.strata.modifier.size
import dev.s7a.strata.render.ArgbColor
import dev.s7a.strata.render.createDrawImage
import dev.s7a.strata.ui.UiDefinition

/**
 * Builds a self-contained CPU Canvas showcase with immutable, independently known source texels.
 *
 * Construction runs on the screen owner thread and creates no source subscription or native resource.
 * The one-shot definition owns its source description, while its retained canvas later owns the attachment binding.
 *
 * @return an unevaluated definition stretching a four-by-two CPU image into a 64 by 32 logical rectangle.
 */
internal fun createCanvasShowcaseScreenDefinition(): UiDefinition {
    val image =
        createDrawImage(
            IntSize(4, 2),
            intArrayOf(
                0xFF4CC9F0.toInt(),
                0xFF4361EE.toInt(),
                0xFF7209B7.toInt(),
                0xFFF72585.toInt(),
                0xFF90BE6D.toInt(),
                0xFFF9C74F.toInt(),
                0xFFF8961E.toInt(),
                0x80F94144.toInt(),
            ),
        )
    val source = canvasSource(image)
    return UiDefinition("Canvas showcase") {
        Stack(
            modifier =
                Modifier
                    .size(96, 64)
                    .background(ArgbColor(0xFF000000.toInt())),
            contentAlignment = Alignment.Center,
        ) {
            Canvas(source, size = IntSize(64, 32))
        }
    }
}
```

### Modifiers

Set a positive logical `size`. Nearest sampling stretches the source to the allocation. A change in pixel dimensions repaints that area without resizing it. Canvas ignores input by default. `onCapturedPointerEvent` forwards unclamped local logical coordinates. Add focus and keyboard modifiers if the application needs them.

### Parent scope

A canvas has no children. Each attachment observes the source and leaves ownership with the caller. Native factories require the matching runtime. Portable capture needs a snapshot with the same generation and extent as the displayed frame.

<details><summary>Component tree</summary>

```text
`- Stack [Size(width=96, height=64), Background(color=0xFF000000), StackContentAlignment(alignment=Center)]
  `- Canvas [Size(width=64, height=32)]
```

</details>

96 by 64 PNG, 96 by 64 logical viewport at GUI scale 1. [Image verification](#image-verification).

<a id="tiled-image"></a>

## TiledImage

![TiledImage example](../components/tiled-image.png)

TiledImage displays maps, scans, or schematics from independently revisioned immutable tiles, observing only a bounded visible set and coarser fallbacks.

[API reference](https://strata.s7a.dev/api/api/dev.s7a.strata.component/-tiled-image.html)

```kotlin
import dev.s7a.strata.component.PanZoomState
import dev.s7a.strata.component.Spacer
import dev.s7a.strata.component.Stack
import dev.s7a.strata.component.TiledImage
import dev.s7a.strata.component.TiledImageLevel
import dev.s7a.strata.component.TiledImageSource
import dev.s7a.strata.component.TiledImageTile
import dev.s7a.strata.component.TiledImageTileId
import dev.s7a.strata.geometry.DoubleOffset
import dev.s7a.strata.geometry.IntSize
import dev.s7a.strata.geometry.LongRect
import dev.s7a.strata.layout.Alignment
import dev.s7a.strata.modifier.Modifier
import dev.s7a.strata.modifier.background
import dev.s7a.strata.modifier.panZoom
import dev.s7a.strata.modifier.size
import dev.s7a.strata.render.ArgbColor
import dev.s7a.strata.render.createDrawImage
import dev.s7a.strata.state.StateRevision
import dev.s7a.strata.state.StateSnapshot
import dev.s7a.strata.state.StateSource
import dev.s7a.strata.state.StateSubscription
import dev.s7a.strata.ui.UiDefinition

/**
 * Builds a deterministic tiled raster from twelve independently reusable immutable images.
 *
 * The source remains authoritative for tile state, the pan-and-zoom state owns only the viewport transform, and the marker remains a fixed logical size while following one content coordinate.
 *
 * @param navigation caller-owned transform used by the showcase and loaded cache verification.
 * @param markerPositions externally owned marker coordinates committed independently from tile revisions.
 * @return one-shot definition containing a 4 by 3 tile map and one content-position overlay.
 */
internal fun createTiledImageShowcaseScreenDefinition(
    navigation: PanZoomState = PanZoomState(),
    markerPositions: StateSource<DoubleOffset> = fixedTiledImageShowcaseMarker(),
): UiDefinition {
    val source = createTiledImageShowcaseSource()
    return UiDefinition("Tiled image showcase") {
        Stack(
            modifier = Modifier.size(112, 88).background(ArgbColor(0xFF000000.toInt())),
            contentAlignment = Alignment.Center,
        ) {
            TiledImage(
                source = source,
                state = navigation,
                size = IntSize(96, 72),
                modifier = Modifier.panZoom(navigation),
            ) {
                Spacer(
                    Modifier
                        .size(7, 7)
                        .background(ArgbColor(0xFFFFFFFF.toInt()))
                        .atContentPosition(markerPositions),
                )
            }
        }
    }
}

private fun fixedTiledImageShowcaseMarker(): StateSource<DoubleOffset> =
    StateSource {
        StateSubscription(StateSnapshot(StateRevision(0L), DoubleOffset(32.0, 24.0))) {}
    }

private fun createTiledImageShowcaseSource(): TiledImageSource {
    val tileSize = IntSize(16, 16)
    val colors =
        listOf(
            0xFF1B4965.toInt(),
            0xFF2C7DA0.toInt(),
            0xFF468FAF.toInt(),
            0xFF61A5C2.toInt(),
            0xFF2D6A4F.toInt(),
            0xFF40916C.toInt(),
            0xFF52B788.toInt(),
            0xFF74C69D.toInt(),
            0xFF7F5539.toInt(),
            0xFF9C6644.toInt(),
            0xFFB08968.toInt(),
            0xFFDDB892.toInt(),
        )
    val tiles =
        colors
            .mapIndexed { index, color ->
                val id = TiledImageTileId(level = 0, column = (index % 4).toLong(), row = (index / 4).toLong())
                val image = createDrawImage(tileSize, IntArray(tileSize.width * tileSize.height) { color })
                id to
                    StateSource<TiledImageTile> {
                        StateSubscription(
                            StateSnapshot(StateRevision(0L), TiledImageTile.Ready(image)),
                        ) {}
                    }
            }.toMap()
    return object : TiledImageSource {
        override val bounds: LongRect = LongRect(0L, 0L, 64L, 48L)
        override val levels: List<TiledImageLevel> = listOf(TiledImageLevel(tileSize, contentUnitsPerPixel = 1L))

        override fun tile(id: TiledImageTileId): StateSource<TiledImageTile> = requireNotNull(tiles[id]) { "The showcase source does not contain tile $id." }
    }
}
```

### Modifiers

Set a positive preferred `size` for the clipped viewport, keep navigation in caller-owned `PanZoomState`, and compose `panZoom(state)` when direct drag and wheel navigation is wanted. `PanZoomFit.Contain` or `Cover` defines zoom one; ordinary paint and semantics modifiers apply to the viewport without changing tile identities.

### Parent scope

`TiledImageScope.atContentPosition` anchors fixed-size children using fixed or source-backed coordinates. Marker movement changes placement without changing tile identities. The source fixes bounds and levels; attachment replacement or detach closes observations, not the source.

<details><summary>Component tree</summary>

```text
`- Stack [Size(width=112, height=88), Background(color=0xFF000000), StackContentAlignment(alignment=Center)]
  `- TiledImage [Size(width=96, height=72)]
    `- Spacer [Size(width=7, height=7), Background(color=0xFFFFFFFF), TiledImageContentPosition(x=32.0, y=24.0, alignment=Center)]
```

</details>

112 by 88 PNG, 112 by 88 logical viewport at GUI scale 1. [Image verification](#image-verification).

<a id="slot"></a>

## Slot

![Slot example](../components/slot.png)

A `Slot` uses Minecraft's 18 by 18 hit region and 24 by 24 back-item-front highlight order. A bound slot reads the current `ItemStack` and sends interactions through the active container menu.

[API reference](https://strata.s7a.dev/api/api/dev.s7a.strata.component/-slot.html)

```kotlin
import dev.s7a.strata.component.Slot
import dev.s7a.strata.component.Stack
import dev.s7a.strata.layout.Alignment
import dev.s7a.strata.modifier.Modifier
import dev.s7a.strata.modifier.background
import dev.s7a.strata.modifier.size
import dev.s7a.strata.render.ArgbColor
import dev.s7a.strata.ui.UiDefinition

/**
 * Builds a deterministic unbound Slot showcase without depending on a player or container menu.
 *
 * The capture pointer targets the centered Slot so its profile highlight layers make the otherwise-empty hit region visible.
 *
 * @return one-shot definition containing one empty, highlightable Slot centered in the complete frame.
 */
internal fun createSlotShowcaseScreenDefinition(): UiDefinition =
    UiDefinition("Slot showcase") {
        Stack(
            modifier =
                Modifier
                    .size(64, 64)
                    .background(ArgbColor(0xFF000000.toInt())),
            contentAlignment = Alignment.Center,
        ) {
            Slot()
        }
    }
```

### Modifiers

A native item needs a live binding and at least 18 by 18 pixels. Smaller or unavailable slots skip native drawing and input. `Slots.playerInventory(index)` selects player storage. `Slots.container(index)` addresses logical storage in a chest, ender chest, furnace or custom menu. Use `Slots.activeMenu(index)` for a raw menu index. The portable overload accepts custom content.

### Parent scope

`Slot` is a member extension on the active `UiScope`. Its optional callback emits at most one 16 by 16 content root, while its bound overload obtains the version platform implicitly and retains no public Minecraft type.

<details><summary>Component tree</summary>

```text
`- Stack [Size(width=64, height=64), Background(color=0xFF000000), StackContentAlignment(alignment=Center)]
  `- Slot [SlotHighlightable(value=true), Size(width=18, height=18)]
```

</details>

64 by 64 PNG, 64 by 64 logical viewport at GUI scale 1. [Image verification](#image-verification).

<a id="player-head"></a>

## PlayerHead

![PlayerHead example](../components/player-head.png)

`PlayerHead` uses face-then-hat rendering. `PlayerHeadScale` draws each skin texel at an integer scale. The deprecated size overload can interpolate between texels.

[API reference](https://strata.s7a.dev/api/api/dev.s7a.strata.component/-player-head.html)

```kotlin
import dev.s7a.strata.component.PlayerHead
import dev.s7a.strata.component.PlayerHeadScale
import dev.s7a.strata.component.PlayerSkinSource
import dev.s7a.strata.component.Stack
import dev.s7a.strata.layout.Alignment
import dev.s7a.strata.modifier.Modifier
import dev.s7a.strata.modifier.background
import dev.s7a.strata.modifier.size
import dev.s7a.strata.render.ArgbColor
import dev.s7a.strata.ui.UiDefinition

/**
 * Builds a self-contained PlayerHead showcase from a caller-selected skin source.
 *
 * @param skin player identity lookup or immutable 64 by 64 skin source rendered by PlayerHead itself.
 * @return one-shot definition containing the complete 24 by 24 face and hat layers inside a minimal canvas.
 */
internal fun createPlayerHeadShowcaseScreenDefinition(
    skin: PlayerSkinSource,
): UiDefinition =
    UiDefinition("Player head") {
        Stack(
            modifier = Modifier.size(64, 64).background(ArgbColor(0xFF000000.toInt())),
            contentAlignment = Alignment.Center,
        ) {
            PlayerHead(source = skin, scale = PlayerHeadScale(3))
        }
    }
```

### Modifiers

Use `PlayerHeadScale(1)` for an 8 by 8 head, or a larger positive factor. Apply ordinary placement modifiers around it.

### Parent scope

`Pixels` retains a detached skin. `CurrentPlayer`, `Name`, and `Uuid` defer asynchronous lookup to attachment, which owns its release.

<details><summary>Component tree</summary>

```text
`- Stack [Size(width=64, height=64), Background(color=0xFF000000), StackContentAlignment(alignment=Center)]
  `- PlayerHead [Size(width=24, height=24)]
```

</details>

64 by 64 PNG, 64 by 64 logical viewport at GUI scale 1. [Image verification](#image-verification).

<a id="loading-indicator"></a>

## LoadingIndicator

![LoadingIndicator example](../components/loading-indicator.png)

LoadingIndicator displays the profile's discrete loading animation using host frame time.

[API reference](https://strata.s7a.dev/api/api/dev.s7a.strata.component/-loading-indicator.html)

```kotlin
import dev.s7a.strata.component.LoadingIndicator
import dev.s7a.strata.component.Stack
import dev.s7a.strata.layout.Alignment
import dev.s7a.strata.modifier.Modifier
import dev.s7a.strata.modifier.background
import dev.s7a.strata.modifier.size
import dev.s7a.strata.render.ArgbColor
import dev.s7a.strata.ui.UiDefinition

/**
 * Builds the complete minimal LoadingIndicator showcase frame.
 */
internal fun createLoadingIndicatorShowcaseScreenDefinition(): UiDefinition =
    UiDefinition("Loading indicator") {
        Stack(
            modifier = Modifier.size(32, 24).background(ArgbColor(0xFF000000.toInt())),
            contentAlignment = Alignment.Center,
        ) {
            LoadingIndicator()
        }
    }
```

### Modifiers

Use layout modifiers for placement. The host clock drives the animation, so the application needs no timer.

### Parent scope

No children. The retained node invalidates only when its animation cell changes.

<details><summary>Component tree</summary>

```text
`- Stack [Size(width=32, height=24), Background(color=0xFF000000), StackContentAlignment(alignment=Center)]
  `- LoadingIndicator [Size(width=10, height=4)]
```

</details>

32 by 24 PNG, 32 by 24 logical viewport at GUI scale 1. [Image verification](#image-verification).

<a id="progress-bar"></a>

## ProgressBar

![ProgressBar example](../components/progress-bar.png)

`ProgressBar` uses the bundle border and separate partial and completed fills. The nine-slice sprites keep their two-pixel edges. The bar reports read-only progress to accessibility tools.

[API reference](https://strata.s7a.dev/api/api/dev.s7a.strata.component/-progress-bar.html)

```kotlin
import dev.s7a.strata.component.ProgressBar
import dev.s7a.strata.component.Stack
import dev.s7a.strata.layout.Alignment
import dev.s7a.strata.modifier.Modifier
import dev.s7a.strata.modifier.background
import dev.s7a.strata.modifier.size
import dev.s7a.strata.render.ArgbColor
import dev.s7a.strata.ui.UiDefinition

/**
 * Builds the complete minimal ProgressBar showcase frame.
 */
internal fun createProgressBarShowcaseScreenDefinition(): UiDefinition =
    UiDefinition("Progress bar") {
        Stack(
            modifier = Modifier.size(116, 28).background(ArgbColor(0xFF000000.toInt())),
            contentAlignment = Alignment.Center,
        ) {
            ProgressBar(progress = 0.62)
        }
    }
```

### Modifiers

Position the bar with layout modifiers. The active profile supplies the border and the two fill sprites.

### Parent scope

No children. The profile resolves resource-pack sprites before retaining their pixels.

<details><summary>Component tree</summary>

```text
`- Stack [Size(width=116, height=28), Background(color=0xFF000000), StackContentAlignment(alignment=Center)]
  `- ProgressBar [Size(width=100, height=12)]
```

</details>

116 by 28 PNG, 116 by 28 logical viewport at GUI scale 1. [Image verification](#image-verification).

## Image verification

Each PNG shows the full frame of its `UiDefinition` at the listed GUI scale.
The headless renderer draws it from Minecraft assets without starting Minecraft or creating a GPU context.
It preserves the original size and captures animations at time zero.
The separate in-game check accepts a complete frame from any supported animation phase.

The [headless render receipt](../components/headless-render.properties) records source, asset, viewport and image hashes.
The [native parity receipt](../evidence/minecraft-26.3-parity.properties) records comparisons with the running game.
[Documentation maintenance](../development/documentation.md) explains how to regenerate and check the images.
