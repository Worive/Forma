---
title: "Paint"
description: "Brush a material or a mix across exposed blocks, including vertical walls."
sidebar:
  order: 1
---

**[Brush & Terrain](/Forma/tools/#brush--terrain)** · An output material · Release commits the stroke

Brush a material or a mix across exposed blocks, including vertical walls.

## Paint walls with a brush

1. Choose a small brush and sample a block with **Alt+left-click**.
2. Set a mask for the wall material. Right-drag across a corner and watch which faces change.
3. Release to apply or press **Esc** during the stroke to discard it.

## Settings and behavior

**Size** measures width in blocks. Leave **Include buried blocks** off to preserve the interior. Turn it on to change solid blocks beneath the surface.

Use a weighted mix to break up large stretches of identical brick. When using symmetry, check the opposite side before releasing. If the mirror limit appears, cancel and reduce the brush size.

### Brush shape and reach

Use **Cube** for square patches, **Sphere** for a rounded dab or **Cylinder** for a circular footprint with straight sides. Size is the full width. Drag the slider up to 25 or type a value up to 50. If the stroke stops at a straight boundary, check for an active selection.

For a small test, choose a three-block brush. Turn on **Include buried blocks** only if you intend to change the material behind the visible wall. A stroke can touch more than one face near a corner. Use [symmetry](/Forma/concepts/guides/#mirror-a-stroke) for a matching opposite wall.

## Paint or carve a volume

In **Sculpt & Raise**, choose **Sphere brush · Material / Air**. You can also search for **Sphere brush**. This switches to **Paint** with **Fill volume** on. Size is the width in blocks. A one-block brush starts at five blocks when you choose the shortcut. Aim at a block to center the sphere there. Choose a material to replace the volume, including empty cells, or search for **Air** (`minecraft:air`) to carve. Volume strokes skip bedrock and block entities. Turn off **Fill volume** for ordinary surface painting. Air also works as an explicit Fill or Replace output. Check the removal preview before applying. Undo restores one stroke or edit at a time.

## Next steps

[Weather a wall](/Forma/guides/weather/) · [Understand masks](/Forma/concepts/masks/)
