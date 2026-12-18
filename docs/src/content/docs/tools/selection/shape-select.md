---
title: "Shape Select"
description: "Select an existing round tower, dome, convex volume or chunk."
sidebar:
  order: 4
---

**[Selection](/Forma/tools/#selection)** · A target or control points · Check the outline before confirming

Select an existing round tower, dome, convex volume or chunk.

## Select a round tower

1. Choose **Cylinder**. Right-click the center block at the **base** of the tower.
2. Set both **X** and **Z** radii to 4 for a circular footprint nine blocks across. A second click sets each radius from its own axis distance. A click due east gives Z a radius of zero.
3. Set height to 6 for six layers including the base. Inspect the outline from above and from the side. Confirm with **Enter**.

## Settings and behavior

**Sphere** uses a center and surface point. **Ellipsoid** lets the axes differ. **Convex hull** wraps the outer points, bridging any recesses. Subtract a separate shape for a recess you need to keep.

While drawing a convex hull, use **Ctrl+Z** and **Ctrl+Y** to step through points. **Backspace** removes the last point and **Delete** clears the drawing.

**Chunk** covers the full height. Check underground structures before editing.

### Dimensions and limits

A sphere uses the distance to the second point. For an ellipsoid, target a corner of the box containing the shape to set all three radii. Radii can reach 30 blocks and cylinders can rise 64 blocks.

A hull needs 4–32 points spanning a volume. If they all lie on the ground, add one above the outline. For **Chunk**, radius 0 covers the target chunk and radius 1 includes its eight neighbors. Chunk radius can reach 4.

## Next steps

[Combine selections](/Forma/concepts/selections/) · [Place new geometry](/Forma/tools/build/shape/)
