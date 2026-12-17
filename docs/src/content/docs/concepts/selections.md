---
title: "Selections"
description: "Choose a boundary and combine regions without writing blocks."
sidebar:
  order: 1
---

A selection marks where a later operation will work. Changing the outline leaves the blocks in place.

| If you know… | Start with |
| --- | --- |
| Two opposite corners | [Select](/Forma/tools/selection/select/) |
| The footprint of a building | [Lasso / Polygon](/Forma/tools/selection/polygon/) |
| Which blocks connect | [Magic Wand](/Forma/tools/selection/wand/) |
| A center and radius | [Shape Select](/Forma/tools/selection/shape-select/) |

## What will change?

Imagine a wall five blocks wide and three blocks high with a single glass pane in the center. The other fourteen blocks are brick.

| Decision | Setting | Result |
| --- | --- | --- |
| Where can the tool work? | Select the whole wall, one block deep. | The boundary contains 15 positions. |
| Which positions may change? | In Fill / Replace, set the [mask](/Forma/concepts/masks/) to **Only** brick. | The 14 brick positions qualify. The glass stays put. |
| What goes there? | Choose stone or a [weighted mix](/Forma/concepts/patterns/) of stone and cobblestone. | Each qualifying position gets an output. |

Hold **I** to see differences. An eligible block can still be unchanged if the output matches what was there. A smaller difference count alone doesn’t mean the selection is wrong.

[Protect windows while painting](/Forma/guides/weather/#protect-windows-with-a-mask)

## Build a courtyard selection

1. **Replace** with a box around the main hall.
2. **Add** a second box covering the side wing.
3. **Subtract** the courtyard. Look from below for a floor you meant to retain.
4. **Intersect** with a one-layer box to keep only the floor of that footprint.

Use **Select → Undo selection** to reverse the last boundary change. For later work save it under **Select → Named selections…**. To keep the actual blocks, [save a schematic](/Forma/schematics/library/).
