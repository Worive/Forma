---
title: "Hollow Existing"
description: "Carve an interior while retaining the exposed shell."
sidebar:
  order: 3
---

**[Build & Transform](/Forma/tools/#build--transform)** · A solid selection · Choose Clear interior or Fill interior

Carve an interior while retaining the exposed shell.

## Make an empty shell

1. Select a solid test cube and choose air as the interior material.
2. Set **Shell (blocks)** to 1. Check the preview from inside the cube.
3. Increase thickness near a planned doorway and compare the remaining space before applying.

## Settings and behavior

Thickness counts inward from each exposed face. A solid 7 × 7 × 7 cube with a one-block shell has room for a 5 × 5 × 5 cavity. Thin sections may have no interior left to remove.

Check openings and existing cavities. For an empty room with new walls use **Fill / Replace → Faces** instead.

### Shell and interior

Shell thickness runs from 1 to 32 blocks. With a seven-block cube, a thickness of three leaves only the center block available. Reduce the thickness if nothing changes. Under **Interior**, choose **Air → Clear interior** for an empty room or **Block → Fill interior** for a solid core. Inspect it with [Cutaway](/Forma/concepts/previews/#look-inside-a-build) before opening the structure.

## Next steps

[Understand masks](/Forma/concepts/masks/) · [Fill modes](/Forma/tools/build/fill/)
