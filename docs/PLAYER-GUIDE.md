# Playing Forma

[Install Forma](../README.md#first-edit) and open a Creative test world. Press **Right Shift** to open the workspace. Rebind it under **Options → Controls → Forma**. On a server, editing also requires command permission level 2 or higher.

**Early beta.** Keep a backup outside the game. Use a copy of your world for large edits or builds with modded machines.

[Controls](#everyday-controls) · [Workspace](#arrange-the-workspace) · [Selections](#select-a-region) · [Materials](#change-a-building) · [Roads and copies](#build-a-road-and-repeat-a-section) · [Terrain](#shape-a-valley) · [Schematics](#schematics) · [Utilities](#world-utilities) · [Undo](#undo-and-backups)

## Your first edit

1. Choose **File → Guide first edit**. Right-click opposite corners of a small patch of ground. Pick both at the same height for a floor one block thick.
2. Choose **Fill / Replace** and pick a material. Hold **O** to see the original, then **I** to see what would change. Check the dimensions and block count before applying.
3. Apply the fill. Open **History** and undo it. If the selection is wrong, use **Select → Undo selection** to change the outline without touching the blocks.

## Everyday controls

| Default | Action |
| --- | --- |
| Ctrl+Tab | Search [all 23 tools](TOOL-CATALOG.md) and their actions |
| Left-drag · WASD · Space / Shift | Look around, fly, rise or descend |
| G over a placed block | Reopen your saved build in this dimension without moving the camera |
| Left Shift + drag a selection handle | Preview copies with a move handle or extend a face with a resize handle |
| Ctrl+left-drag · Ctrl+right-drag · Ctrl+wheel | Orbit, pan or zoom |
| F · Shift+F · F4 | Frame the selection, frame the block under the pointer or hide the panels |
| B · P | Switch to Select or Shape & Path |
| Alt+left-click | Sample a block as a material |
| H · arrow keys · Page Up / Down | Cycle handles, nudge horizontally or move vertically |
| Hold O · hold I · Ctrl+I | Compare with the original, show differences or keep differences visible |
| Enter · Esc | Confirm a placement or cancel the current interaction. When idle, Esc opens Minecraft’s game menu inside the active viewport. Choose Options → Video Settings to change clouds. Back to Game resumes editing |
| Ctrl+Z · Ctrl+Y | Undo or redo in the active editing context |

Forma remembers your flight speed. With multiple camera tabs open, closing and reopening the editor in the same world session restores the split layout and camera angles. A single view starts at your current position.

Use **View → Orthographic** to check alignment without perspective. Save a useful angle under **Navigate → Camera views…**. At 100% scale, use a window of at least 960 × 540. Press **Ctrl+−** to reduce the interface scale or **Ctrl+=** to increase it.

## Arrange the workspace

The default **Auto** sidebar groups tools by task and shows each name beside its icon. Click a group heading to fold or expand it. In narrow windows, **Auto** switches to an icon strip. Choose **View → Tool sidebar · List** to keep names visible at smaller widths.

Choose a material or reuse a recent swatch in the right inspector. **View → Pin Materials** opens a searchable block browser on the left. If you prefer icons, choose **Grid** to fit the browser below the tools or **Icons** for a narrow strip. **Weighted** and **Pairs** keep their rows in the inspector. Recolor makes room for its own browser by switching to the strip.

Type in **Find** or press **Ctrl+Tab** to search. Try `road` and right-click **Road / bridge deck** to pin that action to **Favorites**. It opens directly in road mode. Clear the search and pin **Shape & Path** separately to open the tool without choosing a mode. Favorites survive restarts. Right-click again to unpin.

Under **View**, you can also pin **Clipboard**, **Mask** or **History** across tools. If a panel says **needs space**, enlarge the window or reduce the interface scale.

Drag a panel’s title to the left or right edge to dock it, above or below another panel to stack them, or over the world to float it. Drag a side grip to resize a column or a divider to share height. Resize a floating panel from its right or bottom edge. Only one panel floats at a time. Floating another docks the previous one on the right. Small windows may combine or hide panels until there is room.

Forma remembers the current layout when you close the workspace. Under **View → Workspace layouts…**, use **Save this layout** and **Load** with three separate slots. Try Materials and Mask in slot 1 for painting, then Clipboard and History in slot 2 for copying. **View → Reset workspace layout** restores the defaults and keeps all three slots.

## Select a region

- **Select** works well for rectangular rooms. Add another box for a wing, subtract a courtyard or intersect to keep only the overlap. Save a boundary under **Select → Named selections…**.
- **Lasso / Polygon** follows an irregular footprint. Right-click at least three points around the perimeter, then choose the depth. **Connected surface** bridges steps by default. **Thin surface** stays one block thick. **Solid columns** selects the whole footprint from the lowest corner to the highest. Use **Ctrl+Z** and **Ctrl+Y** to correct points on a polygon or convex hull.
- **Magic Wand** follows connected blocks. Hold right-click to preview, drag across other materials to include them, then release. Hold **Shift** to add, **Alt** to subtract or both to intersect. If the selection spills into a neighboring roof, set the gap to zero and turn off diagonals.
- **Shape Select** can bound a dome or tower. For a sphere, pick the center and a point on the surface. For a cylinder, pick the center and radius, then set the height. **Chunk** selects the full height.

To mark a point in midair, choose **Guides → Construction plane**, right-click a face and aim along its plane. Choose it again to clear it.

For a chunk-aligned workshop, enable **Guides → Chunk borders**. **Snap resize to chunks** turns on the grid and snaps X and Z faces to 16-block boundaries. Height keeps the normal drag step. While dragging, the size label shows how many chunks the box touches along X and Z. Turning off the borders also turns off chunk snapping.

To inspect a service floor, select the room, choose **Isolate** and open **Cutaway → Single layer**. Step through the floors or change the axis for a vertical slice. This changes what you see and can pick. Edits still use your full selection.

In **Inspect**, right-click an Electric Blast Furnace, Vacuum Freezer, Implosion Compressor, Large Chemical Reactor or GregTech Coke Oven controller. Set clearance to 0 for the machine alone or add up to 16 blocks on each horizontal side for service access. When its alignment is available, **Select machine bounds** replaces your selection with the expected volume, including air. To build around the machine, select a larger room first, pin the controller and choose **Exclude from selection**. The cutout includes internal air. While you stay in Inspect, **Undo selection** and the toolbar Undo and Redo actions change the selection. To undo a world edit, use **Edit → Undo world edit**. This only changes the current selection and does not check assembly or protect against later edits outside that selection.

## Change a building

**Fill underwater.** Overlay places one layer directly on the highest block in each selected column, looking through air and liquids. Nearest fills selected air and liquids with surrounding materials. It never copies water or lava into empty space.

When filling an empty box with one opaque block type, the preview can show just the outer faces. **Fill** still fills the interior. If the preview reports unloaded chunks, Apply is blocked. Move closer or select a smaller area and wait for the preview to refresh.

**Check preview size.** Forma can preview up to 262,144 cells for a fill. A warning over the viewport means the full edit cannot be shown. Reduce the selection or review the fill before continuing. Editable groups have a separate size limit.

**Pick a variant.** Click a recent swatch to reuse a block. In the block picker, search for `wool`. Turn on **Group** to collect variants by registry ID, open the numbered tile and choose a color. For red wool, search for `minecraft:wool:14` directly.

Use **Color** to find similar blocks or **Sets** to browse saved materials. Choose **Blocks** to return to your search. Drag the title to move the picker, or drag an edge or corner to resize it. Each workspace layout remembers the size and position across sessions, separately for live previews. **View → Reset workspace layout** restores the default placement.

**Build a mix quickly.** Choose **Weighted → Add block**. Hold Left Shift and click several variants to add them without closing the picker. Release Shift and click the last block, or press Esc to finish with the blocks already added.

**Preview a color gradient.** Select an area, choose **Fill → Single** and pick a starting block. Reopen the output picker and choose **Color**. Adjust Hue, Sat and Bright or paste a hex color. The nine swatches run from your block to the target color. With the same color at both ends they run from dark to light. Click one swatch to find similar blocks, or choose **Use gradient** to replace the weighted list with matches along the longest side of the selection. Adjust the gradient pins before applying the fill.

**Reuse a wall’s palette.** Select the wall and open the output picker in **Paint → Sets**. Enter a name and choose **Save selection** to keep painting with your current output. Double-click the saved row or choose **Load** to switch to that mix. **Sample selection** uses it immediately. Four red wool blocks for every yellow block give a 4:1 mix. The picker accepts up to 32 non-air variants and may round large ratios. Hover over a disabled action to find an unavailable variant or block entity.

**Share a mix.** Select a saved set and choose **Copy**. Send the copied text to another builder. They can copy that text and choose **Paste** in **Sets**. This saves the variants, weights and pattern. Gradient endpoints stay local. Identical sets are reused and different mixes with the same name get a numbered suffix. Check for missing blocks before choosing **Load**, which uses the available variants.

**Shade a wall.** In a weighted mix, choose **Shade** for light from above and the northwest or **Occlusion** to bring out recesses. Adjust **Strength** and check the preview on a corner. These patterns choose blocks from the mix and leave the world lighting alone.

If a saved wall revision conflicts with a hand-cut opening, **Replace matching trim…** opens a fresh Replace preview for a compatible trim-only change. Check every match inside the wall bounds, including any hand-placed blocks of the same material.

**Replace one material.** Select the building, choose **Fill / Replace → Replace**, then set **From** and **To**. In Grid mode, look for **Replace output** below the tools. Sample an existing block with **Alt+left-click**. Check windows and trim in the difference view. A **Mask** restricts which destinations can change. For example, restrict a fill to air to preserve existing masonry.

**Recolor a façade.** Choose **Recolor** and right-click a wall to pick its group. Click its texture to browse replacements. Try **Mix** for a weathered wall or **Gradient** for a transition along an axis. Use **Limit area** to change only the lower floors. Choose **Lock** on a group to keep its current output through palette changes, generation and **Reset all**. The status shows how many groups are locked. **Unlock** lets you change the output again. Use **Exclude** to leave the original blocks alone. Return to **After** before applying.

**Hollow Existing** keeps a shell along exposed faces. If you type a thickness, press **Enter** to accept it or **Esc** to discard it. Clicking the action while typing discards the draft without changing the world. Check thin walls and openings, then choose **Air → Clear interior** for an empty room.

For a weathered wall, mix clean blocks first and stained blocks later. Choose **Damp**, adjust **Height** and **Strength**, then reseed to vary the pattern near the ground. Save the mix to reuse it.

Use **Mask → Any face** to cycle through **Top**, **Sides** and **Rim**. Rim requires both an open top and an open side. Air and liquids count as open. For edits that use the mask, **Skip devices** protects target blocks recognized as machines or block entities. It cannot prevent indirect changes from neighboring blocks.

**Keep a corridor open.** Select the space and choose **Mask → Reserve selection**. Change your selection to the area to build in. Reserved boxes protect both blocks and empty clearance even when the tool ignores ordinary mask filters. **Show** outlines the boxes without changing your selection. **Hide** or Undo closes the inspection. **Clear reserved** keeps the other mask settings. You can reserve up to 16 boxes of up to 65,536 blocks each. With ordinary filters off, **Ignore reserves once** allows the next edit inside all reserved boxes. Review the preview first. Choose **Protect** or switch tools to cancel the override.

## Build a road and repeat a section

1. Choose **File → Road guide**. Right-click the ends and drag the pins to follow the terrain. Click **Delete** in the inspector to remove the focused pin. The **Delete** key clears all path pins. **Backspace** or **Esc** removes the last pin while drawing.
   - Choose stone for **Deck** and cobblestone for **Edge & curbs**. **Reset** lets the edges follow the deck again.
   - Focus a pin and use **Override** to change the surface halfway to each neighboring pin. In pinned **Materials**, choose **Deck**, **Edge** or the numbered **Pin** before clicking a block. Check the preview and choose **Place path**.
2. Use **Shape & Path** for arches, roofs or stairs. **Edit → Revise last shape or path** reopens an editable design. Adjust its pins or dimensions and apply when ready.
3. Select a finished section. Choose **Stack → Line**, pick a direction and set **Air gap (blocks)**. Zero puts copies edge to edge. A gap of two leaves two blocks untouched between copies, even if they already contain a wall. Choosing a direction resets the gap to zero. For a circular layout, try **Rotated copies** around a pivot. Check the far end of the preview for gaps.
4. Use **Move Blocks** to reposition the original. To keep it, use **Ctrl+C** then **Ctrl+V**. Right-click to pin the copy, **Ctrl+R** to rotate, **Ctrl+F** to mirror and **Enter** to paste.

**Close an outline.** Right-click at least three different positions along a path, then right-click the starting position again. The last span joins the first pin. Click a pin handle to focus it without closing the path. Undo reopens the outline. Surface profiles stay separate so they can share an endpoint.

For a custom canopy, choose **Shape & Path → Path → Surface**. Draw one edge, then draw the opposite edge starting at the same end. Set **A pins** to the number of points on the first edge. The edges can have different numbers of pins. Adjust the pins and **Thickness** (1–12 blocks) in the preview. Steep changes can leave steps where the thickness direction changes. Forma fills small diagonal gaps and identifies the first repair in the inspector. Two pins can share a position and still be edited separately.

If the sheet twists, choose **Reverse B**. To move the split, focus the last pin of the first edge and choose **End A here**. Each edge needs at least two pins. On smooth curves, edit **In** and **Out** to adjust how the curve approaches and leaves the focused pin.

For lamps or supports, copy a small build and choose **Path → Array**. Adjust **Spacing** along the line. Copies keep their original orientation by default. To turn them with a bend, build the original facing south (+Z) and enable **Follow path**. Copies turn in 90° steps. If a block cannot be rotated safely, turn off **Follow path** to keep its original orientation.

### Repeat an editable shape

Choose **Shape & Path → Shape** and set **Repeat** to the number of positions, including the first. Pick a direction and set **Gap** to the number of blocks to leave untouched. Three seven-block arches with a gap of two span 25 blocks. Check the preview and choose **Place group**.

To reserve a doorway, enable **Leave opening** and choose the bay to skip. Count from the pin, starting at 1. For example, five positions with bay 3 open give you two arches on each side. You can build in the opening independently. Keep the same bay open when revising the group. Turning off the opening fills that position again.

For a second material, choose **Arch ring** on an arch or arcade, **Lintel** on a door wall, or **Sill & lintel** on a window wall. Pin the shape and hover over blocks to preview the trim across the group. Press **Esc** to cancel browsing or choose **Reset** to use the main block again. Trim uses blocks without tile entities and is saved with the design. If a custom doorway blocks a revision, cancel it, select the wall and use **Replace** on the trim material to keep the doorway.

For a reusable group, turn off clipping, masks, symmetry and settling. The group can contain up to 131,072 blocks. In **Edit → Saved builds…**, choose **Reopen** to adjust the whole group or **Use a copy** to start an independent one. Shrinking a group restores the terrain under removed copies.

### Duplicate or extend a selection

Select one box with **Select**. Drag its center or an axis arrow to set the distance to the first copy. Hold **Left Shift** while dragging to see the blocks that will be copied. Scroll to add or remove copies at that spacing. For example, drag one window bay six blocks to the right, then scroll up twice to preview three new bays at six-block intervals.

Press **H** to cycle handles. **Resize** shows a small cube on an axis extending from each face. Red controls X, green Y and blue Z. Pull a cube to resize along one axis, or drag a face or edge directly. Watch the dimensions while dragging. **Move** uses arrows. In **Move Blocks** or on a pinned paste or shape, drag a rotation ring to turn the preview in 1° steps. Press **Esc** during the drag to cancel the turn. Release to see the blocks snap to the grid, then check the footprint before applying. **Ctrl+R** still turns 90° clockwise from above.

To extend a wall, select one box and hold **Left Shift** in **Resize**. The cubes turn into arrows. Pull an arrow outward to repeat the outer layer of blocks. The pull distance sets the number of layers. To fly down while these handles are visible, hold Shift while looking around with the mouse.

For a quick placement, keep Shift and the drag button held. When the apply hint appears, right-click once to place the preview and stay in **Select**. This uses the pin binding and requires **Skip air**, skipped entities, and no active mask, symmetry or settling. One undo removes the edit.

Release Shift before the mouse to move or resize just the selection. Release the mouse with Shift down to review in **Stack**. Scroll over the world to fine-tune the number of copies or layers. **Esc** cancels the drag or returns from that review to the original selection. Confirm the Stack action to place the copies in one undoable edit. If Stack shows only outlines, check the reason above the controls. Move closer to load the source, or reduce the copies to see more detail.

For a straight row of non-overlapping copies, choose **Keep copies editable…** before placing. **Edit → Repeat selection…** uses the same preview when the row is eligible. Both keep the first destination, spacing and count. The new copies form one editable group and the original stays independent. Press **Esc** in the group preview to return to the independent copies at their original spacing. Use a single axis, skip air and entities, and turn off masks, symmetry and settling. Sections containing block entity data cannot become editable groups.

For a ring, choose **Stack → Rotated copies** and pin the center. For a continuous sweep, choose **Revolve**. Use **Y** for a horizontal ring or **X** or **Z** for an upright wheel. Check the axis in the preview before applying.

### Repeat a hand-built section

Select one finished section, such as a brick pier with a stone lintel. Choose **Repeat…** beside the selection actions or **Edit → Repeat selection…**. Use **Frame group** to see all the copies. After detaching a bay, choose **Select detached bay** on the result to frame and select it. Two copies appear beside the original. Drag the arrows to move them, adjust **Repeat**, direction and **Gap**, then choose **Place group**. The count excludes the original. Empty spaces in the section leave existing blocks untouched.

Switch tools to pause an unfinished group. Choose **Resume** or return to **Shape & Path** to keep editing its placement, material names and palette history. Use **Cancel** to discard the preview.

**Try another palette.** Under **Materials**, hover over a row or focus it with **Tab** to highlight that part of every linked copy. The count excludes the source, open bays and detached bays. Click the row and hover over blocks to preview a change. Choose a block to keep it in the draft or press **Esc** to leave that row alone. You can also drop a swatch onto a row.

For example, try birch planks for both the brick piers and stone lintels. The original swatches stay separate. Use the curved arrow on the stone row to restore only the lintels, or **Reset all** to return to the captured palette. While editing the section, **Undo** and **Redo** step through draft material changes. Use **Edit → Undo world edit** for a placed build.

Your clipboard stays intact. The group saves a snapshot, so later edits to the source won’t change the copies.

**Revise in place.** Point at a block of a placed group and press **G**, even with no selection. The camera stays put. Choose **Leave opening** to skip the bay you pointed at. The red outline marks its position even when the original terrain was solid. Right-click a different bay to move the opening before applying. Clicking outside the group leaves it in place. You can also change materials and adjust the number of copies. If multiple builds overlap, choose one in **Edit → Saved builds… → Reopen**. The lookup only checks your own saved builds in the current dimension. Hold the comparison key to see the placed blocks before you apply the revision. Undo rolls back the whole revision.

Choose up to 8,192 ordinary blocks available in the palette. Complex sections can exceed the save limit. Remove entities and blocks with stored data first. Turn off masks, symmetry and settling. Sections keep their orientation.

**Repeat floors under one roof.** Select a foundation, three floors with a balcony on the third, and a roof. Choose **Edit → Repeat selection…**, set the direction to **Up** and choose **Keep ends**. Set **Bottom** and **Top** to the thickness of the foundation and roof in blocks. With **Repeat** at 3, you get nine floors, three balconies and one roof. Set either thickness to zero to repeat that end too. A gap separates the repeated parts only.

The same technique works horizontally for a wall between two pillars. Keep ends appears on sections at least three blocks long along the chosen axis. Changing to a different axis clears the fixed ends. **Leave opening** and **Detach bay** apply to whole repeated sections. To return to those controls, turn off **Keep ends**.

Choose **Names** and label each original material, for example Frame or Glass. Choose **Done** to return to replacements. If you give two roles the same block, you can still change them separately later. Apply a rename to save it even when the blocks stay the same. Undo restores the previous names.

To share an open section, choose **Schematics → Copy section code** and send the text. The other builder selects the destination and chooses **Schematics → Preview section code**. The preview starts at the minimum corner of the active box. It includes names, replacements and spacing. The copy has no link to the original build.

### Detach a bay for custom work

To customize one pier in a complete group of at least two bays, point at the pier and press **G**. Choose **Detach bay…** and check the amber highlight. Right-click a different bay or change its number to move the highlight. Count from the original pin, starting at 1. Confirm with **Detach bay**. You can now edit those blocks independently. **Cancel** returns to the group settings without changing ownership.

**Leave opening** skips a position and can restore the terrain under a previously placed bay. **Detach bay** keeps every block in place. The group remembers the detached space even if you shorten the row. The inspector shows the detached bay number. If a later revision would build there, choose **Skip detached bay** or move the group clear.

Detach before changing the group settings or editing the blocks by hand. Each group can have one detached bay. Undo and redo of the detachment change group membership without changing blocks. If you undo detachment after customizing the bay, those edits may conflict with the next group revision.

### Adjust a paste

Before pressing **Enter**, use **Ctrl+Z** and **Ctrl+Y** to undo and redo pins, moves, turns, mirrors and pivot changes. For example, pin a copy and rotate it. Undo once to reverse the rotation and again to let the copy follow the cursor. When you reach either end, the shortcut stops. To change placed blocks, choose **Edit → Undo world edit** or **Redo world edit**, or open **World edit history** under **Edit**.

Switch tools to pause. Return to **Paste & Schematics** with the same clipboard to resume the preview and its undo steps. Replacing the clipboard or closing the workspace discards the paused draft. **Esc** during a handle drag cancels the drag. With the preview active and no other controls open, **Esc** discards the placement.

**Paste air** can clear existing blocks. Pin the preview and wait for the removal highlights before confirming. If a new block would be cleared or a highlighted block changes type or metadata, Forma blocks the paste. Review the refreshed highlights and confirm again. If Forma cannot check the whole paste, load the destination chunks, reduce the selection or turn off **Paste air**.

**Stamp terrain.** With a floating paste and **Paste air** off, enable **Follow ground**. Right-click to place a detail on solid ground. **Turn 90°** rotates the next upright preview after each successful stamp. Esc stops stamping. Use up to 4,096 ordinary blocks without devices or entities. If the detail would hit another block or cross a mask, Forma outlines the blocked position in red and skips the stamp.

A successful paste clears its adjustment history. With **Keep placing** or **Stamp grid** enabled, the next preview starts with a fresh history. Otherwise placement ends and **Ctrl+Z** undoes the world edit. To revisit the last placement while repeating copies, use **Edit → Undo world edit** before adjusting the next preview. A successful undo can restore the previous position and its adjustment history.

## Shape a valley

Start with a short stretch of hillside. Aim before clicking. Height brushes show the new surface and mark removals in red. With the brush held over the same ground, adjusting strength or falloff reuses the sampled surface heights. Drag to extend the preview, release to apply one stroke or press Esc to cancel. Smooth, Gravity and Naturalize show their working footprint.

At a shoreline, **Raise** and **Flatten** can build up the ground beneath water. Only the liquid blocks occupied by the new terrain are replaced. Undo restores them.

**Sculpt & Raise** starts at size 10 and remembers its width separately from the other brushes. Switch to a narrow Paint brush and back to resume sculpting at the previous width.

**Build or carve a sphere.** In **Sculpt & Raise**, choose **Sphere brush · Material / Air**. You can also search for **Sphere brush**. This switches to **Paint** with **Fill volume** on. The shortcut uses Paint’s saved width and increases a one-block brush to five blocks. Aim at a block to center the sphere there. Choose a material to replace the volume, including empty cells, or search for **Air** (`minecraft:air`) to carve. Volume strokes skip bedrock and block entities. Turn off **Fill volume** for ordinary surface painting. Air also works as an explicit Fill or Replace output. Check the removal preview before applying. Undo restores one stroke or edit at a time.

1. In **Sculpt & Raise**, use **Lower** for the valley floor and **Raise** along the banks. Try **Soft** falloff with **Taper** at 35% for a broad, level center. At 100% the strength fades across the whole radius. **Flat** uses full strength throughout. Use **Terrace** for stepped slopes or **Riverbed** for a channel.
2. Run **Smooth Brush** across sharp transitions. **Erode** favors cutting back protrusions. **Build up** favors filling gaps. Check both sides of narrow ridges.
3. Use **Paint** to break up uniform surfaces. In **Vegetation**, choose **Plants** for meadow or woodland patches. For custom trees, select the ground and the air above it, then use **Scatter** with a schematic or clipboard. Density controls how often a column is tried. Spacing sets the minimum distance between centers. Both modes reuse the ground scan while you adjust density.

**Gravity** treats protected cells as barriers. A block above a reserved corridor stops above it, even when the corridor is empty. If a mask changes during planning, check the area and try the stroke again.

To scatter variations you built by hand, copy the first tree and choose **Vegetation → Scatter → Pin clipboard**. Copy another tree, then pin it too. You can mix up to eight sources, including schematics. Select the destination again and check the preview. Scatter reuses its ground scan as you adjust settings and refreshes the preview when terrain changes. Wait for the preview to finish calculating before applying. The mask rejects an entire copy if any part is blocked. Apply keeps the seed, so undoing on unchanged terrain brings back the same layout. Choose **New layout** to roll another distribution.
4. To reuse the landscape, **Schematics → Heightmap…** saves the top solid blocks as a PNG. East is right and south is down. Previewing an imported heightmap replaces the clipboard.

Choose **Soft** falloff in Sculpt for a smooth transition at the edge of a stroke.

Use **Mask → Any slope** to cycle between flat ground, a one-block step and a steep edge. Forma checks the largest step to the four horizontal neighbors. The filter works on the ground and the cell directly above it.

To leave clearance around a track, add its block under **Nearby blocks**, choose **Avoid** and set **Radius** to 1–3 blocks. **Near** keeps only positions within that distance. The radius includes the block itself and extends in all directions. Keep the area loaded and avoid changing the surroundings while the edit runs.

For procedural work, **Generate / Deform** can place blocks where an expression is positive, remap where blocks are copied from or distort a region with seeded noise. Start with a small box and keep the seed fixed while adjusting strength.

For a reusable radius, choose centered coordinates and enter `radius=4; x^2 + z^2 < radius^2`. Up to three leading integer assignments from 0 to 256 become sliders. Save the expression in **Presets** to reuse it with the current material, selection and mask.

To cut a vertical opening from the center of that shape, enter `x^2 + z^2 < 1` under **Add operation** and choose **Cut**. **Union** adds matching positions and **Keep** narrows the current result. Operations run from top to bottom. Pause a row to compare, or move it to change the order. The undo arrow beside the operations changes the formula draft. The complete expression, including paused rows, must fit in 256 characters.

Turn on **Nodes** beside **Hollow** to follow the same operations from inputs to output. Click the base or a test to edit it. Use the arrows to page through longer designs, three operations at a time.

To keep an intermediate result, enter a name such as `wall` in **Name result** before clicking **Union**, **Cut** or **Keep**. Later, click **Use · wall** to put that result in the test field. Click again to cycle through available results. For example, save the wall, cut out windows, then intersect a later addition with the original wall using **Keep**. Edit the earlier operation to change both uses. Remove dependent tests before deleting their input.

For an existing build, select the build and some air around it. Choose **Deform** and try **Twist**. Adjust the degrees slider to turn the upper layers while keeping the base fixed. **Taper**, **Shear** and **Bend** work the same way. Zero restores the original sampling. These examples use normalized coordinates and repeat edge blocks where the source would fall outside the selection.

To share a formula, choose **Presets → Copy design** and send the copied text. The recipient can use **Paste design…**, adjust named sliders and choose **Load preview** to replace the current draft. The selection, mask, materials and saved slots stay local. Loading writes no blocks. Designs with named sliders open in a compact view. **Edit formula** shows the expression and **Controls only** returns to the sliders without changing the preview. If Forma reports a local copy, the text did not reach the system clipboard.

## Schematics

Copy a selection, then choose **Schematics → Save as schematic…**. Add notes so you can distinguish versions later. Open **Browse schematics…** to preview a build, restore a version or recover a deleted file from **Trash**. Files live under `schematics/`. Versions and trash stay on disk until removed.

**Copy a shell.** Choose **Architecture only** in the clipboard panel or Schematics menu before pasting or saving. This excludes recognized machines, block entities and copied entities. Excluded cells remain holes even with Paste air enabled. Use **Restore original clipboard** before loading or copying another build to recover the full source. While **Architecture only** is active, Paste also skips destination blocks with block entities and recognized GregTech machines, even under copied air. Restoring the original clipboard restores your normal paste settings. Forma saves that protection with new shells and restores it when you load them. Saved shells contain no original to restore. For older files without this setting, choose **Architecture only** before pasting. Switching it on or off keeps an existing pin.

**Plan a rebuild.** Hover over **Place** in schematic review or **Preview paste** in the clipboard to see source block counts. Right-click the button to copy a tab-separated report without placing anything. It lists registry names, metadata, known GregTech machine IDs, block entities to configure manually and excluded cells. Resolve missing mappings before building. The report counts source blocks before destination masks and existing terrain. Survival item costs may differ. Pin the paste to preview how many blocks would be placed or cleared and how many destinations are protected. Repeat spacing is listed separately from omissions.

**Selections with gaps.** Forma preserves the spaces between selected boxes when you save, reload or repeat a schematic. Air inside the boxes still counts as copied air. For multipart files saved with an older version, copy the original again before using **Paste air**. The old file may have recorded the gaps as air.

**Compare materials and layout.** Copy the current workshop, then open the proposed schematic for review. Choose **Copy list** for the complete build list or **Copy differences** to copy a table of additions and removals to the system clipboard. The proposed counts include repetitions and replacements in the preview. The table lists up to 128 differing block positions as local X, Y, Z offsets from each build’s minimum corner. A moved row changes positions even when totals stay the same. Positions compare block type, metadata and known GregTech machine IDs. Inventory contents and settings are excluded. A clipboard-only block may sit in a protected gap, so this list does not predict what Paste air will clear. Check the manual configuration and missing mappings separately. Your in-game clipboard and world stay unchanged.

In **Paste & Schematics**, choose **Block only** for empty inventories and default settings. **With data** preserves inventories and settings. Check machine IDs and facing after rotating or changing packs. Replacing a material discards its old block entity data. The replacement picker omits GregTech machine targets because a block variant alone cannot identify the machine. Check devices that need manual setup in the report.

If a file contains an unsupported block variant, hover over its entry to see the reason. A rejected import leaves your clipboard and pinned paste intact. Forma supports block metadata from 0 to 15. When saving an Alpha `.schematic`, block IDs must fit in 1–4095. If a block falls outside these ranges, Forma reports its position and leaves the existing file, notes and thumbnail alone. Missing registry names stay in the report when you save a schematic again. Their positions remain protected even if the missing mod becomes available later. Load the original file with the mod installed to recover the blocks.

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

**Adjust a build after Undo.** For example, after placing a path, stay in the same tool and choose **Edit → Undo world edit**. Once the undo succeeds, the pins return so you can move a bend and apply again. Changing the selection or starting another draft can prevent the old preview from returning.

- **Wrong selection?** Use **Select → Undo selection**. For section materials, path pins, Recolor and Generate, **Ctrl+Z** and **Ctrl+Y** stay in the draft. This includes Generate sliders in **Controls only**, even after Apply. Choose **Edit → Undo world edit** to target the world explicitly.
- **Unsure which edit to undo?** In **History**, use the frame button to look at an edit. Clicking the row itself can undo or redo several steps. Read the count first.
- **Grass turned to dirt?** Undo, Redo and Recolor accept changes between vanilla grass and ordinary dirt in either direction. A deliberate swap between those blocks looks the same as natural growth or decay. Other dirt variants remain distinct.
- **Someone changed a block?** If Undo or Redo encounters a conflicting edit, it leaves that block alone and removes the saved versions that could overwrite it. Select the remaining structure to start a new group.
- **Revision blocked?** Choose **Show block** to inspect the first changed or unloaded position. **Resume preview** returns to your draft. Cancel the revision to leave the world as it is.
- **Job still running?** Use **Stop Job** when available. Completed writes remain in the world. Check History before starting another edit.
- **Leaving the world?** Undo unwanted **Session only** edits first. History is per player and dimension. A save retains up to 64 steps within a size budget.

If a preview is incomplete near unloaded chunks, move closer or reduce the selection before applying. If something goes wrong, [report a bug](https://github.com/Worive/Forma/issues/new?template=bug_report.md) with the Forma and GTNH versions, the tool settings and the steps that reproduced it.
