# Display and edit text

A waypoint needs a name the player can edit, a label on the map and perhaps a page of notes.
Choose the control by what the player can change.

| Goal | Control | What to supply |
| --- | --- | --- |
| Show a name or a description | [`Text`](#multiline-display) | A label, a [width constraint](layout.md#keep-a-button-visible-beside-a-long-name) and a wrapping policy for long text |
| Edit the name | [`TextField`](#single-line-editing) | One `TextFieldState` per independent draft |
| Write notes | [`TextArea`](#multiline-editing) | A `TextAreaState`, a bounded viewport and optionally a [scrollbar](scrolling.md#link-a-scrollbar) |

See the [rendered controls](../reference/components.md#text-and-editing) or [look up an overload](https://gh.s7a.dev/strata/).
For a resource pack, choose a [font](#selecting-a-font), [text style](#foreground-and-shadow) and [editor frame](#input-appearance).

## Check a value before displaying it

Create editor state once on the [UI owner](screens-and-state.md#own-component-state).
Use `trySetValue` for text arriving from storage or a network response.
Run this example on the same owner to see how the two editors treat the same input.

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
The explicit-size overload accepts a positive preferred size. Allocations at least 9 by 9 leave room for a text viewport inside the frame.
Read and update `TextFieldState` on its execution owner.
Its `maxLength` is a positive number of UTF-16 code units, with a default of 32.
Programmatic construction or assignment rejects an oversized value, isolated surrogate, C0 control, DEL, NEL, line separator, paragraph separator, or the section-sign formatting marker.
Invalid assignments leave the previous value unchanged.

### Move the caret in Minecraft

Committed input uses the same character policy.
When only one UTF-16 unit remains, a supplementary character is consumed without inserting either surrogate.
The field never truncates a committed Unicode scalar to fit.
Left, Right, Backspace, and Delete move or delete one Unicode scalar at a time; Home and End move to the string boundaries.
Pointer placement and horizontal scrolling use the selected font's measured advances and preserve scalar boundaries.
Editable text stays in logical scalar order, matching the native EditBox default formatter; display text and labels use the font backend's shaping and bidirectional ordering.

Scalar editing is not grapheme-cluster editing.
A combining mark, variation selector, or part of an emoji ZWJ sequence can therefore be moved over or deleted separately.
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
The original UiText remains the semantic label even when presentation omits content.

| Wrap policy | Behavior |
| --- | --- |
| `TextWrap.None` | Hard breaks only. |
| `TextWrap.Character` | Wrap at Unicode scalar boundaries. |
| `TextWrap.Word` | Prefer breakable whitespace, then fall back to scalars for overlong segments. |

Word wrapping is not a language-specific line-breaking engine.
Nonbreaking spaces are not preferred breaks; whitespace and insertion offsets are preserved.
Lines have a nine-pixel logical height plus non-negative `lineSpacing` between them.
`maxLines` limits visible lines; `TextOverflow.Clip` clips to the viewport, and `Ellipsis` adds `...` only when it fits.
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

The state owns one stable `ScrollState` for its lifetime.
Link an optional external `Scrollbar(state.scrollState)` to that position; the editor owns the geometry while attached, while application scroll writes and other observers remain independent.
Multiple editors may share a `TextAreaState` or `TextFieldState`.
Edits update every live view, with a separate caret, focus and uncommitted composition for each.
Each multiline view clamps the shared vertical offset to its own visible range.
Immutable element descriptions do not retain a live editor or host callback and can be reused after detach; independent states permit independent simultaneous editors.

### Give two editors independent scroll positions

Create separate `TextAreaState()` values for `message` and `notes` on the UI owner.
Pass them with a font your pack provides, such as `ResourceId("minecraft", "default")`, to this [compiled example](../../integration/api/src/main/kotlin/dev/s7a/strata/integration/consumer/ApiOnlyMultilineTextScreen.kt).
Use a viewport large enough to show both rows.
This example creates two distinct documents on the host thread.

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
Home and End select the current visual line edges; Control or Super selects the document edges.
Up, Down, PageUp, and PageDown preserve the preferred horizontal column, with page movement based on the current viewport and line spacing.
Pointer placement follows the current scrolled layout and preserves the selected side of a soft-wrap boundary.
Tab remains focus navigation rather than inserting a tab character.
Focused handlers may consume Tab before [automatic traversal](modifiers.md#keyboard-focus-and-text-input).

Vertical wheel movement and external ScrollState writes change the current viewport.
Input-driven caret or IME-caret movement follows the caret; `TextWrap.None` additionally pans horizontally, with horizontal position clamped to current content and reset when editor state ownership changes.
Word and Character wrapping keep horizontal position at zero.
TextArea clips content to its inner viewport after painting its frame.

The semantic role is `SemanticsRole.TextArea`, its committed content is `Semantics.value`, and disabled state is explicit.
The current semantics API does not expose typed accessibility edit or focus actions; role and value reporting alone does not implement those actions.

## IME composition

When composing a name, check that the unfinished characters appear at the caret while the saved value still contains only committed text.
Confirm the input before saving.
The [composition tests](../../runtime/minecraft/src/test/kotlin/dev/s7a/strata/runtime/minecraft/MinecraftTextAreaCompositionTest.kt) cover changes to the draft while an editor has focus.

A delivered preedit event is displayed inline at the committed cursor, with its supplied UTF-16 caret and focused block.
Preedit text is temporary presentation state and does not enter `TextFieldState.value` until committed character events arrive.
TextArea applies the same separation to `TextAreaState.value` and bounds the complete normalized composed value by its state's maxLength.
Invalid or oversized TextArea preedit leaves the previous composition, cursor, layout, and scroll unchanged.
Malformed surrogate boundaries are rejected.
An empty or cleared native preedit event removes the composition; focus loss, detachment, disabling, and external value changes also clear it.
Changing TextArea's viewport, font, style, wrapping, or frame alone preserves the current composition.

Minecraft 26.1 through 26.3 activate Minecraft's existing text-input mode for focused targets whose `FocusTargetNode.requiresTextInput` capability is true.
Enabled `TextField` and `TextArea` components supply this capability; passive input observers keep its default false value.
It does not reproduce Minecraft's native IME popup, position the operating system's candidate window, or install new platform IME hooks on adapters that expose only committed characters.
For implementation and verification boundaries, see [UI sessions](../development/ui-sessions.md) and [manual OS IME verification](../development/build.md#manual-os-ime-verification).

## Selecting a font

Text can contain Japanese, Korean and supplementary Unicode characters such as emoji when the selected resource pack supplies the glyphs.
The active profile supplies both metrics and pixels, so the same font choice controls layout and drawing.
Strata does not add an operating-system font, color-emoji or ZWJ-sequence renderer.

Pass `font = ResourceId("example", "body")` to `Text`, `TextField`, or `TextArea` to select `assets/example/font/body.json` from the resource pack.
The ID names a font definition, not an operating-system font family or a direct TTF file.
Without an explicit selection, the requested font is `minecraft:default`.
`TextStyle` still chooses the component's color and shadow treatment independently of its font.
Legacy section-sign formatting codes remain unsupported; use the component style and explicit font wrappers instead.

Use `UiText.withFont` when the font belongs to a reusable label or one part of `UiText.concat`.
Font selection is inherited through composition: a nested `withFont` takes precedence over an outer wrapper or the `Text` font argument.
An outer selection does not overwrite an explicitly styled child.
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
Fabric resolves translations and their typed arguments with the active client language during declaration.
A later declaration samples the language again.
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

Set `color` to a straight `ArgbColor`, including alpha.
Set `shadow` to null to omit shadow drawing, leave `TextShadow.Automatic` to darken the effective foreground's RGB channels by a factor of four while preserving alpha, or select `TextShadow.Color(ArgbColor(...))` for a fixed shadow tint.
The renderer retains its ordinary glyph shadow offset.
An optional `disabledColor` replaces the foreground only when an editor is disabled; null uses `color` in both states.
The shadow policy applies in both states, so `TextStyle.TextField.copy(shadow = null)` disables both enabled and disabled shadows.
Style changes do not select fonts or change logical text metrics, clipping, or semantic labels.

Both Web themes use these text colors and a one-CSS-pixel shadow offset.
The Native theme uses a dark default root background so the standard white foreground remains readable; it retains browser fonts and native controls.
This color contract does not imply matching browser and Minecraft font pixels or geometry.

## Input appearance

Use `TextInputAppearance.Custom` on standard TextField or TextArea for a light or colored editor.
Supply normal, focused, and disabled nine-slice frames, a caret color, and a composition underline color.
Use `TextStyle.ContainerLabel` for dark glyphs on light frames; font selection remains independent.

Keep immutable images, appearance, and editing state outside reevaluation.
Use a narrow Observe for theme changes: replacing appearance repaints without remeasurement or loss of focus, composition, or scroll, though native upload may still be required.
See the [compiled reactive example](../../skills/strata/references/patterns.md#choose-the-smallest-reactive-boundary).

Each image needs a nonempty center after removing its border.
Custom centers stretch and transparent pixels reveal the background.
If any image is unavailable or a border consumes the entire center, Minecraft uses its default editor frame.
Padding and glyph metrics do not change.
A background modifier cannot replace the editor's own frame.
Omit appearance or select `TextInputAppearance.Default` to keep the profile frame and default decorations.

## Rendering density

GUI scale affects the physical detail available to each glyph.
Use a larger Minecraft GUI scale or headless output scale when small glyphs lose fine strokes.
Both renderers sample original font resources at the final output density; enlarging an already rendered image cannot recover omitted detail.
The text component previews use scale 2 without changing their logical viewport.

## Compatibility and verification

Glyph coverage and native rendering depend on the selected resources and target contract.
The [font guide](fonts.md) describes offline configuration and numeric boundaries, and [font verification](../development/font-verification.md#acceptance-evidence) defines the evidence needed for native equality claims.
Custom `UiText` visitors must follow the [source compatibility contract](../reference/element-spi.md#source-compatibility).
