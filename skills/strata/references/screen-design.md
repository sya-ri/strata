# Design a Minecraft screen

Start with a moment in play.
Write down what the player came from, what they need to compare or notice, and what input gets them back.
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
4. Use action verbs and show the consequence or the exact shortage near the relevant control. Give important states a cue beyond color. Keep full names in semantics when shortening visible text. Avoid placing persistent instructions where a value belongs.
5. Remove one competing element and compare. Keep what helps recognition, comparison, navigation or an explicit art direction. A recess around a static number can look editable. A large success banner can bury the next action.

## Keep the art at game scale

- Prefer a project resource or a matching built-in before making new art. Check a pack override with its actual font, transparency and slicing metadata. Keep graphics separate from translatable text, focus and live counts.
- For a new icon, check its silhouette at the smallest displayed size before shading it. Use connected pixel clusters, consistent light and quiet areas around fine detail. Let material changes explain texture. Inspect at native size and after fitting. High-resolution noise and blurred edges can hide the subject.
- Use the shipped texture for a flat image. Compare the visible bounds within its transparent margins and the adjacent icons at their displayed scale. Check model poses separately if the asset also appears in 3D. A preview export can bake in a backdrop or crop.
- Keep native text metrics and control states unless the brief supplies replacements. Start with `TextStyle.ContainerLabel` on a light face and `TextStyle.Normal` on a suitable dark backing. A recessed fill is darker than the raised face. Check label contrast again there, especially with thin glyphs or a fitted layout. Inspect disabled, hover and focus states in the selected pack.

## Review the first render

Inspect it once as a player before reading the tree.
Identify the first thing you notice, the available action and what would change it.
Then compare the pixels and behavior to the reference.

- Exercise minimum, maximum and an odd intermediate size. Use real localized text, a long name, zero, the widest value and a change across an action threshold in both directions.
- Compare two frames at the same size. Check for jumps, clipped glyphs, unintended viewport paint and stale focus. Test the visible border of a hit target as well as its center. Check Tab, activation and the route back. For a HUD, verify ignored input.
- For a refactor, preserve the original capture and exercise the same interactions before and after. Fix the largest discrepancy first, render again and report any remaining untested condition. Compilation alone does not establish fit.

See the [compiled screens](https://github.com/sya-ri/strata/blob/master/docs/examples/screens.md) for comparisons between menu, inventory and custom layouts.
