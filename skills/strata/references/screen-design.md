# Design a Minecraft screen

A player returning to a workbench may already know a recipe.
A first-time visitor may need to see ingredients and costs together.
Work out what each player has just done, which values they need to compare and how they can go back.

Look at the surrounding screen, the active resource pack and the actual viewport.
If the brief leaves the appearance open, choose a reference and mention it when reporting the result.
Keep that design rationale out of the interface.

## Match the surrounding game

| Screen | Layout and appearance | In-game check |
| --- | --- | --- |
| Workstation or shop | A compact [raised window](inventory-style.md), dark labels and standard controls | Keep the item and cost visible together without covering the whole world. |
| Pause, options or confirmation menu | Match the parent menu's title spacing, shadowed light text and button sizes. | Add `menuBackground` only if this screen supplies the dimming. |
| Passive HUD | A short readout near the action and a local backing where contrast is low | Check bright sky, dark terrain, other HUD elements and input pass-through. |
| Map, device or custom artwork | Reuse existing assets, states and landmarks. | Preserve the scale, palette and input behavior that distinguish the feature. |

A full-size `Stack` can position children without painting anything.
The host may already draw the world, blur it or dim it.
An image viewer can show transparency as black. Check an untouched corner's alpha or inspect the draw commands before adding a fill.

A translucent strip behind a countdown can improve contrast.
Extending it across the workstation would hide the world.
Compare large areas of color with the brief, a neighboring screen or a resource in the pack.
If an inner panel has no equivalent in the reference, try aligning its labels directly on the raised face.
Leave enough room for the illustration and keep its colors local unless the brief calls for a wider theme.

## Build the decision first

Try the longest localized name, the widest amount and the unavailable action in the smallest layout.
If readers disagree on what to read first, compare two arrangements of those same values.
A recognizable item or route can replace an explanatory heading.

Keep units beside quantities and align values that players compare.
Hold the main action and the way back in the same positions as the values change.
When an action costs something or destroys an item, give the safer choice initial focus.

Compare the layout with and without extra frames or badges.
A recessed number may look editable. A large success banner can hide the next action.
Keep details that make the subject recognizable, support navigation or belong to the requested art direction.

## Decide what needs words

Move the pointer away. A player should still be able to find the action, its target and any cost.
Keep those details visible when the player moves to the confirmation step.
A [review step and a purchase](https://github.com/sya-ri/strata/blob/master/docs/guides/screen-design.md#predict-the-next-action) need different labels.
Name the recipient if someone else's items can change. Check whether closing the screen commits anything.

A visible cost of three levels beside a balance of two can explain a disabled **Repair** button.
If the balance is elsewhere, “Need 1 more level” tells the player what to do.
An extra “Ready” label beside an enabled button usually repeats the same information.
Show pending work, failure and recovery when the result takes time or happens off screen.

Align a meter with the machine it describes and check the grouping before and after an item moves.
Add the quantity or unit when two plausible interpretations would lead to different actions.
Keep full names in semantics.
Put optional explanations in a tooltip and give keyboard users a focusable route to longer help.

A lock suggests an access restriction. An unfinished advancement frame may already show that a goal remains.
Try hiding the picture or removing the color cue and compare the two states at game size.
Check lightness in the active pack.
If the distinction is easy to miss or an error would be costly, add a second cue for the same fact.

Leave room for changing content without reserving a large empty status panel.
Check visible focus before pressing Enter. Then verify that Enter activates the indicated control.

## Keep the art at game scale

- Prefer a project resource or a matching built-in before making new art. Check a pack override with its actual font, transparency and slicing metadata. Keep graphics separate from translatable text, focus and live counts.
- For new icons or illustrations, [describe their shapes, fit them independently and review the smallest actual placement](artwork.md). Compare the picture with the reading as the value changes. If a change in width can stretch the image, check a landmark such as a wheel or the moon at both extremes.
- Use the shipped texture for a flat image. Compare the visible bounds within its transparent margins and the adjacent icons at their displayed scale. Check model poses separately if the asset also appears in 3D. A preview export can bake in a backdrop or crop.
- Keep native text metrics and control states unless the brief supplies replacements. Start with `TextStyle.ContainerLabel` on a light face and `TextStyle.Normal` on a suitable dark backing. A recessed fill is darker than the raised face. Check label contrast again there, especially with thin glyphs or a fitted layout. Inspect disabled, hover and focus states in the selected pack.

## Review the first render

Show the complete screen at game size to someone who knows the player's situation and goal.
Ask where they would click and why before explaining the design, zooming or showing alternatives.
A crop or an unlabeled view can help locate the cause of a misreading.

- Try the minimum, maximum and an odd intermediate size. Use real translations, a long name, zero and the widest supported value. Cross an action threshold in both directions.
- Repeat the same clicks and keys on neighboring screens, including erase and back. Compare the resulting behavior.
- Show the controls that can appear together, including any timer. For a [floating shortcut](https://github.com/sya-ri/strata/blob/master/docs/guides/screen-design.md#test-a-floating-shortcut), bring an obscured row into view, scroll over the shortcut and check both ends of the list.
- Compare two states where the action stays available but the player's choice could change. If a meter hides an important difference, show the exact count. Try both goals on the same frames.
- Compare frames at the same scale for jumping controls, clipped glyphs, stale focus and unintended background paint. Test the center and visible edge of each target. Record the Tab focus before activation and check the route back. Verify input passes through a passive HUD.

For a refactor, keep the original capture and repeat the same actions after the change.
Correct the largest mismatch first, render again and report any conditions you could not test.

See the [compiled screens](https://github.com/sya-ri/strata/blob/master/docs/examples/screens.md) for comparisons between menu, inventory and custom layouts.
