---
title: "Generate / Deform"
description: "Create a shape with math or resample existing blocks to warp a region."
sidebar:
  order: 4
---

**[Brush & Terrain](/Forma/tools/#brush--terrain)** · A selection or brush · Check the coordinate system first

Create a shape with math or resample existing blocks to warp a region.

## Generate a sphere

1. Select a small empty cube. Choose **Generate → Normalized** and a material.
2. Enter `x^2 + y^2 + z^2 < 1`. Toggle **Hollow** to compare a shell with a solid sphere.
3. Check the footprint before applying. Use **Go to error** if the expression fails to parse.

## Settings and behavior

**Generate** writes where the expression is positive. **Deform** assigns the source coordinates to read for each destination. **Distort** offsets those reads with seeded noise.

**Selection** evaluates the whole region. **Brush** evaluates each dab and an existing selection bounds the stroke. With normalized coordinates, changing the brush width also scales the shape.

### What each value controls

| Setting | Effect |
| --- | --- |
| Normalized | Each axis runs from −1 to 1. A longer selection stretches the same formula. |
| Center | The origin follows the center. One unit is one block. |
| World | Coordinates stay fixed when the selection moves. |
| Hollow | Keeps generated blocks beside a position outside the shape, including cut faces. |
| Scale, Strength, Seed | In Distort, control the distance between noise samples, maximum offset and repeatability. |

On a brush stroke, right-drag and release to commit. Press **Esc** while dragging to abandon it. Test resampling on simple blocks before using a larger selection.

### Reuse a design

Use **Presets** to save an expression or share a design code. Named sliders make reusable dimensions easy to change. **Nodes** shows the order of the operations and lets you focus a test to edit it. See [formula operations and sharing](/Forma/advanced/expressions/#compose-a-design).

## Next steps

[Expression cookbook](/Forma/advanced/expressions/) · [Control distortion](/Forma/advanced/deform/)
