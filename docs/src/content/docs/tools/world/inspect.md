---
title: "Inspect"
description: "Identify a modded block or measure a route between block centers."
sidebar:
  order: 7
---

**[Utilities & World](/Forma/tools/#utilities--world)** · A loaded target · Read-only

Identify a modded block or measure a route between block centers.

## Identify a block

1. Right-click a block in **Block** mode to pin its details.
2. Choose **Copy block ID** to copy the registry name. Check metadata separately because several variants may share that name.
3. Switch to **Measure** and right-click two or more points in route order.

## Settings and behavior

Distance runs between centers. Two adjacent blocks measure one block apart, though a selection covering both is two blocks wide. For a straight run from X=10 to X=20, the distance is 10 and the inclusive width is 11.

Each extra pin adds another segment. Focus an existing pin to remove it. Use a straight two-pin measurement when sizing a single span.

### Measure a bend

Choose **Measure**. Place one pin at the start, one at the corner and one at the end. A three-block run followed by a four-block run has a route length of seven, even when the direct distance is five. Focus the middle pin and use **Remove pin** or **Delete** to compare.

If **Copy block ID** is disabled, switch to **Block** and pin a target in a loaded chunk.

### Plan service clearance

In **Inspect**, right-click an Electric Blast Furnace, Vacuum Freezer, Implosion Compressor, Large Chemical Reactor or GregTech Coke Oven controller. Set clearance to 0 for the machine alone or add up to 16 blocks on each horizontal side for service access. When its alignment is available, **Select machine bounds** replaces your selection with the expected volume, including air. To build around the machine, select a larger room first, pin the controller and choose **Exclude from selection**. The cutout includes internal air. While you stay in Inspect, **Undo selection** and the toolbar Undo and Redo actions change the selection. To undo a world edit, use **Edit → Undo world edit**. This only changes the current selection and does not check assembly or protect against later edits outside that selection.

## Next steps

[Choose materials](/Forma/concepts/materials/) · [Draw a road](/Forma/guides/road/)
