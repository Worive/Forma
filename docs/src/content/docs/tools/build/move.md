---
title: "Move Blocks"
description: "Relocate a selected structure and clear its former position."
sidebar:
  order: 5
---

**[Build & Transform](/Forma/tools/#build--transform)** · A selection · Move blocks clears the vacated positions

Relocate a selected structure and clear its former position.

## Move one object

1. Select a small freestanding object. Check its base and top.
2. Choose **Move Blocks**. Use **H** to cycle handles, arrow keys to nudge and **Page Up** or **Page Down** for height.
3. To rotate, drag a ring in 1° steps. Press **Esc** during the drag to cancel the turn.
4. Release to check the exact block positions and overlaps. Confirm with **Move blocks**. Use **Edit → Undo world edit** to reverse a completed move.

## Settings and behavior

For a chest or machine, review the block entity policy. **Block only** resets settings and inventories. **With data** carries them. **Skip** leaves block entities out. Entity inclusion is separate and can carry paintings, mobs and item frames.

To keep the original, copy it with **Ctrl+C** and paste with **Ctrl+V**. Test moves involving machines on a backup.

### Offsets and destination

The X, Y and Z fields are distances from the original position. For a test move three blocks east, use X = 3, Y = 0 and Z = 0. **Reset** clears offsets, turns and mirrors. **Snap to ground** lowers the preview or lifts its base out of terrain.

Enable **Skip air** to keep destination blocks where the source is empty. A move needs the mask to allow changes at **both** ends. If blocked, inspect the source as well as the destination. Check [turns and pivots](/Forma/schematics/placement/#choose-a-pivot) before committing with **Move blocks**.

## Next steps

[Placement controls](/Forma/tools/build/paste/) · [History and backups](/Forma/help/safety/)
