---
title: "Masks"
description: "Limit edits by existing material, height, exposure and neighboring blocks."
sidebar:
  order: 3
---

The selection defines the area. A mask checks each **destination before the edit**. The material defines what goes there. To put stone into empty gaps, choose stone as the material and **Only → Air** as the mask.

## Change dirt under grass

1. Select a small patch with grass over two layers of dirt. Switch to **Fill / Replace → Fill** first, then open **Mask**. Clear previous rules and enable **Use mask for Fill / Replace**.
2. Choose **Only** and add dirt. Under **Block above is**, choose grass. Leave **Any meta** off to match an exact variant.
3. Pick stone as the output. Hold **I**. The first dirt layer directly beneath grass should change. Deeper layers should stay untouched.
4. Apply to a small patch. **Clear mask** before starting an unrelated edit.

## How do I paint grass only on top?

Choose [Surface / Liquids → Grass](/Forma/tools/world/surface/#paint-grass-on-top-of-dirt) to grow grass on dirt with air immediately above it. The **Surface** mask alone can also match cliff faces.

## Why did the mask match that block?

| Rule | What passes |
| --- | --- |
| Only / Except | Listed variants, Air and Solid form one set. Only accepts that set. Except protects it. |
| Surface | A face touches air or liquid, including a side or underside. |
| Open to sky | No opaque obstruction above. Use the neighbor rule for an immediate air check. |
| Min Y / Max Y | Both endpoints count. A minimum above the maximum excludes everything. |
| Block above is / Block below is / Touching | A matching neighbor in the required direction. Any-neighbor matching lets one neighbor rule suffice. |

**Except** reverses the material set. Height, exposure and neighbor checks still apply. The mask is shared, but individual tools can ignore it. If nothing changes, clear the mask and reintroduce one rule at a time. Lighting, biomes and entity cleanup have their own targeting controls.

## What happens when I switch tools?

The rules are shared. The **Use mask** switch belongs to the current tool. If the same rules work in Fill but appear to do nothing in Paint, select Paint and check its switch. A selection tool alone won’t show it.

## Protect clearance around a build

Select the space and choose **Mask → Reserve selection**. Change your selection to the area to build in. Reserved boxes protect both blocks and empty clearance even when the tool ignores ordinary mask filters. **Show** outlines the boxes without changing your selection. **Hide** or Undo closes the inspection. **Clear reserved** keeps the other mask settings. You can reserve up to 16 boxes of up to 65,536 blocks each. With ordinary filters off, **Ignore reserves once** allows the next edit inside all reserved boxes. Review the preview first. Choose **Protect** or switch tools to cancel the override.

**Skip devices** protects target blocks recognized as machines or block entities in edits that use the mask. Changes to neighboring blocks can still affect devices indirectly.

Use **Any face** to select **Top**, **Sides** or **Rim** exposure. Rim needs both an open top and an open side. **Any slope** cycles through flat ground, a one-block step and a steep edge. Forma checks the largest step to the four horizontal neighbors, at the ground or the cell directly above it. For clearance around tracks, choose **Nearby blocks → Avoid**, add the track block and set a radius of 1–3 blocks in all directions. **Near** keeps positions within that radius.

[Compare selection, mask and output](/Forma/concepts/selections/#what-will-change) · [Try a brick wall](/Forma/guides/weather/)
