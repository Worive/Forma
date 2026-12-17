---
title: "Biome & Regen"
description: "Change biome data or replace terrain using the world generator."
sidebar:
  order: 6
---

**[Utilities & World](/Forma/tools/#utilities--world)** · A column or selection · Regenerate replaces terrain

Change biome data or replace terrain using the world generator.

## Change one column

1. On a copy of the world, choose **Biome**. Search by name or ID. Pressing Enter in the search field selects the first match.
2. Use **Column** and right-click a test position.
3. Check the biome name, choose **Set biome** and inspect the column before expanding to **Selection**.

## Settings and behavior

**Selection** targets every column under the region. **Formula** tests columns at the selection’s middle height. Try `x^2 + z^2 < 1` in Normalized coordinates for an oval footprint.

:::danger
**Regenerate** replaces selected terrain, including builds in its way. Back up first. Use **Biome** to preserve the blocks.
:::

### Formula and regeneration

**Normalized** fits the formula to the horizontal footprint. **Center** uses block distances from its center. **World** uses absolute coordinates. A positive result includes the column. A one-layer selection still targets biome data for whole columns.

Switch to **Regenerate** only to replace terrain. Verify the full selection from the side, including underground rooms, before choosing **Regenerate terrain**. A material mask cannot protect machines here.

## Next steps

[Coordinate systems](/Forma/advanced/expressions/) · [History and backups](/Forma/help/safety/)
