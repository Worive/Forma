---
title: "Construction planes and snapping"
description: "Place points in empty space or align a design to an existing edge."
sidebar:
  order: 5
---

To extend a roof over empty space, choose **Guides → Construction plane** and right-click an existing face. Aim beyond its edge. The plane gives you a target without building temporary scaffolding.

Turn on **Guides → Snap to edges** when points should line up with nearby blocks. Check the result in **View → Orthographic**. Choose the construction plane command again to clear it if the next point keeps landing on the old plane.

## Mirror a stroke

In **Shape & Path**, **Paint** or **Smooth Brush**, open **Symmetry**. Choose **Pick block center** and right-click the middle block, or choose **Use selection center** for a marked region. Then enable the X, Y or Z plane.

For a wall running east to west, choose X and test one short stroke off-center. Check both ends of the wall while holding the mouse button. Press **Esc** to discard the stroke if the second mark appears in the wrong place. Turn off the planes when finished.

## Align a build to chunks

Enable **Guides → Chunk borders**. **Snap resize to chunks** snaps X and Z faces to 16-block boundaries. Height keeps the normal drag step. While dragging, the size label shows how many chunks the box touches. Turning off chunk borders also turns off chunk snapping.
