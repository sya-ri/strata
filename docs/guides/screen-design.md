# Designing a screen that fits the game

At a smith's bench, a player wants to know which tool will change, how many levels the repair costs and whether they can afford it.
Where those details fit depends on the screen already open and the active resource pack.

## Write a brief someone else can use

A short brief can tell another author what the player knows, what the host already draws and which values can change while the screen is open.

> At the smith's bench, ask whether to repair an iron pickaxe for three levels.
> Match the raised window of a vanilla workstation and leave the world around it visible.
> Compare current levels with the price and show the shortage when the player cannot pay.
> Support 0 to 999 levels, updates while open, keyboard and pointer input, and a 240 by 160 minimum logical viewport.

A first-time visitor may need the name of a recipe that a returning player recognizes from the item in hand.
Include a long label from a supported language and a case where the action is blocked.
For a pause-menu confirmation, say who draws the background.
For a custom device, include its artwork and a neighboring screen, and mark areas that must stay clear when the layout changes.

## Choose what owns the surface

| Screen | Layout | What the host or application supplies |
| --- | --- | --- |
| [Inventory](../examples/screens.md#synchronized-inventory) | A raised face, dark labels and recessed items | Server-owned slots and inventory actions belong to the active binding. |
| [Confirmation](../examples/screens.md#confirmation-screen) | Short prompt, standard buttons and room for focus | One layer owns the menu background. Check the host before adding it. |
| [Social screen](../examples/screens.md#social-interactions) | A list viewport with persistent search and navigation | Let the profile draw standard list separators. Inspect the result before adding a border. |
| [Industrial controller](../examples/screens.md#industrial-controller) | Artwork tied to the device, controls and live readouts | The application owns its texture, state and labels. |
| [HUD](screens-and-state.md#categorize-screens-and-place-huds) | Local information needed during play | The world and its controls remain with the game unless the overlay explicitly takes input. |

A full-viewport layout can center a small window without painting outside it.
`containerBackground(rows)` includes the slot layout of a generic chest.
For a different shape, use an existing project frame or the [compiled nine-slice example](../../skills/strata/references/inventory-style.md).
Keep custom frames in the application.
[Modifier order](modifiers.md#backgrounds-and-semantics) determines where the paint, hit area and content insets fall.

Check any solid bands inside the frame as well as the area outside it.
On a ticket screen, for example, a colorful illustration can sit above the fare and ticket count on a plain background.
If the reference puts text directly on a painted sign, check its contrast against the actual artwork.

## Decide what needs words

A disabled **Repair** button tells the player they can't repair the tool yet.
At two levels, a price of three beside the balance may already explain why.
If the balance is elsewhere, “Need 1 more level” gives the player a way forward.
A second line saying “Repair unavailable” adds little.

With several machines on screen, it can be hard to tell which one a meter belongs to or whether it shows elapsed time or remaining capacity.
In the [generator example](../examples/screens.md#screen-industrial), compare the meter's width and center with the machine's.
Check the grouping with neighboring slots empty and full.
If the two readings would lead to different actions, add a unit or a short name and show the exact value when it matters.

In the [milestone example](../examples/screens.md#screen-progress), task frames show completion and links show order.
Adding a lock would imply a separate rule about access.
Check that light and dark frames remain distinguishable in the active pack.
Keep the same status in the control's semantics and in any extra visual cue.

Put names near the items they describe and line up values the player needs to compare.
A shortened label still needs a useful accessible name.
An [optional tooltip](modifiers.md#tooltips) can explain an unfamiliar symbol, and a help action can open a longer explanation.
Keep costs, irreversible effects and prerequisites visible without hovering or relying on color alone.
Before replacing an item, name the item that will be lost.

After a request, an updated quantity or selection can confirm success.
In a shared inventory, an empty slot could just as easily mean another player took the item.
Show when the request is pending and, if it fails, why and how to retry.

### Predict the next action

A player can choose the right button and still expect to pay at the wrong time.
Ask someone who wants to inspect an order when they expect the charge, then ask someone ready to buy.
If the first press opens a review, label it “Review order” and put “Buy” beside the final total.
For a one-step purchase, “Buy” can go beside the price immediately.

In a shared inventory, someone saving an item for a teammate may take one when two remain and leave the last one.
Someone expecting a refill might take the last one too.
The icon or rounded meter can look identical in both states, so keep the count in view.
If the stock changes just before activation, does the action take the selected quantity or everything available?
Check that players can tell which will happen.

With the pointer out of the way, check how players find the action, learn its consequences and recover with each supported input method.
The [Xbox guidance on multiple cues](https://learn.microsoft.com/en-us/xbox/accessibility/xbox-accessibility-guidelines/103) and [WAI guidance on disabled controls](https://www.w3.org/WAI/ARIA/apg/practices/keyboard-interface/#focusabilityofdisabledcontrols) explain how players discover unavailable actions.

### Make the comparison easy

At the smallest supported size, lay out the pickaxe and price alongside the balance, or stack the price and balance in one column.
Compare the repair screen at two, three and 999 levels.
At two levels, an extra heading, a red rectangle and a repeated price can crowd out the shortfall.
At three, the button should become available without moving out from under the pointer.

Follow the pointer from the item to the repair button.
If the price was in the item's tooltip, it disappears just as the player is about to spend levels.
Put it beside the action or include it in the button label.
If the target and price stay in view, a short “Repair” is enough.

Allow room for the longest message without leaving an empty status panel.
Use the same condition for the button's appearance and [activation](modifiers.md#activation), then check the transaction again where the balance is held.
[Set initial focus](screens-and-state.md) so pressing Enter is safe and the player has a way back.

### Check each text surface

The same foreground can be readable on a raised window and faint inside a recessed well.
For example, the opaque `#404040` of `TextStyle.ContainerLabel` gives about 3.04 to 1 on `#8B8B8B`.
Using a local `#1A1A1A` foreground without a shadow on that well gives about 5.11 to 1.
These estimates use the [W3C contrast calculation](https://www.w3.org/WAI/WCAG22/Understanding/contrast-minimum.html) on flat colors.
Check the actual glyphs after scaling and compositing, especially with fine strokes, artwork or translucency.

A line can fit while the strokes that distinguish two names disappear.
Trace a glyph through the layout scale, the host transform and the display density.
For example, a 16-row glyph occupying eight logical units at a final 0.75 physical pixels per unit reaches only six rows of pixels.
Widening its box alone cannot restore those strokes.

Before adding a separate reading mode, see whether a shorter line or more room makes the text readable during play.
If players can resize text midway through a list, save their place by content identity and source position.
After wrapping, the same line number can point to a different sentence.

### Test a floating shortcut

A “Jump to end” button near the bottom edge can save a long scroll.
It should look distinct from the actions on the row behind it and disappear at the destination without moving other controls.

Scroll a line under the button, then bring that same line back into view.
Try the wheel over the button and a drag on a touch surface where supported.
Pressing the button must never activate the row underneath.
Check both ends of the list and reach the last focusable item with the keyboard.

If a line is still hidden at the scroll limit, reserve space for the button.
Also reserve space when the player needs two values at once or must see a countdown throughout a choice.

## Compare the result with the reference

1. Capture the same state before and after the change at the same logical size, GUI scale, language and pack.
   Describe the situation in play and show the whole viewport to a reviewer.
   Ask what they would do next and why before revealing the intended answer or any alternatives.
2. Inspect a corner's alpha or the recorded drawing operations.
   A black preview background can hide transparency, so check the window over bright and dark scenes.
3. [Check the artwork separately](../../skills/strata/references/artwork.md) at its actual display size.
   Inspect the outline, joins, openings and internal shapes against neighboring art for pixel density and lighting.
   Keep changing values and translated labels separate from the image.
4. For the repair screen, change the balance from two levels to three and back while the screen stays open.
   Click a border, tab to the action and capture focus before pressing Enter.
   Check for clipping, moving targets and lost focus after the update, then test returning and closing.
5. After fixing a mismatch, repeat the same capture.
   Record which results came from [Headless](headless.md), a browser or a loaded client, including any native behavior still untested.

The [Java menu update](https://www.minecraft.net/en-us/article/minecraft-java-edition-1-20-5) illustrates how a game's own backdrop can change with the release and settings.
The [Blockbench Minecraft Style Guide](https://blockbench.net/wiki/guides/minecraft-style-guide/) describes choices for shapes, materials and shading.
Use those art principles for the subject and check the actual GUI textures of the selected version for panel edges and control states.
