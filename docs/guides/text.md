# Display and edit text

A waypoint can have a label on the map, an editable name and a longer page of notes.

| Goal | Control | What to supply |
| --- | --- | --- |
| Show a name or a description | [`Text`](#multiline-display) | A label, a [width constraint](layout.md#keep-a-button-visible-beside-a-long-name) and a wrapping policy for long text |
| Edit the name | [`TextField`](#single-line-editing) | One `TextFieldState` per independent draft |
| Write notes | [`TextArea`](#multiline-editing) | A `TextAreaState`, a bounded viewport and optionally a [scrollbar](scrolling.md#link-a-scrollbar) |

The [component gallery](../reference/components.md#text-and-editing) shows the rendered controls and the [API reference](https://strata.s7a.dev/api/) lists their overloads.
A resource pack can supply the [font](#selecting-a-font) and [editor frame](#input-appearance).
[Text style](#foreground-and-shadow) controls color and shadow.

## Check a value before displaying it

Create editor state once on the [UI owner](screens-and-state.md#own-component-state).
Use `trySetValue` for text arriving from storage or a network response.
In this example, only the notes editor accepts `A\r\nB`.

```kotlin
import dev.s7a.strata.component.TextAreaState
import dev.s7a.strata.component.TextFieldState

/** Checks length and newline handling without opening a screen. */
internal fun checkDrafts() {
    val name = TextFieldState("日🙂", maxLength = 3)
    val notes = TextAreaState(maxLength = 3)
    val input = "A\r\nB"

    check(name.trySetValue(input).not())
    check(name.value == "日🙂")
    check(notes.trySetValue(input))
    check(notes.value == "A\nB")
}
```

`日` takes one UTF-16 unit and `🙂` takes two.
The name already fits its limit exactly.
A line break is invalid in a name.
The notes editor first turns CRLF into one LF, so the same input fits in three units.
`trySetValue` returns true for valid input even if the accepted value equals the current text.
Rejected input leaves the previous value intact and sends no notification.
Assigning invalid text directly to `value` throws an exception.

## Single-line editing

Start with the [waypoint editor](screens-and-state.md#declare-and-open-a-screen).
Type a new name and press **Save** immediately.
Read `draft.value` inside the action to include the last committed character.
For an input method still composing a character, see [IME composition](#ime-composition).

The ordinary `TextField` is 200 by 20 logical pixels.
The explicit-size overload accepts a positive preferred size.
An allocation of at least 9 by 9 leaves room for text inside the frame.
Read and update `TextFieldState` on its execution owner.
Its `maxLength` is a positive number of UTF-16 code units, with a default of 32.
Programmatic construction or assignment rejects an oversized value, isolated surrogate, C0 control, DEL, NEL, line separator, paragraph separator, or the section-sign formatting marker.
Invalid assignments leave the previous value unchanged.

### Move the caret in Minecraft

Committed input uses the same character policy.
With only one UTF-16 unit left, the field consumes a supplementary character without inserting either surrogate.
Left, Right, Backspace and Delete move or delete one complete Unicode scalar at a time.
Home and End move to the string boundaries.
Pointer placement and horizontal scrolling use the selected font's measured advances and preserve scalar boundaries.
Editing follows logical scalar order, matching the native EditBox default formatter.
Display text and labels use the font backend's shaping and bidirectional ordering.

A visible character can contain several scalars.
The caret can move past a combining mark, variation selector or part of an emoji ZWJ sequence separately, and deletion can remove just that part.
The built-in editor does not provide selection ranges, clipboard commands, or word-navigation commands.
[Focused input modifiers](modifiers.md#keyboard-focus-and-text-input) can consume an event before the editor handles it.
The [browser host](../reference/web.md#editing-and-focus) delegates selection and clipboard behavior to native editors.

## Multiline display

Use `Text("Camp")` for the map label.
For a two-line preview of a note, pass `TextLayout.Multiline(maxLines = 2, overflow = TextOverflow.Ellipsis)` and constrain the width.
The [notes example](#give-two-editors-independent-scroll-positions) shows both forms.

Default `Text` and `TextLayout.SingleLine` request the natural size of one line.
A larger allocation leaves the text at its start.
A smaller allocation clips the visible glyphs without shortening the semantic label.
This also applies when text grows after an update or a parent gives it a smaller slot.
Each hard break character, including those in a translation, displays as a space in single-line text.
Use `TextLayout.Multiline` to start new lines and measure against the parent's available width.
CRLF counts as one break in multiline text.
The original `UiText` remains the semantic label even when some lines are hidden.

| Wrap policy | Behavior |
| --- | --- |
| `TextWrap.None` | Hard breaks only. |
| `TextWrap.Character` | Wrap at Unicode scalar boundaries. |
| `TextWrap.Word` | Prefer breakable whitespace, then fall back to scalars for overlong segments. |

`TextWrap.Word` preserves whitespace and insertion offsets and skips nonbreaking spaces when looking for preferred breaks.
It uses no language-specific line-breaking rules.

Each line is nine logical pixels high, with non-negative `lineSpacing` between lines.
`maxLines` limits the number of visible lines.
`TextOverflow.Clip` clips to the viewport and `Ellipsis` adds `...` only when it fits.
Natural text preserves glyph overhang.
Constrained text clips at its actual viewport, with no lines visible at zero height.
If the ink on the other axis spans more than a single integer rectangle can represent, the clip preserves the non-negative part of the viewport first.

## Multiline editing

Use `TextArea` for an editable multiline value, such as composing a message or writing notes.
It shares the display line-breaking primitive but keeps editing in logical scalar order.
`TextAreaState` belongs to its execution owner, with a positive UTF-16 `maxLength` defaulting to 32,767.
Its committed value normalizes CRLF, CR, VT, FF, NEL, line separator, and paragraph separator to LF before applying that limit.
Other C0 controls, DEL, isolated surrogates, and the section-sign formatting marker are rejected atomically.

### Size the editor and its scrollbar

Choose `TextAreaViewport.Lines(width, lines)` for a positive outer width and visible row count, or `TextAreaViewport.Size(IntSize(...))` for an explicit outer size.
The Minecraft frame has four-pixel insets on each side, so the Lines height is `8 + 9 * lines + lineSpacing * (lines - 1)`.
The requested size is constrained by the parent.
When the allocation leaves no room inside the frame, the editor keeps its value and draws only the frame.
Extreme row counts saturate at the logical coordinate limit.
Minecraft reduces unrepresentable gaps in editable documents so the last caret remains reachable.
Line boxes use the same nine-pixel logical height even when a custom glyph's ink extends beyond them.

`TextAreaState` keeps one `ScrollState` for its lifetime.
An external `Scrollbar(state.scrollState)` follows the same position.
While attached, the editor supplies the scroll geometry and the application can still change or observe the position.

Editors sharing a `TextAreaState` or `TextFieldState` see the same committed edits.
Each keeps its own caret, focus and unfinished composition.
Each multiline editor also clamps the shared vertical offset to its own visible range.
Immutable descriptions can be reused after detach because they retain neither the live editor nor the host callback.

### Give two editors independent scroll positions

Create separate `TextAreaState()` values for `message` and `notes` on the UI owner.
Pass them with a font your pack provides, such as `ResourceId("minecraft", "default")`, to this [compiled example](../../integration/api/src/main/kotlin/dev/s7a/strata/integration/consumer/ApiOnlyMultilineTextScreen.kt).
Use a viewport large enough to show both rows.

```kotlin
import dev.s7a.strata.component.Column
import dev.s7a.strata.component.Row
import dev.s7a.strata.component.Scrollbar
import dev.s7a.strata.component.Text
import dev.s7a.strata.component.TextArea
import dev.s7a.strata.component.TextAreaState
import dev.s7a.strata.component.TextAreaViewport
import dev.s7a.strata.geometry.IntSize
import dev.s7a.strata.modifier.Modifier
import dev.s7a.strata.modifier.height
import dev.s7a.strata.modifier.width
import dev.s7a.strata.resource.ResourceId
import dev.s7a.strata.text.TextLayout
import dev.s7a.strata.text.TextOverflow
import dev.s7a.strata.text.TextWrap
import dev.s7a.strata.text.UiText
import dev.s7a.strata.ui.UiDefinition

/**
 * Creates a one-shot screen with independent message and notes editors.
 * Supply distinct caller-owned states created on the host thread and a pack containing [font].
 */
internal fun multilineTextScreen(
    message: TextAreaState,
    notes: TextAreaState,
    font: ResourceId,
): UiDefinition =
    UiDefinition("Multiline text") {
        Column(spacing = 6) {
            Text(UiText.Literal("日本語\n한국어 🙂"), TextLayout.Multiline(), modifier = Modifier.width(240))
            Text("Message composition", TextLayout.SingleLine, font)
            Row(spacing = 4) {
                TextArea(message, TextAreaViewport.Lines(width = 240, lines = 4), font)
                Scrollbar(message.scrollState, modifier = Modifier.height(44))
            }
            Text(UiText.Literal("Notes\nメモ"), TextLayout.Multiline(maxLines = 2, overflow = TextOverflow.Ellipsis), font)
            Text("Independent scrolling", TextLayout.SingleLine)
            Row(spacing = 4) {
                TextArea(notes, TextAreaViewport.Size(IntSize(240, 96)), wrap = TextWrap.None, lineSpacing = 1)
                Scrollbar(notes.scrollState, modifier = Modifier.height(96))
            }
        }
    }
```

1. Enter five short lines in **Message composition**. The first editor shows four lines at a time.
2. Drag its scrollbar back up. The **Independent scrolling** viewport stays in place.
3. Type a line wider than the second editor. Its unwrapped text pans horizontally to keep the caret visible.
4. Press **Tab** to move focus. The editors keep their individual drafts.

### Navigate a document in Minecraft

Enter inserts LF.
Left and Right traverse scalar positions and both visual sides of a soft-wrap boundary.
Home and End move to the edges of the current visual line.
Hold Control or Super with either key to reach a document edge.
Up, Down, PageUp, and PageDown preserve the preferred horizontal column, with page movement based on the current viewport and line spacing.
Pointer placement follows the current scrolled layout and preserves the selected side of a soft-wrap boundary.
Tab moves focus without inserting a tab character.
Focused handlers may consume Tab before [automatic traversal](modifiers.md#keyboard-focus-and-text-input).

The wheel and external `ScrollState` writes move the viewport.
When input moves the caret or IME caret, the viewport follows it.
With `TextWrap.None`, the editor pans horizontally within the content bounds and resets that position when editor state ownership changes.
Word and character wrapping keep the horizontal position at zero.
`TextArea` paints the frame first, then clips text to the inner viewport.

Accessibility information includes `SemanticsRole.TextArea`, the committed content in `Semantics.value` and the disabled state.
The semantics API currently exposes no typed edit or focus actions.

## IME composition

When composing a name, check that the unfinished characters appear at the caret while the saved value still contains only committed text.
Confirm the input before saving.
The [composition tests](../../runtime/minecraft/src/test/kotlin/dev/s7a/strata/runtime/minecraft/MinecraftTextAreaCompositionTest.kt) cover changes to the draft while an editor has focus.

During composition, the editor draws preedit text at the committed cursor using the supplied UTF-16 caret and focused block.
Preedit text stays out of `TextFieldState.value` and `TextAreaState.value` until the editor receives committed character events.
`TextArea` checks the complete normalized composition against `maxLength`.
Invalid or oversized TextArea preedit leaves the previous composition, cursor, layout, and scroll unchanged.
Malformed surrogate boundaries are rejected.
An empty or cleared native preedit event removes the composition.
Losing focus, detaching, disabling the editor or changing its value externally also clears it.
Changing TextArea's viewport, font, style, wrapping, or frame alone preserves the current composition.

Minecraft 26.1 through 26.3 activate Minecraft's existing text-input mode for focused targets whose `FocusTargetNode.requiresTextInput` capability is true.
Enabled `TextField` and `TextArea` components supply this capability.
Passive observers keep the default value of false.
Strata neither reproduces Minecraft's native IME popup nor positions the operating system's candidate window.
Adapters that expose only committed characters gain no new IME hooks.
[UI sessions](../development/ui-sessions.md) describes input delivery and [manual OS IME verification](../development/build.md#manual-os-ime-verification) covers native behavior.

## Selecting a font

Text can contain Japanese, Korean and supplementary Unicode characters such as emoji when the selected resource pack supplies the glyphs.
The active profile supplies both metrics and pixels, so the same font choice controls layout and drawing.
Strata does not add an operating-system font, color-emoji or ZWJ-sequence renderer.

Pass `font = ResourceId("example", "body")` to `Text`, `TextField`, or `TextArea` to select `assets/example/font/body.json` from the resource pack.
The ID resolves a pack font definition.
Operating-system family names and direct TTF paths are unsupported.
Without an explicit selection, the requested font is `minecraft:default`.
`TextStyle` still chooses the component's color and shadow treatment independently of its font.
Use the component style and explicit font wrappers for formatting.
Legacy section-sign codes are unsupported.

Use `UiText.withFont` when the font belongs to a reusable label or one part of `UiText.concat`.
Children inherit the selected font unless they provide their own `withFont`.
The innermost wrapper takes precedence over outer wrappers and the `Text` font argument.
Shaping, bidirectional ordering, and multiline layout preserve the selected fonts.

Create the state on the host thread and supply a pack containing `example:body`, or pass another font ID.
This [compiled API-only example](../../integration/api/src/main/kotlin/dev/s7a/strata/integration/consumer/ApiOnlyUnicodeTextScreen.kt) shows both label and editor selection.

```kotlin
import dev.s7a.strata.component.Column
import dev.s7a.strata.component.Text
import dev.s7a.strata.component.TextField
import dev.s7a.strata.component.TextFieldState
import dev.s7a.strata.resource.ResourceId
import dev.s7a.strata.text.UiText
import dev.s7a.strata.text.withFont
import dev.s7a.strata.ui.UiDefinition

/**
 * Creates a one-shot screen with caller-owned [state] created on the host thread.
 * The active resource pack must supply [font].
 */
internal fun unicodeTextScreen(
    state: TextFieldState,
    font: ResourceId = ResourceId("example", "body"),
): UiDefinition {
    val heading = UiText.Literal("日本語 한국어 🙂").withFont(font)
    return UiDefinition("Unicode text") {
        Column(spacing = 6) {
            Text(heading)
            Text("同じフォント / 같은 글꼴", font = font)
            TextField(state, font = font)
        }
    }
}
```

The existing overloads without a font argument remain available, including the fixed-size and explicit-size `TextField` forms.
No font objects or rendering implementation are needed in application declarations.
See [Font resources](fonts.md) for profile snapshots, offline resource loading, and native backend configuration.

The printable-ASCII compatibility profile uses the same table for every font selection and paints one `?` for each unavailable Unicode scalar.
Wrapping, cursor movement and hit testing use the same advances, while editing and semantics keep the Unicode value.

Fabric resolves translations and their typed arguments using the active client language each time the declaration runs.
For translations without a resolver the common Minecraft runtime uses the declared literal fallback or key.
Minecraft displays the legacy formatting marker as a replacement character instead of interpreting inline formatting.
Opaque leaves or native text graphs exceeding 64 levels of nesting or 65,536 parts and argument visits use a replacement character.
Composite labels that exceed 65,536 visited parts or 1,048,576 UTF-16 units resolve to a single replacement character.
Nesting beyond 64 levels flattens the semantic label while preserving the effective fonts in the display text.

## Foreground and shadow

`TextStyle` is an immutable value shared by `Text`, `TextField`, and `TextArea`.
Keep `TextStyle.Normal`, `Inactive`, `ContainerLabel`, or `TextField` for the standard Minecraft palettes, or use `copy` to change one part.
For example, `Text("Search guidance", style = TextStyle.Inactive.copy(shadow = null))` draws muted gray glyphs without offset shadow pixels or a background overlay.
The [compiled style example](../../integration/api/src/main/kotlin/dev/s7a/strata/integration/consumer/ApiOnlyTextStyleScreen.kt) includes single-line and multiline text and independently styled editors.

`color` takes a straight `ArgbColor`, including alpha.
For a disabled editor, `disabledColor` overrides the foreground if supplied.
Otherwise both states use `color`.

`TextShadow.Automatic` divides the effective foreground's RGB channels by four and preserves alpha.
For a fixed tint, choose `TextShadow.Color(ArgbColor(...))`.
Either option keeps the renderer's usual glyph shadow offset.
A null `shadow` omits the shadow.
The shadow policy applies in both states, so `TextStyle.TextField.copy(shadow = null)` disables both enabled and disabled shadows.
Style changes do not select fonts or change logical text metrics, clipping, or semantic labels.

Both Web themes use these text colors and a one-CSS-pixel shadow offset.
The Native theme uses a dark default background for white text and keeps browser fonts and native controls.
Font pixels and geometry can therefore differ from Minecraft's.

## Input appearance

To give a `TextField` or `TextArea` a light or colored frame, supply `TextInputAppearance.Custom` with normal, focused and disabled nine-slice images, a caret color and a composition underline color.
`TextStyle.ContainerLabel` gives a light frame dark glyphs without changing the font.

Create the immutable images, appearance and editing state outside the declaration.
For a changing theme, wrap the editor in [`Observe`](../../skills/strata/references/patterns.md#choose-the-smallest-reactive-boundary).
Replacing the appearance repaints without remeasurement and keeps focus, composition and scrolling intact.
A native upload may still be necessary.

Each image needs a nonempty center after removing its border.
Custom centers stretch and transparent pixels reveal the background.
If any image is unavailable or a border consumes the entire center, Minecraft uses its default editor frame.
Padding and glyph metrics do not change.
A background modifier cannot replace the editor's own frame.
Omit appearance or select `TextInputAppearance.Default` to keep the profile frame and default decorations.

## Rendering density

GUI scale affects the physical detail available to each glyph.
Use a larger Minecraft GUI scale or headless output scale when small glyphs lose fine strokes.
Both renderers sample the original font resources at the final output density.
Enlarging a rendered image cannot recover omitted detail.
The text component previews use scale 2 without changing their logical viewport.

## Compatibility and verification

Glyph coverage and native rendering depend on the selected resources and target contract.
The [font guide](fonts.md) describes offline configuration and numeric boundaries, and [font verification](../development/font-verification.md#acceptance-evidence) defines the evidence needed for native equality claims.
Custom `UiText` visitors must follow the [source compatibility contract](../reference/element-spi.md#source-compatibility).
