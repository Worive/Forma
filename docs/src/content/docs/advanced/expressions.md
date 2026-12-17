---
title: "Expressions and shapes"
description: "Generate a dome and learn the three coordinate systems."
sidebar:
  order: 1
---

Select a 21 × 21 × 21 box of air. Open **Generate / Deform → Generate**, choose **Normalized** and pick a visible material. A positive result places a block.

## Build a dome

1. Enter `x^2 + y^2 + z^2 < 1` for a sphere inside the box.
2. Use `x^2 + y^2 + z^2 < 1 && y >= 0` to keep the upper half.
3. Turn on **Hollow** to retain boundary blocks. The cut across the middle is also a boundary, so check the base if you want an open ceiling.
4. Stretch the selection along X to turn the dome into a longer vault.

## Choose a coordinate system

| Mode | Units | Example |
| --- | --- | --- |
| Normalized | −1 to 1 across each axis | `x^2 + z^2 < 1` makes a cylinder that scales with the box. |
| Center | Blocks from the center | `x^2 + z^2 <= 25` keeps a radius of five blocks. |
| World | Absolute block coordinates | `y >= 64 && y < 68` keeps four world layers. |

## Syntax

Use `+ - * / % ^` for arithmetic, comparisons such as `<=` and `==`, and `&&`, `||` or `!` for logic. Try `abs(y) < 0.2` for a thin band. Functions include `sin`, `cos`, `sqrt`, `min` and `max`.

You can name a temporary value in `r = x^2 + z^2; r < 1 && r > 0.5`. The last statement gives the result. Keep expressions within 256 characters. **Go to error** locates syntax problems.

## Compose a design

For a reusable radius, choose centered coordinates and enter `radius=4; x^2 + z^2 < radius^2`. Up to three leading integer assignments from 0 to 256 become sliders. Save the expression in **Presets** to reuse it with the current material, selection and mask.

To cut a vertical opening from the center of that shape, enter `x^2 + z^2 < 1` under **Add operation** and choose **Cut**. **Union** adds matching positions and **Keep** narrows the current result. Operations run from top to bottom. Pause a row to compare, or move it to change the order. The undo arrow beside the operations changes the formula draft. The complete expression, including paused rows, must fit in 256 characters.

Turn on **Nodes** beside **Hollow** to follow the same operations from inputs to output. Click the base or a test to edit it. Use the arrows to page through longer designs, three operations at a time.

To keep an intermediate result, enter a name such as `wall` in **Name result** before clicking **Union**, **Cut** or **Keep**. Later, click **Use · wall** to put that result in the test field. Click again to cycle through available results. For example, save the wall, cut out windows, then intersect a later addition with the original wall using **Keep**. Edit the earlier operation to change both uses. Remove dependent tests before deleting their input.

## Share a design

To share a formula, choose **Presets → Copy design** and send the copied text. The recipient can use **Paste design…**, adjust named sliders and choose **Load preview** to replace the current draft. The selection, mask, materials and saved slots stay local. Loading writes no blocks. Designs with named sliders open in a compact view. **Edit formula** shows the expression and **Controls only** returns to the sliders without changing the preview. If Forma reports a local copy, the text did not reach the system clipboard.

[Warp existing blocks](/Forma/advanced/deform/)
