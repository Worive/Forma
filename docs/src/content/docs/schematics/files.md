---
title: "Import and export"
description: "Understand .schematic files, Sponge imports and missing materials."
sidebar:
  order: 3
---

## Before you share a build

A Forma **.schematic** file can contain inventories, sign text, machine settings and entities. **Block only** controls a later paste. It does not strip data from a saved file.

1. Work on a disposable copy. Empty containers, remove private signs and inspect machines and entities in the region.
2. Select the cleaned building and copy it again with **Ctrl+C**. An earlier clipboard can still contain the original data.
3. Use **Schematics → Save as schematic…** with a new name, without the extension. Share only the intended file from the instance’s `schematics/` folder.

## Copy an Architecture only shell

Choose **Architecture only** in the clipboard panel or Schematics menu before pasting or saving. This excludes recognized machines, block entities and copied entities. Excluded cells remain holes even with Paste air enabled. Use **Restore original clipboard** before loading or copying another build to recover the full source. While **Architecture only** is active, Paste also skips destination blocks with block entities and recognized GregTech machines, even under copied air. Restoring the original clipboard restores your normal paste settings. Forma saves that protection with new shells and restores it when you load them. Saved shells contain no original to restore. For older files without this setting, choose **Architecture only** before pasting. Switching it on or off keeps an existing pin.

## Check gaps and import limits

Forma preserves the spaces between selected boxes when you save, reload or repeat a schematic. Air inside the boxes still counts as copied air. For multipart files saved with an older version, copy the original again before using **Paste air**. The old file may have recorded the gaps as air.

If a file contains an unsupported block variant, hover over its entry to see the reason. A rejected import leaves your clipboard and pinned paste intact. Forma supports block metadata from 0 to 15. When saving an Alpha `.schematic`, block IDs must fit in 1–4095. If a block falls outside these ranges, Forma reports its position and leaves the existing file, notes and thumbnail alone. Missing registry names stay in the report when you save a schematic again. Their positions remain protected even if the missing mod becomes available later. Load the original file with the mod installed to recover the blocks.

## What survives import?

| Format | Blocks | Extra data |
| --- | --- | --- |
| Forma’s native `.schematic` | Block variants and registry information | Can carry block entity data and entities. [Paste settings](/Forma/tools/build/paste/) decide what gets placed. |
| Sponge `.schem` versions 1–3 | Supported blocks from the palette | Imports omit entities and block entity data. **With data** cannot recover sign text or inventories that were omitted. |

## Import a design

1. Keep the original file. Copy it into the target instance’s `schematics/` folder and open **Schematics → Browse schematics…**.
2. Review missing registry entries and GregTech machine IDs. Replacing a block discards its old block entity data. Cancel if a necessary machine cannot be mapped.
3. Load into a disposable world. Check the preview, place a test copy and compare facing, variants and contents. A file can open successfully even when blocks behave differently in another pack.
4. Sponge files are read-only. Save a converted copy under a new name and retain the original.

For a quick data check, use a harmless test sign and a chest containing one ordinary item. Compare a native paste with **With data** against **Block only**. Never use a valuable machine as the test.
