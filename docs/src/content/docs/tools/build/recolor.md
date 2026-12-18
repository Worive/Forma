---
title: "Recolor"
description: "Try several material changes together on an existing building."
sidebar:
  order: 2
---

**[Build & Transform](/Forma/tools/#build--transform)** · A selected build · Choose Apply palette to commit

Try several material changes together on an existing building.

## Preview a palette

1. Select the building. Right-click a wall to pick its material group.
2. Click the group texture and browse replacements. Exclude windows and lock a trim choice you like.
3. Compare **Before** and **After**. Return to **After** and choose **Apply palette** when the whole palette works.

## Settings and behavior

Use one block for a uniform finish, **Mix** for weighted variation or **Gradient** for an axis transition. **Limit area** confines the change to part of the group, for example the ground floor.

Locking retains a chosen output while you try other palettes. Excluding keeps the original blocks. Check every side for repeated materials, especially a roof made from the same blocks as the trim.

### Find the right panel

| Tab | Use it to |
| --- | --- |
| Groups | Isolate one source group, protect part of it, or split it into separately editable sections. |
| Blocks | Pick one replacement, add rows to a mix or arrange a gradient. Start by selecting a group. |
| Palettes | Save all the building’s groups together or preview a saved palette. |
| Generate | Suggest colors for the building or generate a gradient for one group. |

### Group tools

Drag the divider to resize the groups list. Right-click the divider to restore automatic height.

Use **Split** for two stories that share the same brick but need different finishes. **Merge** combines a second row with the active group. Matching by material family uses similar names, while similarity by color uses an OKLab distance threshold. Check the selected blocks before merging. Exporting group blocks as a selection exits the draft.

**Ctrl+Z** can undo a color change or an area adjustment inside this tool. To inspect committed edits open **Edit → World edit history**.

## Next steps

[Recolor a factory](/Forma/guides/factory/) · [Weather a wall](/Forma/guides/weather/)
