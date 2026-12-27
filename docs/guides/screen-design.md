# Designing a screen that fits the game

The same request to confirm an action could belong beside a crafting table, inside the pause menu or over a custom map.
Begin with the parent screen, the player's next action and the active pack.

## Write a brief someone else can use

Describe the moment in play, the reference to match, the part of the scene the host already draws and the values that change the decision.
Include the player's prior knowledge. A familiar recipe, the item in hand or the previous step can explain a control.
Keep a first visit separate from repeat use when both matter.
Include a real long label, a blocked state and the smallest supported viewport.
For example, a short workstation brief can be enough.

> At the smith's bench, ask whether to repair an iron pickaxe for three levels.
> Match the raised window of a vanilla workstation and leave the world around it visible.
> Compare current levels with the price and show the shortage when the player cannot pay.
> Support 0 to 999 levels, updates while open, keyboard and pointer input, and a 240 by 160 minimum logical viewport.

For a pause-menu confirmation, change the reference and explicitly say who provides the background.
For an illustrated device, supply its existing artwork, the nearby screen and any regions that must remain clear.
Preserve those choices when refactoring.

## Choose what owns the surface

| Find the nearest reference | Use its structure | Leave to the owner |
| --- | --- | --- |
| [Inventory](../examples/screens.md#synchronized-inventory) | A raised face, dark labels and recessed items | Server-owned slots and inventory actions belong to the active binding. |
| [Confirmation](../examples/screens.md#confirmation-screen) | Short prompt, standard buttons and room for focus | One layer owns the menu background. Check the host before adding it. |
| [Social screen](../examples/screens.md#social-interactions) | A list viewport with persistent search and navigation | Let the profile draw standard list separators. Inspect the result before adding a border. |
| [Industrial controller](../examples/screens.md#industrial-controller) | Artwork tied to the device, controls and live readouts | The application owns its texture, state and labels. |
| [HUD](screens-and-state.md#categorize-screens-and-place-huds) | Local information needed during play | The world and its controls remain with the game unless the overlay explicitly takes input. |

A full-viewport layout can center a small window without painting outside it.
`containerBackground(rows)` includes the slot layout of a generic chest.
For a different shape, use an existing project frame or the [compiled nine-slice example](../../skills/strata/references/inventory-style.md).
Keep an application-specific composition local.
Use the [modifier ordering guide](modifiers.md#backgrounds-and-semantics) to put paint, hit regions and content insets on the correct bounds.

Inspect solid bands inside the frame as well as the surrounding viewport.
An illustration of a destination can be rich in color while the fare and ticket count stay together on the neutral face.
If the design calls for a painted sign or themed background, use that reference and check its text against the actual pixels.

## Decide what needs words

Start with the decision a player needs to make and the mistake they could make if information were missing.
Give each fact a clear home.
Position communicates which items belong together, a familiar control communicates an available action, and words can name an unfamiliar item or a hidden effect.
Remove a line or a decoration and try the decision again.
For a meter, ask two separate questions. What does it measure, and which object does it belong to?
Try matching its width and center to the object, as in the [generator example](../examples/screens.md#screen-industrial).
Check it with the neighboring slots both empty and occupied.
If mistaking elapsed time for remaining capacity changes what the player would do, try a unit or a short name beside the fill.
Show exact values up front when they determine the decision.

Symbols make claims too.
In the [milestone example](../examples/screens.md#screen-progress), the familiar task frames show completion and the links show order.
Adding a lock would imply a separate rule about access.
Check the frames in the active pack, including how well their lightness separates them.
Preserve the status in semantics. When a second visual cue is needed, make sure it means the same thing.

| Question | Try first | Preserve when needed |
| --- | --- | --- |
| What belongs together? | Put a name by the item, a unit by its value and comparable values along a common edge. | Labels for unfamiliar symbols, units and a useful accessible name even when a label is shortened. |
| Can I act? | Use a verb on a standard control with a clear enabled state. Try the screen without a second statement of availability. | A cost, an irreversible effect or an exception the player needs before acting. |
| What would unblock me? | Keep the condition visible near the action it affects. See if existing values already explain it. | The missing fact that tells the player how to proceed, such as a prerequisite, shortfall, waiting time or permission. |
| Did it work? | Show the changed selection, quantity or destination. | Feedback for pending requests, hidden results, failures and ways to recover. |
| What if I want more detail? | Use an [optional tooltip](modifiers.md#tooltips) for a short supplement. | A reachable help action for longer material. Keep the decision possible without a pointer, color alone or a precise hover. |

For instance, once a named action is visibly available there is usually no reason to say it is available again.
Before a replacement, the name of the thing that will be lost still matters.
After sending a request, a disabled state alone cannot distinguish waiting, denial and completion.
For shared or changing data, check what the action will affect if the value changes just before activation.
Distinguish acting on the selected quantity from acting on everything currently available.
An empty view after a refresh cannot tell the player whose request succeeded.

### Predict the next action

Ask a player what a single press will change before showing them the next screen.
For a purchase with a review step, try “Review order” on the way in and “Buy” beside the total on the final screen.
Use the actual effect of the press to choose the verb. Keep a one-step transaction direct.
Try the same screen with someone who wants to inspect the terms without spending anything and someone ready to buy.
Someone can pick the right button while expecting the charge at the wrong time.

A player's choice can change while the action stays available.
Someone saving a shared item for a teammate might take one when two remain and leave the last one.
An icon or rounded meter may look identical in both states. Keep the count where the player can compare it before acting.
Try the same two frames with a different goal. A player expecting a refill might be happy to take the last item.
Both choices can be correct. Check what the player noticed and why they chose it.

Read the screen with the pointer away and check the action, consequence and recovery with each supported input method.
The [Xbox guidance on multiple cues](https://learn.microsoft.com/en-us/xbox/accessibility/xbox-accessibility-guidelines/103) and [WAI guidance on disabled controls](https://www.w3.org/WAI/ARIA/apg/practices/keyboard-interface/#focusabilityofdisabledcontrols) explain the discovery tradeoffs.

### Make the comparison easy

Lay out the content at the smallest size with real values.
For the repair example, try an item and price on one line with a nearby balance, or align the two quantities in a column.
Compare both with two levels, exactly three and the widest balance.
A label such as “Need 1 more level” explains how to recover.
An extra heading, a red rectangle and a repeated price may take space away from that message.

Follow the pointer from the item to the repair button.
If the price was in the item's tooltip, it disappears just as the player is about to spend levels.
Put it beside the action or include it in the button label.
If the target and price stay in view, a short “Repair” is enough.

Fit the longest useful state while keeping the action under the pointer and avoiding an empty status panel.
Bind enabled appearance and activation to the same condition, and have the action owner check the actual transaction.
Choose a safe initial target for keyboard confirmation and preserve a way back.
See [screens and state](screens-and-state.md) and [focus and activation](modifiers.md#activation).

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

Try a shorter line or give the text more room in the ordinary view.
Check whether the player can read what they need while doing the task before adding an extra reading mode.
If text size can change midway through a list, keep the passage visible by content identity and source position.
A line number can refer to a different sentence after wrapping.

### Test a floating shortcut

A player who has scrolled away from the end of a list may want to return in one step.
Try placing the shortcut near the destination edge.
Keep it visually distinct from an action on the row underneath.
Show it while it helps and remove it at the destination without moving the surrounding controls.

Temporary overlap can work when the player controls what moves.
Park a line under the shortcut, scroll it clear and read that same line.
Try the wheel over the shortcut and a drag on a touch surface where supported.
Check activation separately. It should never trigger an action underneath.
Scroll to both limits and bring the last focusable item into view with the keyboard.
If the player cannot expose an item, or needs two values visible at once, give them separate space.
A countdown needed during a choice must stay readable throughout that choice.

## Compare the result with the reference

1. Capture the same state before and after the change at the same logical size, GUI scale, language and pack. Give a reviewer the situation in play, show the whole viewport and ask for their next action and the evidence for it. Keep the intended answer and any alternatives out of the first reading.
2. Inspect a corner's alpha or the recorded drawing operations. A preview's black clear color can make transparent pixels look opaque. Try the window over bright and dark scenes.
3. [Fit the artwork independently](../../skills/strata/references/artwork.md). Check the outline, internal shapes, joins and openings at their actual display size. Match the neighboring art's pixel density and lighting. Keep moving values and translated labels separate from the image.
4. Drive a live update across the threshold in both directions. Try clicking a border, tabbing, activating, returning and closing. Capture keyboard focus before pressing Enter. Inspect clipping, target movement and focus after the state changes.
5. Fix the most distracting mismatch and repeat the same capture. Record which results came from [Headless](headless.md), a browser or a loaded client. Keep untested native behavior explicit.

The [Java menu update](https://www.minecraft.net/en-us/article/minecraft-java-edition-1-20-5) illustrates how a game's own backdrop can change with the release and settings.
The [Blockbench Minecraft Style Guide](https://blockbench.net/wiki/guides/minecraft-style-guide/) describes choices for shapes, materials and shading.
Use those art principles for the subject and check the actual GUI textures of the selected version for panel edges and control states.
