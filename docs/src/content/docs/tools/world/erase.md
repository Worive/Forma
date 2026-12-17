---
title: "Erase"
description: "Remove a single block, a connected patch or a bounded volume."
sidebar:
  order: 1
---

**[Utilities & World](/Forma/tools/#utilities--world)** · A selection or a pin · Choose the mode before targeting

Remove a single block, a connected patch or a bounded volume.

## Erase one block or a vein

1. Choose **Single** first. The default **Region** mode acts on the whole selection and ignores pins.
2. Right-click one unwanted block. Check the target before choosing **Erase block**.
3. To follow a vein instead, switch to **Connected**. Every mode change clears the pin. Right-click the vein again and increase the radius gradually.
4. Trace the preview to its furthest point before choosing **Erase connected**.

## Settings and behavior

**Connected** follows touching faces of the pinned variant. **Radius** clears a cylinder. **Region** clears the selected areas.

**Above** and **Below** clear a square column starting one layer away from the pin. Height excludes the pinned layer. **Replace** finds matching variants in a cube around the pin. Check metadata to protect adjacent variants.

### Bounds and variants

For **Radius** the reach extends sideways, above and below the pin. For **Above** and **Below** the radius runs to each side of a square and **Height** counts layers away from the pin. The upper limits are 24 blocks of radius and 64 layers of height.

**Match exact variant** checks both block and metadata. To exchange several variants across a selected room, use [Fill / Replace](/Forma/tools/build/fill/) instead of a cube around a point.

## Next steps

[Understand masks](/Forma/concepts/masks/) · [History and backups](/Forma/help/safety/)
