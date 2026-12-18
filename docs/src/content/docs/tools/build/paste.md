---
title: "Paste & Schematics"
description: "Place a clipboard copy or a saved structure without moving the original."
sidebar:
  order: 7
---

**[Build & Transform](/Forma/tools/#build--transform)** · A clipboard or loaded schematic · Enter places a pinned copy

Place a clipboard copy or a saved structure without moving the original.

:::caution[Before the first click]
Leave **Paste air**, **Keep placing** and **Stamp grid** off for a single placement. **Paste air** clears destination blocks where the source contained air. After grid spacing is established, right-click can immediately place a small copy in clear space. Cancel the preview with **Esc**. **Ctrl+Z** reverses placement adjustments while the preview is active. Use **Edit → Undo world edit** for placed blocks.
:::

## Place a single copy

1. Select a structure and press **Ctrl+C**, then **Ctrl+V**.
2. Right-click to pin the minimum corner of the turned bounds. Drag a [rotation ring](/Forma/schematics/placement/#can-i-rotate-a-bridge-by-30-degrees) in 1° steps or use **Ctrl+R** for 90° clockwise from above. **Ctrl+F** mirrors along the axis you face.
3. Check the footprint, facing and data options. Press **Enter** to place or **Esc** to cancel the preview.

## Settings and behavior

**Block only** places default settings and empty inventories. **With data** carries block data, including sign text. **Skip** protects existing block entities and omits copied ones. Entities such as item frames have their own inclusion control.

Check modded machine IDs and orientation after a turn. Material substitutions discard old block entity data. Use a disposable world to test a complicated schematic.

### Repeated placement

| Setting | What happens after placing |
| --- | --- |
| Keep placing | The next preview follows the cursor with the same turns and mirrors. Press **Esc** to stop. |
| Stamp grid | The first paste sets the grid. Later positions snap horizontally to the copy dimensions. Check for immediate right-click placement in clear space. |
| Select result | Selects the pasted region, including skipped cells. |

### Check copied air

Copy an arch with air inside it. In a disposable world, place a marker block where the opening will land. With **Paste air** off the marker should remain. With it on, the preview should show the marker being cleared. Cancel with **Esc** if you need to preserve it.

### Protect equipment and check removals

Use **Architecture only** to keep a building’s shell. This removes recognized equipment and entities from the source and protects existing devices at the destination. Excluded cells remain holes even with **Paste air** on. See [what a shell preserves](/Forma/schematics/files/#copy-an-architecture-only-shell).

Pin the paste and wait for the removal preview. If a highlighted block changes or a new removal appears, Forma blocks the paste until you review the refreshed highlights and confirm again. See [how to resume a draft or stamp uneven ground](/Forma/schematics/placement/#pause-resume-and-undo-a-preview).

## Next steps

[Save and load](/Forma/schematics/library/) · [Placement and drafts](/Forma/schematics/placement/)
