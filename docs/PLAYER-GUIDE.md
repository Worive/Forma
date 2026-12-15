# Playing Forma

[Install Forma](../README.md#first-edit) and open a Creative test world. Press **Right Shift** to open the workspace. Rebind it under **Options → Controls → Forma**. On a server, editing also requires command permission level 2 or higher.

**Early beta.** Keep a backup outside the game. Use a copy of your world for large edits or builds with modded machines.

[Controls](#everyday-controls) · [Selections](#select-a-region) · [Materials](#change-a-building) · [Roads and copies](#build-a-road-and-repeat-a-section) · [Terrain](#shape-a-valley) · [Schematics](#schematics) · [Utilities](#world-utilities) · [Undo](#undo-and-backups)

## Your first edit

1. Choose **File → Guide first edit**. Right-click opposite corners of a small patch of ground. Pick both at the same height for a floor one block thick.
2. Choose **Fill / Replace** and pick a material. Hold **O** to see the original, then **I** to see what would change. Check the dimensions and block count before applying.
3. Apply the fill. Open **History** and undo it. If the selection is wrong, use **Select → Undo selection** to change the outline without touching the blocks.

## Everyday controls

| Default | Action |
| --- | --- |
| Ctrl+Tab | Search [all 23 tools](TOOL-CATALOG.md). Right-click a tool to pin it to Favorites. |
| Left-drag · WASD · Space / Shift | Look around, fly, rise or descend |
| Ctrl+left-drag · Ctrl+right-drag · Ctrl+wheel | Orbit, pan or zoom |
| F · F4 | Frame the selection or hide the panels |
| B · P | Switch to Select or Shape & Path |
| Alt+left-click | Sample a block as a material |
| H · arrow keys · Page Up / Down | Cycle handles, nudge horizontally or move vertically |
| Hold O · hold I · Ctrl+I | Compare with the original, show differences or keep differences visible |
| Enter · Esc | Confirm a placement or cancel the current preview |
| Ctrl+Z · Ctrl+Y | Undo or redo in the active editing context |

Use **View → Orthographic** to check alignment without perspective. Save a useful angle under **Navigate → Camera views…**. At 100% scale, use a window of at least 960 × 540. Press **Ctrl+−** to reduce the interface scale or **Ctrl+=** to increase it.

## Select a region

- **Select** works well for rectangular rooms. Add another box for a wing, subtract a courtyard or intersect to keep only the overlap. Save a boundary under **Select → Named selections…**.
- **Lasso / Polygon** follows an irregular footprint. Right-click at least three points around the perimeter, use **Undo point** to correct a corner, then select the polygon.
- **Magic Wand** follows connected blocks. Hold right-click to preview, drag across other materials to include them, then release. Hold **Shift** to add, **Alt** to subtract or both to intersect. If the selection spills into a neighboring roof, set the gap to zero and turn off diagonals.
- **Shape Select** can bound a dome or tower. For a sphere, pick the center and a point on the surface. For a cylinder, pick the center and radius, then set the height. **Chunk** selects the full height.

To mark a point in midair, choose **Guides → Construction plane**, right-click a face and aim along its plane. Choose it again to clear it.

## Change a building

**Replace one material.** Select the building, choose **Fill / Replace → Replace**, then set **From** and **To**. Sample an existing block with **Alt+left-click**. Check windows and trim in the difference view. A **Mask** restricts which destinations can change. For example, restrict a fill to air to preserve existing masonry.

**Recolor a façade.** Choose **Recolor** and right-click a wall to pick its group. Click its texture to browse replacements. Try **Mix** for a weathered wall or **Gradient** for a transition along an axis. Use **Limit area** to change only the lower floors. Lock a group to keep its chosen output while trying palettes, or exclude it to leave the original blocks alone. Return to **After** before applying.

**Hollow Existing** keeps a shell along exposed faces. Set the thickness and choose air for an empty interior. Check thin walls and openings before confirming.

## Build a road and repeat a section

1. Choose **File → Road guide**. Right-click the ends, drag the pins to follow the terrain and choose **Place path**. **Delete** removes the focused pin.
2. Use **Shape & Path** for arches, roofs or stairs. **Edit → Revise last shape or path** reopens an editable design. Adjust its pins or dimensions and apply when ready.
3. Select a finished section. Choose **Stack → Line** to repeat it along an axis. For a circular layout, try **Rotated copies** around a pivot. Check the far end of the preview for gaps.
4. Use **Move Blocks** to reposition the original. To keep it, use **Ctrl+C** then **Ctrl+V**. Right-click to pin the copy, **Ctrl+R** to rotate, **Ctrl+F** to mirror and **Enter** to paste.

## Shape a valley

Start with a short stretch of hillside. For brush strokes, **release to apply** or press **Esc** while dragging to discard the stroke.

1. In **Sculpt & Raise**, use **Lower** for the valley floor and **Raise** along the banks. Try **Round** falloff for a softer edge. Use **Terrace** for stepped slopes or **Riverbed** for a channel.
2. Run **Smooth Brush** across sharp transitions. **Erode** favors cutting back protrusions. **Build up** favors filling gaps. Check both sides of narrow ridges.
3. Use **Paint** to break up uniform surfaces. In **Vegetation**, choose **Plants** for meadow or woodland patches. For custom trees, select the ground and the air above it, then use **Scatter** with a schematic or clipboard. Density controls how often a column is tried. Spacing sets the minimum distance between centers.
4. To reuse the landscape, **Schematics → Heightmap…** saves the top solid blocks as a PNG. East is right and south is down. Previewing an imported heightmap replaces the clipboard.

For procedural work, **Generate / Deform** can place blocks where an expression is positive, remap where blocks are copied from or distort a region with seeded noise. Start with a small box and keep the seed fixed while adjusting strength.

## Schematics

Copy a selection, then choose **Schematics → Save as schematic…**. Add notes so you can distinguish versions later. Open **Browse schematics…** to preview a build, restore a version or recover a deleted file from **Trash**. Files live under `schematics/`. Versions and trash stay on disk until removed.

In **Paste & Schematics**, choose **Block only** for empty inventories and default settings. **With data** preserves inventories and settings. Check machine IDs and facing after rotating or changing packs. Replacing a material discards its old block entity data.

## World utilities

| Tool | When to use it |
| --- | --- |
| **Inspect** | Right-click to pin a block and copy its registry name. Switch to **Measure** to place pins and measure between block centers. |
| **Erase** | Use **Single** for one block or **Connected** to follow touching faces of the same variant within a radius. |
| **Flood Fill** | Pin a starting point. **Downward** spreads through air sideways and down. **Recursive** can climb back to the pin’s level. Check openings first. |
| **Surface / Liquids** | Pin a pool and choose **Drain** to remove connected liquid of that kind. **Still** stops flow. **Thaw** melts ice and removes snow layers. |
| **Lighting** | Select the affected area and recalculate block light, sky light or both. **Lighting changes cannot be undone.** |
| **Biome & Regen** | **Biome** changes biome data while keeping blocks. **Regenerate** replaces the selection with generated terrain. Back up first. |
| **Entity Cleanup** | Choose a selection or radius, check the entity types and review removal. Only loaded entities are affected. Players and mounted entities stay. |

## Undo and backups

- **Wrong selection?** Use **Select → Undo selection**. For path pins and Recolor drafts, **Ctrl+Z** can undo a draft change. Choose **Edit → Undo world edit** to target the world explicitly.
- **Unsure which edit to undo?** In **History**, use the frame button to look at an edit. Clicking the row itself can undo or redo several steps. Read the count first.
- **Job still running?** Use **Stop Job** when available. Completed writes remain in the world. Check History before starting another edit.
- **Leaving the world?** Undo unwanted **Session only** edits first. History is per player and dimension. A save retains up to 64 steps within a size budget.

If a preview is incomplete near unloaded chunks, move closer or reduce the selection before applying. If something goes wrong, [report a bug](https://github.com/Worive/Forma/issues/new?template=bug_report.md) with the Forma and GTNH versions, the tool settings and the steps that reproduced it.
