---
title: "Sculpt & Raise"
description: "Change ground height, cut a river channel or blend a foundation into a slope."
sidebar:
  order: 3
---

**[Brush & Terrain](/Forma/tools/#brush--terrain)** · Ground under the brush · Release commits the stroke

Change ground height, cut a river channel or blend a foundation into a slope.

## Raise and level ground

1. Choose **Raise**, a small footprint and **Round** falloff.
2. Right-drag across bare ground. Release to lift it, then use **Lower** to cut a notch.
3. Start **Flatten** at your desired elevation and drag across the notch.

## Settings and behavior

**Sculpt & Raise** starts at size 10 and remembers its width separately from the other brushes. Switch to a narrow Paint brush and back to resume sculpting at the previous width.

### Choose the terrain operation

- **Raise / Lower** move the ground up or down. **Flatten** targets the first block’s height.
- **Terrace** makes steps relative to that height. **Blend** tapers nearby terrain toward a foundation.
- **Talus** moves material downhill. **Layers** limits the amount moved per column. **Roughen** adds world-aligned noise.
- **Riverbed** cuts a dry channel from the starting height, preserving deeper ground. **Gravity** drops blocks to the ground below.

### Control the edges

**Round** tapers the rim, **Linear** decreases evenly and **Flat** uses full strength throughout. **Soft** smooths the transition at the edge. For **Round**, **Linear** and **Soft**, use **Taper** to control how much of the radius fades. Try 35% for a broad, level center or 100% for falloff across the whole radius. Height brushes look through liquids to the ground. Raising or flattening can replace liquid cells occupied by new terrain. Bedrock and block entities still stop the brush.

**Release to apply.** Press **Esc** while dragging to abandon the stroke.

### Strength and terrain

For **Raise**, **Lower**, **Roughen** and **Blend**, **Height** caps the change per stroke. **Step** sets the vertical spacing between terraces. In **Riverbed**, **Depth** measures down from the start and limits the cut per stroke. If one bank is too high, try another short pass from the same reference height.

**Natural terrain only** can look past trees to find ground. Rock material includes some constructed masonry. Test away from foundations and check the [terrain filter warning](/Forma/tools/terrain/smooth/).

### Preview before release

Aim before clicking. Height brushes show the new surface and mark removals in red. Adjusting strength or falloff over the same ground reuses sampled heights. **Gravity** treats protected cells as barriers, so a falling block stops above a reserved corridor even when it contains air. See [reserved areas](/Forma/concepts/masks/#protect-clearance-around-a-build).

Choose **Sphere brush · Material / Air** to switch to [volume painting](/Forma/tools/terrain/paint/#paint-or-carve-a-volume). Check the size before stamping. The shortcut uses Paint’s saved width and increases a one-block brush to five blocks.

## Next steps

[Carve a valley](/Forma/guides/valley/) · [Smooth Brush](/Forma/tools/terrain/smooth/)
