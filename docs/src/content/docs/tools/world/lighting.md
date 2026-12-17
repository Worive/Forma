---
title: "Lighting"
description: "Recalculate light after a large edit leaves dark patches."
sidebar:
  order: 5
---

**[Utilities & World](/Forma/tools/#utilities--world)** · A selection · Changes cannot be undone

Recalculate light after a large edit leaves dark patches.

## Repair a dark patch

1. Select the affected room and its light sources.
2. Choose **Recalculate** and the affected channel.
3. Select the action for that channel. Read the selected block count in the confirmation dialog. Cancel if the count covers more than the room.

## Settings and behavior

:::caution
Lighting changes cannot be undone. Start with Recalculate.
:::

**Block** covers torches and other emitting blocks. **Sky** works in dimensions with skylight. **Both** updates available channels.

**Clear** writes zero. **Set** writes a level from 0 to 15. Use these only when you intend to write light values directly.

### Pick a channel

If only the area around a lamp is dark, recalculate **Block** first. For a roof opening that still looks covered, try **Sky** in a dimension with skylight. Start with the smallest region containing the problem and compare it with the surroundings before widening the edit.

## Next steps

[History and backups](/Forma/help/safety/)
