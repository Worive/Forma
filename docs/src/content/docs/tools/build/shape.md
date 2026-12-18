---
title: "Shape & Path"
description: "Draw roofs, arches, stairways, roads and curves from adjustable points."
sidebar:
  order: 4
---

**[Build & Transform](/Forma/tools/#build--transform)** · A material or clipboard and placement points · Enter places the preview

Draw roofs, arches, stairways, roads and curves from adjustable points.

## Pin and place

1. Press **P**. Choose a shape, set its dimensions and pick a material.
2. Right-click to pin the shape preview. For a path, right-click points and drag pins to change the route. Click **Delete** in the inspector to remove the focused pin. The **Delete** key clears all path pins. **Backspace** or **Esc** removes the last pin while drawing.
3. To rotate a pinned shape, press **H** until the rings appear. Drag a ring in 1° steps. Release to check the grid placement or press **Esc** during the drag to cancel the turn.
4. Apply the design. Use **Edit → Revise last shape or path** to reopen an editable design.

## Settings and behavior

### Shapes

Try a box, ellipsoid, cylinder or pyramid for massing. Rectangle and ellipse occupy one horizontal layer. Link X and Z for equal spans. For an arcade, each opening needs at least three blocks. Hollow arches trace the curve while solid arches fill above it.

Window and door walls leave existing blocks in openings. For roofs choose gable, hip, barrel or shed. Spiral and switchback stairs fit different footprints.

### Paths

A radius of zero draws a one-block line. Road width controls the deck. Odd widths center it on pins. Add curbs and set pier spacing above zero for supports. Piers cross up to 64 blocks of air or water.

Use **Stairs** for a one-block route with steps on climbs. For **Profile**, copy an upright slice one block thick to sweep along the route. **Array** repeats a clipboard at intervals. Copies keep their orientation by default. Enable **Follow path** to turn supported copies in 90° steps. Build the original facing south (+Z). If a block cannot be rotated safely, turn off **Follow path**. Check tight bends for overlaps. Switching to shapes pauses a pinned path.

### Size and boundaries

Use **Separate X/Z** to stretch a footprint independently along each horizontal axis. Linking again uses X for both. Each dimension can reach 100 blocks. **Clip to selection** keeps the placement inside the current region. Check this first if part of the preview disappears.

### Edit a route

- Click **+** on a span to insert a pin. Use **Previous** and **Next** to focus neighboring pins. A path accepts up to 64 points and a total length of 1,024 blocks.
- Use straight segments for sharp corners, smooth bends for a road or sag for a hanging cable. **Slack** sets the drop relative to span length. **Arch upward** reverses it.
- A path radius can run from 0 to 6. A pin’s radius blends toward adjacent pins. Use the reset control to inherit the route setting again.
- **Curbs** add a block above each edge and leave both ends open. Reset the edge material to follow each pin’s material. Pier spacing of zero disables supports.
- For an array, copy one section first. Spacing follows the length of the route. Inspect the inside of a bend for collisions before placing.

### Close an outline or span two edges

Right-click at least three different positions along a path, then right-click the starting position again. The last span joins the first pin. Click a pin handle to focus it without closing the path. Undo reopens the outline. Surface profiles stay separate so they can share an endpoint.

For a custom canopy, choose **Shape & Path → Path → Surface**. Draw one edge, then draw the opposite edge starting at the same end. Set **A pins** to the number of points on the first edge. The edges can have different numbers of pins. Adjust the pins and **Thickness** (1–12 blocks) in the preview. Steep changes can leave steps where the thickness direction changes. Forma fills small diagonal gaps and identifies the first repair in the inspector. Two pins can share a position and still be edited separately.

If the sheet twists, choose **Reverse B**. To move the split, focus the last pin of the first edge and choose **End A here**. Each edge needs at least two pins. On smooth curves, edit **In** and **Out** to adjust how the curve approaches and leaves the focused pin.

### Repeat a shape

Choose **Shape & Path → Shape** and set **Repeat** to the number of positions, including the first. Pick a direction and set **Gap** to the number of blocks to leave untouched. Three seven-block arches with a gap of two span 25 blocks. Check the preview and choose **Place group**.

To reserve a doorway, enable **Leave opening** and choose the bay to skip. Count from the pin, starting at 1. For example, five positions with bay 3 open give you two arches on each side. You can build in the opening independently. Keep the same bay open when revising the group. Turning off the opening fills that position again.

For a second material, choose **Arch ring** on an arch or arcade, **Lintel** on a door wall, or **Sill & lintel** on a window wall. Pin the shape and hover over blocks to preview the trim across the group. Press **Esc** to cancel browsing or choose **Reset** to use the main block again. Trim uses blocks without tile entities and is saved with the design. If a custom doorway blocks a revision, cancel it, select the wall and use **Replace** on the trim material to keep the doorway.

For a reusable group, turn off clipping, masks, symmetry and settling. The group can contain up to 131,072 blocks. In **Edit → Saved builds…**, choose **Reopen** to adjust the whole group or **Use a copy** to start an independent one. Shrinking a group restores the terrain under removed copies.

For a hand-built section, use [Keep copies editable](/Forma/tools/build/stack/#keep-copies-editable) or the [editable section guide](/Forma/guides/editable-sections/).

A pinned path can be paused while working on a shape. Return to path mode to resume its pins. [Undoing pins and world edits](/Forma/help/safety/).

## Next steps

[Build a curved road](/Forma/guides/road/) · [Repeat a bay](/Forma/guides/repeat/)
