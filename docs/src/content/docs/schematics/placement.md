---
title: "Placement and transforms"
description: "Pin the minimum corner, rotate a copy and understand paste history."
sidebar:
  order: 2
---

## Position one copy

Leave **Stamp grid**, **Keep placing** and **Paste air** off. Copied air can clear destination blocks if enabled. Once grid spacing is set, right-click can stamp a small copy in clear space immediately.

Press **Ctrl+V** after copying. Loading a saved schematic normally opens placement automatically. Right-click to pin the minimum corner of the turned bounds. Check the entrance separately. Use **H** to cycle handles or edit the pinned X, Y and Z fields. **Snap to ground** can lower the preview or lift it out of terrain.

Press **Enter** to place or **Esc** to cancel. During the preview, **Ctrl+Z** reverses placement adjustments. [Check history](/Forma/help/safety/).

## Choose a pivot

Pin the preview, press **Ctrl+P** and left-click a point on the preview to set the rotation pivot. Try a corner of the foundation. Turn once and check that corner against the road. Press **L** to switch between local and world axes when aligning a turned copy. **Reset** clears turns and mirrors.

## Can I rotate a bridge by 30 degrees?

**Ctrl+R** turns a paste 90° clockwise as seen from above. **Ctrl+Shift+R** turns around the axis you face. **Ctrl+F** mirrors along that axis. Recheck the footprint and directional blocks after every turn.

Yes. Pin the bridge and press **H** until the rotation rings appear. Drag the green Y ring until the label reads **30°**. The rings move in 1° steps. Press **Esc** while dragging to cancel the turn.

During the drag, Forma can rotate the existing preview for smoother movement. Release to see the exact grid positions and check which blocks the paste would replace. Small turns may leave a short build looking unchanged. Check both ends of the bridge and the facing of stairs before pressing **Enter**. To try another angle, press **Ctrl+Z** before placing.

## Check block data

In **Paste & Schematics**, choose **Block only** for empty inventories and default settings. **With data** preserves inventories and settings. Check machine IDs and facing after rotating or changing packs. Replacing a material discards its old block entity data.

## Pause, resume and undo a preview

Before pressing **Enter**, use **Ctrl+Z** and **Ctrl+Y** to undo and redo pins, moves, turns, mirrors and pivot changes. For example, pin a copy and rotate it. Undo once to reverse the rotation and again to let the copy follow the cursor. When you reach either end, the shortcut stops. To change placed blocks, choose **Edit → Undo world edit** or **Redo world edit**, or open **World edit history** under **Edit**.

Switch tools to pause. Return to **Paste & Schematics** with the same clipboard to resume the preview and its undo steps. Replacing the clipboard or closing the workspace discards the paused draft. **Esc** during a handle drag cancels the drag. With the preview active and no other controls open, **Esc** discards the placement.

**Paste air** can clear existing blocks. Pin the preview and wait for the removal highlights before confirming. If a new block would be cleared or a highlighted block changes type or metadata, Forma blocks the paste. Review the refreshed highlights and confirm again. If Forma cannot check the whole paste, load the destination chunks, reduce the selection or turn off **Paste air**.

**Stamp terrain.** With a floating paste and **Paste air** off, enable **Follow ground**. Right-click to place a detail on solid ground. **Turn 90°** rotates the next upright preview after each successful stamp. Esc stops stamping. Use up to 4,096 ordinary blocks without devices or entities. If the detail would hit another block or cross a mask, Forma outlines the blocked position in red and skips the stamp.

A successful paste clears its adjustment history. With **Keep placing** or **Stamp grid** enabled, the next preview starts with a fresh history. Otherwise placement ends and **Ctrl+Z** undoes the world edit. To revisit the last placement while repeating copies, use **Edit → Undo world edit** before adjusting the next preview. A successful undo can restore the previous position and its adjustment history.
