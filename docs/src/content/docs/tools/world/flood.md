---
title: "Flood Fill"
description: "Fill connected air pockets or replace a connected vein."
sidebar:
  order: 2
---

**[Utilities & World](/Forma/tools/#utilities--world)** · An output and a pin · Choose the mode before targeting

Fill connected air pockets or replace a connected vein.

## Fill an enclosed space

1. Choose **Downward** and the output block. Right-click the inside face of a small enclosure to pin adjacent air.
2. Set a short radius and depth. Check doorways and hidden openings.
3. Review the full spread from above and below, then apply.

## Settings and behavior

**Downward** spreads sideways and down through air. **Recursive** can climb again to the pin’s level, including behind a lip. **Matching** follows face-connected blocks of the pinned variant both up and down.

Radius controls horizontal reach. In Matching, depth extends in both vertical directions. For an unexpected spill, check the enclosure and reduce reach.

### Where to click

Switching modes clears the pin. For **Downward** and **Recursive**, pin the air just in front of the clicked face and use **Fill air**. For **Matching**, right-click the original block itself and choose **Replace connected**. A different metadata variant stops the spread.

Radius and depth each reach up to 64 blocks. A short test with **Recursive** can reveal air behind a low opening that **Downward** misses.

## Next steps

[Manage liquid](/Forma/tools/world/surface/) · [Understand masks](/Forma/concepts/masks/)
