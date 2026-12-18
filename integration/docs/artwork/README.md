# Drawing a machine and its controls

The [industrial controller](../../../docs/examples/screens.md#screen-industrial) and [power milestones](../../../docs/examples/screens.md#screen-progress) share an original set of pixel art.
The [four textures](../../shared/minecraft-fabric/lifecycle/gui-extractor/src/gametest/resources/assets/strata_test/textures/gui/) are ordinary Mod resources.
The samples use the PNGs. Editing the recipes is optional and requires no change to the build.

| Lilac paint recipe | Display size | What to check |
| --- | --- | --- |
| [Coal generator](coal_generator.json) | 32 × 32 | The chimney rises from the firebox. A copper pipe bridges to the round drive on the right. Both feet support the base. The open space under the bend must survive. |
| [Power symbols](power_symbols.json) | Four 16 × 16 cells | The small generator keeps the fire and axle. The battery has one centered terminal. The gear has eight teeth and an open hub. Crop the arrow to 12 × 9. |
| [Machine panel](machine_panel.json) | 9 × 9 before stretching | Protect four pixels on each edge. Only the middle stretches in both directions. |
| [Slot well](slot_well.json) | 18 × 18 | The shadow belongs to the top and left of each recess. The slot supplies its own position. |

## Review at game size

Check each symbol in the player's task, on its frame and next to its neighbors. Can a returning player pick out the next goal?
Then hide the label to isolate the drawing. Check whether the wheel looks like a flat panel or the pipe appears to float.
Look for lost gaps, an uneven step in a diagonal, a weak outline or a label that covers the artwork.
Compare both the first impression and the exact connections.
Only the gear's silhouette needs quarter-turn symmetry. Its lighting still comes from the upper left.
The arrow sits on a light face. Check contrast again if moving it to a darker surface.

The power reading, storage gauge, labels and live slots are separate components.
The slot background follows the same bounds as its input target, including when a resource pack changes a texture.
A neutral panel leaves enough room to read the inventory without artwork underneath it.

## Check a change

Run these commands from the repository root with a Lilac CLI that supports `paint`.
Use a new path for drafts. Compare the candidate at game scale before replacing any resource.

```sh
recipes=integration/docs/artwork
textures=integration/shared/minecraft-fabric/lifecycle/gui-extractor/src/gametest/resources/assets/strata_test/textures/gui
for name in coal_generator power_symbols machine_panel slot_well
do
    lilac paint --check "$recipes/$name.json" "$textures/$name.png"
done
```

If `lilac silhouette --help` is available, the two optional guides also check the shape claims.

```sh
lilac silhouette "$textures/coal_generator.png" --guide "$recipes/coal_generator.shape.json"
lilac silhouette "$textures/power_symbols.png" --guide "$recipes/power_symbols.shape.json"
```

The [machine guide](coal_generator.shape.json) names adjoining parts and the empty space inside the pipe.
The [symbols guide](power_symbols.shape.json) checks separate regions of the strip.
In the small generator, isolate the copper legs and axle highlight by color.
The inlet must touch the roof and the outlet must meet its coupling on the axle's centerline.
If the palette changes, update these selections before judging the geometry.
The rectangles use the texture's coordinates and exclude their right and bottom edges.
Each standalone emblem is centered in its own crop.
The machine's flue and wheel sit off the centerline, so only the entire assembly has a centering constraint.
An exact match to a recipe proves the pixels were reproduced. Shape checks test only the declared properties.
Review the actual placement and smaller variants even when both checks pass.
Follow [showcase generation and native checks](../../../docs/development/documentation.md) after replacing a recipe and its texture.
