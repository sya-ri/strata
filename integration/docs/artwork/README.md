# Drawing a machine and its controls

The [industrial controller](../../../docs/examples/screens.md#screen-industrial) and [power milestones](../../../docs/examples/screens.md#screen-progress) share an original set of pixel art.
The [four textures](../../shared/minecraft-fabric/lifecycle/gui-extractor/src/gametest/resources/assets/strata_test/textures/gui/) are ordinary Mod resources.
The samples load the PNGs directly, so editing the recipes is optional and requires no build changes.

| Lilac paint recipe | Display size | What to check |
| --- | --- | --- |
| [Coal generator](coal_generator.json) | 32 × 32 | The chimney rises from the firebox. A copper pipe bridges to the round drive on the right. Both feet support the base. The open space under the bend must survive. |
| [Power symbols](power_symbols.json) | Four 16 × 16 cells | The small generator keeps the fire and axle. The battery has one centered terminal. The gear has eight teeth and an open hub. Crop the arrow to 12 × 9. |
| [Machine panel](machine_panel.json) | 9 × 9 before stretching | Protect four pixels on each edge. Only the middle stretches in both directions. |
| [Slot well](slot_well.json) | 18 × 18 | The shadow belongs to the top and left of each recess. The slot supplies its own position. |

## Review at game size

At game size, can a returning player pick out the next goal from the symbols on the panel?
Check the symbols with their neighbors and labels in place, then hide the labels.
A gap under the pipe can disappear at this size, or the wheel can look like a flat panel.
Look for a floating pipe, uneven diagonals, weak outlines and labels covering the artwork.

Only the gear's silhouette needs quarter-turn symmetry.
Its lighting still comes from the upper left.
The arrow sits on a light face, so check its contrast again if you move it to a darker surface.

The power reading, storage gauge, labels and live slots are separate components.
The slot background follows the same bounds as its input target, including when a resource pack changes a texture.
A neutral panel leaves enough room to read the inventory without artwork underneath it.

## Check a change

Run these commands from the repository root with a Lilac CLI that supports `paint`.
Save drafts to a new path and compare them at game scale before replacing any resource.

```sh
recipes=integration/docs/artwork
textures=integration/shared/minecraft-fabric/lifecycle/gui-extractor/src/gametest/resources/assets/strata_test/textures/gui
for name in coal_generator power_symbols machine_panel slot_well
do
    lilac paint --check "$recipes/$name.json" "$textures/$name.png"
done
```

If `lilac silhouette --help` is available, you can also check the gaps and connections defined in the two guides.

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

The recipe checks pixel reproduction and the guides check only the shapes they describe.
Review placement and smaller variants in the game even when both checks pass.
Follow [showcase generation and native checks](../../../docs/development/documentation.md) after replacing a recipe and its texture.
