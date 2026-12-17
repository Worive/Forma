---
title: "Smooth Brush"
description: "Soften rough terrain, cut back spikes or close shallow seams."
sidebar:
  order: 2
---

**[Brush & Terrain](/Forma/tools/#brush--terrain)** · A brush or a selection · Release commits a stroke

Soften rough terrain, cut back spikes or close shallow seams.

:::caution[Protect nearby buildings]
**Natural terrain only** checks the block’s material. A built stone wall can qualify as rock. Stay clear of masonry or use an [Only mask](/Forma/concepts/masks/) for the intended ground variants. Test one small stroke away from the building first.
:::

## Soften a seam

1. Set one pass and a brush slightly wider than the seam.
2. Right-drag over a short stretch and check both sides of any ridge.
3. Release, then inspect the silhouette. Use **Smooth selection** for the same treatment across a marked region.

## Settings and behavior

**Keep volume** softens edges while preserving roughly the same volume. **Erode** cuts away projections. **Build up** adds material to corners and hollows. **Passes** repeats the operation up to 16 times, so start low near thin walls.

The terrain filter accepts grass, ground, rock, sand, clay and crafted snow materials. It cannot tell who placed a block.

**Release to apply.** Press **Esc** while dragging to abandon the stroke.

## Next steps

[Shape a valley](/Forma/guides/valley/) · [Understand masks](/Forma/concepts/masks/)
