# Tool catalog

Use the tool families below to find a starting point.

| Family | Tools |
| --- | --- |
| Selection | Select, Lasso / Polygon, Magic Wand, Shape Select |
| Build & Transform | Fill / Replace, Recolor, Hollow Existing, Shape & Path, Move Blocks, Stack, Paste & Schematics |
| Brush & Terrain | Paint, Smooth Brush, Sculpt & Raise, Generate / Deform |
| Utilities & World | Erase, Flood Fill, Surface / Liquids, Vegetation, Lighting, Biome & Regen, Inspect, Entity Cleanup |

The sidebar shows each tool’s name and icon under its family heading. The active row is highlighted. Use **Find** or press **Ctrl+Tab** to search by task. For a compact grid, choose **View → Tool sidebar · Grid**.

Right-click a result to pin or unpin it. In **All Tools**, **Ctrl+Enter** also toggles the highlighted favorite. For example, search for `erode` to pin **Erode**. That favorite selects the erosion mode every time. **Smooth Brush** opens the tool without forcing a mode. Forma saves both favorites independently.

## Selection and placement

Use **Lasso / Polygon** for a thin surface, a connected slope or solid columns spanning the heights of your points. While drawing a path, click **Delete** in the inspector for one focused pin. The **Delete** key clears all pins.

Hold right-click with **Magic Wand** to preview connected blocks. Drag to include more materials. Hold **Shift** to add, **Alt** to subtract or both to intersect. Release to select.

Point at one of your saved builds and press **G** to reopen it in place. The picked bay becomes the starting point for **Leave opening** and **Detach bay…**.

Use **Keep ends** to repeat the middle of a section between two fixed ends. Use **Schematics → Copy section code** to share a section with named materials and spacing. Use **Edit → Repeat selection…** to [repeat a hand-built section](PLAYER-GUIDE.md#repeat-a-hand-built-section) and reopen the group later. Under **Materials**, point at a source block to highlight its copies and choose a replacement for the whole group. Detached bays keep their own blocks.

Reopen a complete group and choose **Detach bay…** to [keep a bay in place for independent editing](PLAYER-GUIDE.md#detach-a-bay-for-custom-work).

With one box selected, [hold Left Shift while dragging](PLAYER-GUIDE.md#duplicate-or-extend-a-selection) to preview copies or extend a face. Scroll during a move drag to change the copy count. Right-click during the drag when the apply hint appears, or release into **Stack** to confirm or choose **Keep copies editable…** for a compatible row.

Use **Stack → Line** to repeat a selection. Choose a direction and set **Air gap (blocks)** to leave space between copies.

Use **Guides → Construction plane** to extend a face into empty space. **Snap to edges** aligns the preview with nearby blocks.

Switch tools to pause a **Paste & Schematics** preview. Return with the same clipboard to [resume or undo adjustments](PLAYER-GUIDE.md#adjust-a-paste). Use **Edit → Undo world edit** for a committed copy.

## Materials and previews

In **Sculpt & Raise**, choose **Sphere brush · Material / Air** to switch to volume painting. Check Paint’s saved size before stamping. The shortcut increases a one-block brush to five blocks. Choose **Air** to carve. In **Paint**, turn off **Fill volume** to return to surface painting.

In **Paint → Sets**, **Save selection** stores the selected variants and proportions without switching outputs. In [schematic review](PLAYER-GUIDE.md#schematics), choose **Copy list** for a rebuild report.

Choose **Material** for the output and **Mask** for the blocks an edit may change. In **Replace**, match the source under **From** and choose the replacement under **To**. Hold **O** to compare with the original.

Click a recent swatch to reuse a single output. **Group** folds matching variants under their registry ID. Expand a family or enter an exact variant such as `minecraft:wool:14`. **View → Pin Materials** keeps the browser open. For roads, it offers separate targets for the deck, both edges and the focused pin.

## Recolor

Select a building and choose **Recolor**. Pick a group, then click its texture to browse replacements. **Mix** distributes materials by weight. **Gradient** blends them along an axis. Use **Limit area** to change one part of a group. Compare **Before** and **After** before applying.

## Shapes and terrain

Use **Shape & Path** for roofs, stairs, arches and roads. Choose a second block for arch rings, lintels and window sills under **Placement**. Use **Repeat** to [edit several shapes together](PLAYER-GUIDE.md#repeat-an-editable-shape). **Leave opening** reserves one bay for a custom detail. Drag pins to adjust the preview. Switch tools and return to resume an unfinished path.

Release a brush stroke to apply it or press **Esc** while dragging to discard it. Height brushes find the ground beneath liquids and replace liquid blocks as the ground rises. Bedrock and block entities still stop the brush.

[Player guide](PLAYER-GUIDE.md) · [Controls](PLAYER-GUIDE.md#everyday-controls) · [Panels and layouts](PLAYER-GUIDE.md#arrange-the-workspace)

## Working around an existing build

- In **Move Blocks** or on a pinned paste or shape, drag a rotation ring in 1° steps. Release to check the grid placement or press **Esc** during the drag to cancel.
- **Guides** shows chunk borders and snaps horizontal resize handles. **Inspect** can select or exclude the expected bounds of supported pinned controllers. **Isolate → Cutaway → Single layer** lets you inspect one floor without changing the selection.
- Return to the first path pin to close an outline. **Path → Surface** spans two editable profiles and bridges diagonal gaps. **Rotated copies** and **Revolve** work around X, Y or Z. **Array → Follow path** turns supported copies at bends.
- **Generate** combines tests with Union, Cut and Keep. Switch on **Nodes** to edit the sequence and reuse named results. **Deform** offers adjustable Taper, Twist, Shear and Bend examples. Use **Presets** to copy or load a shared design.
- **Damp** varies a material mix near ground level. **Shade** and **Occlusion** emphasize direction and recesses. **Reserve selection** protects boxes of air and blocks during masked edits. **Mask** can filter by exposed faces, slope and distance from chosen blocks, or skip devices.
- **Vegetation → Scatter → Pin clipboard** keeps a copy in the source list while you copy another variation.
- **Architecture only** removes equipment from the clipboard copy and protects devices at the paste destination. Review the [player guide](PLAYER-GUIDE.md#schematics) before exporting or pasting.
