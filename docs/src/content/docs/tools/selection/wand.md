---
title: "Magic Wand"
description: "Follow connected blocks without tracing their outline."
sidebar:
  order: 3
---

**[Selection](/Forma/tools/#selection)** · A starting block · Release right-click to select

Follow connected blocks without tracing their outline.

## Pick a connected wall

1. Hold right-click on a wall and inspect the highlighted region.
2. Drag over another material to include it. Release to select.
3. Hold **Shift** to add another patch, **Alt** to subtract or both to intersect.

## Settings and behavior

- **Exact** matches the block and its metadata. **Any meta** accepts other variants. **Solid** matches solid material and **Non-air** also admits liquids.
- **Range** bounds the search along each axis. **Limit** caps the number of matches.
- **Gap** allows a jump through air. Set it to zero and disable diagonals if the search crosses into another wall.
- Turn off upward or downward spread to avoid selecting another floor.

### When the wand spreads too far

Start with **Exact**, **Gap** 0, **Horizontal** on and **Diagonal** off. Enable **Up** and **Down** to follow wall courses. Only enable diagonals if you need to connect edges or corners. A positive gap can jump across a window.

Range is measured from the clicked block along each axis, up to 128 blocks. Gap can bridge up to 32 air blocks. Limit stops the search at a maximum of 32,768 matches. If a large façade stops halfway, select smaller sections and add them together.

## Next steps

[Combine selections](/Forma/concepts/selections/) · [Recolor a factory](/Forma/guides/factory/)
