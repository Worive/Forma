---
title: "Fill / Replace"
description: "Fill a region or exchange one block variant for another."
sidebar:
  order: 1
---

**[Build & Transform](/Forma/tools/#build--transform)** · A selection and an output · Review the changed blocks before applying

Fill a region or exchange one block variant for another.

## Replace one color without touching the windows

1. Select a test wall containing red wool, white wool and glass. Choose **Replace**.
2. Under **From → Add block**, choose red wool. Leave **Any meta** off to match only red. You can also hold **Alt** and drag the original block onto **Add block**.
3. Set **To** to stone. **Alt+left-click** samples the output. Check that the source still shows red wool.
4. Hold **I**. Only red wool should change. If white wool appears, check **Any meta** and remove extra sources. Apply after checking the preview.

## Settings and behavior

**Fill** covers the whole region. **Walls** covers exposed sides. **Faces** also covers the top and bottom. **Top**, **Bottom** and **Center** work per box. An even span has two central blocks along that axis.

**Overlay** places one layer directly on the highest block in each selected column, looking through air and liquids. **Nearest** fills selected air and liquids from surrounding materials and skips water and lava as sources. Choose **Air** as the output to clear eligible blocks. For multiple exact substitutions use **Pairs** and check which output sits beside each source.

When filling an empty box with one opaque block type, the preview can show just the outer faces. **Fill** still fills the interior. If the preview reports unloaded chunks, Apply is blocked. Move closer or select a smaller area and wait for the preview to refresh.

### Match several materials

**From** accepts several variants. **Any meta** broadens a row to the entire block family. For one exact source and one different output, **Swap** reverses them. If it is unavailable, check for extra sources, **Any meta** or a mixed output.

Turn on **Keep orientation** for compatible stairs, pillars, slabs and trapdoors to carry over facing, axis or half. Inspect a corner before applying.

Use **Pairs** for a one-to-one mapping such as red wool to stone and white wool to quartz. Use a weighted pattern when either output can occur anywhere. A [mask](/Forma/concepts/masks/) further restricts the destinations in both cases.

## Next steps

[Understand masks](/Forma/concepts/masks/) · [Choose a pattern](/Forma/concepts/patterns/)
