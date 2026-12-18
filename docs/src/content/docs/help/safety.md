---
title: "History and backups"
description: "Know which edits can be undone and when to restore a backup."
sidebar:
  order: 1
---

:::danger[Before editing a world you care about]
Close the world and keep an independent copy of the save. On a server coordinate with the operator. Test regeneration, large fills and machine copies on a duplicate first. Lighting changes cannot be undone.
:::

## Choose the right undo

| What you want to reverse | What to use |
| --- | --- |
| The guided fill | **Undo first edit** while the guide is open |
| A selection boundary | **Select → Undo selection** |
| An unfinished brush stroke | Press **Esc** while still dragging. Releasing commits it. |
| A paste preview | **Ctrl+Z** reverses paste adjustments. **Esc** cancels the active drag or preview. |
| A path pin, Recolor palette, section material or Generate draft | Check the label under **Edit**. **Ctrl+Z** follows the active context. |
| A completed world edit | Use **Edit → Undo world edit** in a draft, or **Undo** in the world context. **World edit history** or **Review recent edits** opens the history. |

**Adjust a build after Undo.** For example, after placing a path, stay in the same tool and choose **Edit → Undo world edit**. Once the undo succeeds, the pins return so you can move a bend and apply again. Changing the selection or starting another draft can prevent the old preview from returning.

In **History**, use the frame button to look at an edit. Clicking the row itself can undo or redo several steps. Read the count first. If you’re editing pins, use the history view to inspect world changes separately.

- **Grass turned to dirt?** Undo, Redo and Recolor accept changes between vanilla grass and ordinary dirt in either direction. A deliberate swap between those blocks looks the same as natural growth or decay. Other dirt variants remain distinct.
- **Someone changed a block?** If Undo or Redo encounters a conflicting edit, it leaves that block alone and removes the saved versions that could overwrite it. Select the remaining structure to start a new group.
- **Revision blocked?** Choose **Show block** to inspect the first changed or unloaded position. **Resume preview** returns to your draft. Cancel the revision to leave the world as it is.

## What survives a reload?

History belongs to one player in one dimension. The save holds up to **64 steps** within a size budget. Only consecutive eligible steps around your current position survive.

For example, fill a floor, remove dropped items with **Entity Cleanup**, then paint a wall. The wall edit may survive a reload while the entity removal and the older floor edit fall outside the saved history. An edit that changed entities breaks the chain.

Look for the clock and **Outside the current save window**. Resolve unwanted edits before leaving. Keep the backup until you have checked the saved result.

## If an edit goes wrong

**Stop Job** stops further work when available. Completed writes remain. Check the history before starting another job. For an incomplete preview near unloaded chunks, move closer or reduce the area. If history cannot restore the build, preserve the affected save separately and restore your known-good backup with the world closed.

[Report a bug](/Forma/help/faq/#report-a-bug) · [Check machine and schematic data](/Forma/schematics/files/)
