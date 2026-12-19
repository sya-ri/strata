# Design a Minecraft screen

Start with a moment in play.
Write down what the player came from, what they need to compare or notice, and what input gets them back.
Include knowledge the player really has, such as a recipe they just used or the convention of a familiar menu.
If the same screen teaches a new player, check that first visit separately.
Check the surrounding screen, the selected resource pack and the real viewport.
If the brief is open, choose a suitable reference and state that assumption in the handoff.
Keep the rationale out of player-facing text.

## Match the surrounding game

| Context | Start with | Check |
| --- | --- | --- |
| Workstation, shop, in-world decision | One compact [raised window](inventory-style.md), dark labels and standard controls | Can the player read the subject and cost together with the world still visible? |
| Pause, options or confirmation menu | The parent menu's title spacing, shadowed light text and button sizes | Who owns the dimming? Use `menuBackground` only where this definition owns that layer. |
| Passive HUD | A short readout near the relevant action, a local backing only where contrast needs it | Does the world remain playable? Check bright sky, dark terrain, nearby HUD elements and input pass-through. |
| Pack artwork, maps, devices and other custom surfaces | Existing assets, states and landmarks of that feature | Which parts are intentionally different? Keep their scale, palette and interaction model. |

The host can already be painting a world, blur or darkening.
A full-size `Stack` for placement needs no paint of its own.
Inspect an untouched corner's alpha or the draw commands before adding another fill.
A transparent preview can look black in an image viewer.
Trace large areas of color to the brief, a neighboring screen or a specific resource.
For example, a translucent strip behind a countdown can improve contrast. Extending it across an entire workstation viewport would obscure the world.
Check inside the window as well. When an inner panel has no reference, compare a version with its fill removed and labels aligned directly on the face.
If the illustration carries the identity of the screen, protect its space. Keep its colors local to the illustration unless the surrounding theme is requested.

## Build the decision first

1. Put the actual names, changing values and actions into the smallest layout. Sketch a second arrangement if it is unclear what to read first. Compare both with the longest label and the blocked state.
2. Use proximity and common edges before adding lines or boxes. Put quantities beside their units and align comparable values. Keep the primary action and the way back in stable positions across updates. Choose safe initial focus when an action spends or destroys something.
3. Give the subject a recognizable cue. A real item, route or meaningful illustration can replace an explanatory heading. If swapping the nouns leaves the same collection of cards and badges, reconsider the structure. Preserve a familiar control layout.
4. Remove one competing element and compare. Keep what helps recognition, comparison, navigation or an explicit art direction. A recess around a static number can look editable. A large success banner can bury the next action.

## Decide what needs words

For each state, try to answer “what can I do, what will it change, and what would unblock me?” with the pointer away.
Give each fact one place near its subject while it stays visible.
Move from the subject to the action. If that hides the target or price, keep it in view through confirmation.

| What the player needs | First choice | When to add words |
| --- | --- | --- |
| Which values belong together | Proximity, shared edges, a stable order and units | Align a meter with its owner. Try it before and after an item moves. Name the quantity if confusing two readings changes the player's choice. Keep full names in semantics. |
| What is available | A named action and its familiar enabled appearance | An extra “ready” line rarely adds anything. Preserve a consequence or exception the action label cannot predict. |
| Why an action is unavailable | A visible prerequisite next to the action it affects | If the cause or remedy is unclear, supply the missing detail there, such as a shortfall or who can grant access. A muted button alone says nothing about why. |
| What happened after input | The changed result, selection or destination | Show pending, failure and recovery when the result is delayed, hidden or ambiguous. An enabled control is no receipt. |
| Extra explanation | Optional tooltip or reachable help | Keep required information available without hover. Provide a focusable route for longer help. |

Ask what changes on the first press. Can the player [tell a review step from a commitment](https://github.com/sya-ri/strata/blob/master/docs/guides/screen-design.md#predict-the-next-action)?
Name the scope or destination if a player might affect someone else's items. Check whether closing the window actually performs any further action.
Remove a sentence and render again. If the same decision is still safe and obvious, leave it out.
Do the same for symbols. A lock implies an access restriction. A familiar unfinished frame can already show that a goal remains.
Check the actual pack, including lightness differences. When the distinction is hard to see or a mistake is costly, add a second cue that expresses the same fact.
Try the opposite mistake too. Hide the picture or change the color cue. Check that the subject, action and important differences remain clear.
Reserve enough room for changing content without leaving a conspicuous empty status panel.
Check visible focus with the pointer parked away. A successful Enter press alone cannot tell a player which button it will activate.

## Keep the art at game scale

- Prefer a project resource or a matching built-in before making new art. Check a pack override with its actual font, transparency and slicing metadata. Keep graphics separate from translatable text, focus and live counts.
- For new icons or illustrations, [describe their shapes, fit them independently and review the smallest actual placement](artwork.md). Compare the picture with the reading as the value changes. If a change in width can stretch the image, check a landmark such as a wheel or the moon at both extremes.
- Use the shipped texture for a flat image. Compare the visible bounds within its transparent margins and the adjacent icons at their displayed scale. Check model poses separately if the asset also appears in 3D. A preview export can bake in a backdrop or crop.
- Keep native text metrics and control states unless the brief supplies replacements. Start with `TextStyle.ContainerLabel` on a light face and `TextStyle.Normal` on a suitable dark backing. A recessed fill is darker than the raised face. Check label contrast again there, especially with thin glyphs or a fitted layout. Inspect disabled, hover and focus states in the selected pack.

## Review the first render

Give a fresh reviewer the player's situation and goal before showing the first render. Withhold the intended interpretation and the preferred layout.
Ask what they would do next, where and why. Capture the answer before showing alternatives or zooming.
Use a cropped or unlabeled image to locate defects. Judge the decision on the complete screen.
Then compare the pixels and behavior to the reference.

- Exercise minimum, maximum and an odd intermediate size. Use real localized text, a long name, zero, the widest value and a change across an action threshold in both directions.
- Switch between neighboring screens that share an operation. Repeat the same clicks and key sequence. Check the result, including erase and back, against what the first screen taught the player.
- Turn on the controls that appear together during play. Compare their painted bounds after scaling. Keep the timer readable if the player needs it while choosing. For a [floating shortcut](https://github.com/sya-ri/strata/blob/master/docs/guides/screen-design.md#test-a-floating-shortcut), move an obscured row into view, try scrolling over the shortcut and check both ends of the list.
- Try two states where an action stays available but the player's choice could change. Check which cue distinguishes them at game size. Keep an exact count visible when the picture or meter is too coarse. If goals differ, try both on the same frames.
- Compare two frames at the same size. Check for jumps, clipped glyphs, unintended viewport paint and stale focus. Test the visible border of a hit target as well as its center. Capture Tab before activation. Check the route back. For a HUD, verify ignored input.
- For a refactor, preserve the original capture and exercise the same interactions before and after. Fix the largest discrepancy first, render again and report any remaining untested condition. Compilation alone does not establish fit.

See the [compiled screens](https://github.com/sya-ri/strata/blob/master/docs/examples/screens.md) for comparisons between menu, inventory and custom layouts.
