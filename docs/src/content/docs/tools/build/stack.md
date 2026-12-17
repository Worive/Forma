---
title: "Stack"
description: "Repeat a selection in a line, around a pivot or as a continuous sweep."
sidebar:
  order: 6
---

**[Build & Transform](/Forma/tools/#build--transform)** · A selection and a step or axis · Enter places the copies

Repeat a selection in a line, around a pivot or as a continuous sweep. The original stays in place. Start with one bay or pillar and inspect the preview before confirming with **Enter**.

## Line

| Desired result | Control |
| --- | --- |
| Touching copies | Choose **+X**, **−X**, **+Y**, **−Y**, **+Z** or **−Z**. This resets the other axes. |
| A fixed gap | Set **Air gap (blocks)** after choosing a direction, or edit the X/Y/Z step directly. A four-block bay with a one-block gap needs a step of five. A gap leaves existing blocks between the copies untouched. Choosing another direction resets the gap to zero. |
| Fit a fixed distance | Right-click a face to set the end from the source minimum corner. Changing the count refits the spacing in whole blocks. Drag the first copy or edit its fields to release the end. |
| Extend both ways | **Both sides** repeats the count on each side. Check **Copies per side** before applying. |
| Meet the ground | **Snap to ground** calculates the first copy’s Y step. Later copies repeat that step, even on uneven ground. |

**Select result** selects the copy regions, including skipped cells. If bays drift as you increase the count, switch from an endpoint to a fixed step.

## Rotated copies

Choose **Y** for a horizontal ring or **X** or **Z** for an upright ring. Right-click a block to pin the axis. Drag the axis to move it. Keep the source away from the pivot so copies have room. **New copies** excludes the original. Three new copies make four positions at 90° intervals. Eleven make twelve positions at 30° intervals.

Set **Rise** to raise each successive copy by that many blocks, or use a negative value to descend. Between quarter turns, blocks snap to the grid and keep their original facing. Check stairs and directional blocks from above. [Rotating a single bridge](/Forma/schematics/placement/#can-i-rotate-a-bridge-by-30-degrees).

## Revolve

Select a thin vertical profile and pin an axis outside it. Choose a clockwise sweep from 1° to 360°. Try 90° to inspect a quarter of a tank before making the whole shell. Moving the axis farther away increases the tank radius.

## Overlap and data

**Skip air** protects destination blocks corresponding to empty source cells. A mask restricts copy destinations. Later copies win overlaps. Check [block entity settings](/Forma/tools/build/paste/#settings-and-behavior) before duplicating containers. Separate entity inclusion is available for Line.

## Keep copies editable

For a line of non-overlapping copies, choose **Keep copies editable…** before placing, or start with **Edit → Repeat selection…**. This creates a saved group you can reopen. Use one axis, **Skip air**, skipped entities and turn off masks, symmetry and settling. Blocks with stored data cannot become editable sections. See [repeat and revise a hand-built section](/Forma/guides/editable-sections/).

[Repeat a factory bay](/Forma/guides/repeat/) · [Array along a path](/Forma/tools/build/shape/#edit-a-route)
