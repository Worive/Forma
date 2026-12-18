---
title: "Select"
description: "Mark a rectangular room or combine boxes into a footprint."
sidebar:
  order: 1
---

**[Selection](/Forma/tools/#selection)** · Two opposite corners · Second pick updates the selection

Mark a rectangular room or combine boxes into a footprint.

## Mark a box

1. Press **B**. Right-click two opposite corners of the room.
2. Press **F** to frame the selection. Check the height from the side.
3. Choose **Add** and mark a second box for an annex. Use **Select → Undo selection** if it extends too far.

## Settings and behavior

**Replace** starts over. **Add** keeps both regions. **Subtract** cuts away the overlap. **Intersect** keeps just the overlap.

For a floor, pick both corners at the same Y. A 5 × 5 floor has 25 blocks. If the count is 50, check for a second layer. Save a useful boundary under **Select → Named selections…**.

### Correct an outline

Press **H** until the resize handles appear. Drag a face to change one dimension or an edge to change two. Middle-click a block to extend the active box to it. Check the dimensions before switching tools. **Clear** removes the regions and pending picks. **Undo selection** can recover cleared regions without undoing placed blocks.

To check inside a crowded workshop, use **Isolate** to see selected blocks in loaded chunks. **Show world** restores the surroundings. [Inspect hidden layers](/Forma/concepts/previews/#look-inside-a-build).

## Duplicate or extend a selection

Select one box with **Select**. Drag its center or an axis arrow to set the distance to the first copy. Hold **Left Shift** while dragging to see the blocks that will be copied. Scroll to add or remove copies at that spacing. For example, drag one window bay six blocks to the right, then scroll up twice to preview three new bays at six-block intervals.

Press **H** to cycle handles. **Resize** shows a small cube on an axis extending from each face. Red controls X, green Y and blue Z. Pull a cube to resize along one axis, or drag a face or edge directly. Watch the dimensions while dragging. **Move** uses arrows. In **Move Blocks** or on a pinned paste or shape, drag a rotation ring to turn the preview in 1° steps. Press **Esc** during the drag to cancel the turn. Release to see the blocks snap to the grid, then check the footprint before applying. **Ctrl+R** still turns 90° clockwise from above.

To extend a wall, select one box and hold **Left Shift** in **Resize**. The cubes turn into arrows. Pull an arrow outward to repeat the outer layer of blocks. The pull distance sets the number of layers. To fly down while these handles are visible, hold Shift while looking around with the mouse.

For a quick placement, keep Shift and the drag button held. When the apply hint appears, right-click once to place the preview and stay in **Select**. This uses the pin binding and requires **Skip air**, skipped entities, and no active mask, symmetry or settling. One undo removes the edit.

Release Shift before the mouse to move or resize just the selection. Release the mouse with Shift down to review in **Stack**. Scroll over the world to fine-tune the number of copies or layers. **Esc** cancels the drag or returns from that review to the original selection. Confirm the Stack action to place the copies in one undoable edit. If Stack shows only outlines, check the reason above the controls. Move closer to load the source, or reduce the copies to see more detail.

After setting the spacing, use [Stack](/Forma/tools/build/stack/) for one undoable placement or an editable row.

## Next steps

[Combine selections](/Forma/concepts/selections/) · [Fill the floor](/Forma/tools/build/fill/)
