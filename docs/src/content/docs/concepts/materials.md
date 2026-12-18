---
title: "Materials and block variants"
description: "Pick the right modded block and distinguish metadata variants."
sidebar:
  order: 2
---

**Material** is what the tool will place. To copy an existing finish, hold **Alt** and left-click a block. For a block you cannot identify, [Inspect](/Forma/tools/world/inspect/) can copy its registry name.

## Where is the color picker?

For a block you can see, sample its material with **Alt+left-click**. For a new finish, select the building in [Recolor](/Forma/tools/build/recolor/#find-the-right-panel), pick a group and click its texture to browse replacements. **Generate** offers suggestions and gradients.

## Match the right variant

Two colors of wool share a registry name. Their metadata distinguishes them. In [Replace](/Forma/tools/build/fill/), use **From → Add block** and pick the original color. Leave **Any meta** off. Pick a different **To** block. **Alt+left-click** changes the output. Hold **I** and check whether other colors appear.

For several substitutions, choose **Pairs**. Each row maps an exact source to its output. Check both columns after reordering outputs. For multiple possible outputs from one material, use [weights](/Forma/concepts/patterns/).

## Browse blocks and variants

Click a recent swatch for a single output. Enable **Group** to collect variants under their registry ID. Search `wool`, expand the numbered tile or enter `minecraft:wool:14` for red wool. Drag the picker title to move it, or drag an edge or corner to resize it. Workspace layouts remember picker size and position, separately for live previews.

**Build a mix quickly.** Choose **Weighted → Add block**. Hold Left Shift and click several variants to add them without closing the picker. Release Shift and click the last block, or press Esc to finish with the blocks already added.

**Preview a color gradient.** Select an area, choose **Fill → Single** and pick a starting block. Reopen the output picker and choose **Color**. Adjust Hue, Sat and Bright or paste a hex color. The nine swatches run from your block to the target color. With the same color at both ends they run from dark to light. Click one swatch to find similar blocks, or choose **Use gradient** to replace the weighted list with matches along the longest side of the selection. Adjust the gradient pins before applying the fill.

**Reuse a wall’s palette.** Select the wall and open the output picker in **Paint → Sets**. Enter a name and choose **Save selection** to keep painting with your current output. Double-click the saved row or choose **Load** to switch to that mix. **Sample selection** uses it immediately. Four red wool blocks for every yellow block give a 4:1 mix. The picker accepts up to 32 non-air variants and may round large ratios. Hover over a disabled action to find an unavailable variant or block entity.

**Share a mix.** Select a saved set and choose **Copy**. Send the copied text to another builder. They can copy that text and choose **Paste** in **Sets**. This saves the variants, weights and pattern. Gradient endpoints stay local. Identical sets are reused and different mixes with the same name get a numbered suffix. Check for missing blocks before choosing **Load**, which uses the available variants.
