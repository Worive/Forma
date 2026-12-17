---
title: "Lasso / Polygon"
description: "Trace an irregular courtyard or a diagonal boundary."
sidebar:
  order: 2
---

**[Selection](/Forma/tools/#selection)** · 3–64 points · Confirm the outline to change the selection

Trace an irregular courtyard or a diagonal boundary.

## Trace a surface

1. Right-click each turn around the perimeter in order. Place at least three points.
2. Use **Undo point** to remove a stray corner. Check the outline from above.
3. Choose the selection operation and confirm the polygon. Check the highlighted surface before filling. A loop on the ground selects the floor.

## Settings and behavior

Use 3–64 points. Forma joins the last point back to the first and fills the surface between them. Keep all points at the same Y for a level floor. Trace one vertical face for a wall. Points at different heights can produce a sloping surface.

For a courtyard, select a single floor layer and **Subtract** the courtyard outline. A flat loop removes that layer alone. To cut a shaft through several floors, subtract a [box](/Forma/tools/selection/select/) covering their full height.

If the outline is invalid, use **Undo point** until the corners form a loop without crossings or a straight line. **Clear points** discards the outline and leaves the existing selection intact.

## Next steps

[Combine selections](/Forma/concepts/selections/) · [Construction planes](/Forma/concepts/guides/)
