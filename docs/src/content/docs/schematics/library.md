---
title: "Schematic library"
description: "Save a clipboard, recover older versions and manage local files."
sidebar:
  order: 1
---

## Where are my blueprints?

Forma calls saved builds **schematics**. A clipboard copy is temporary. Save it before changing worlds.

:::caution[Sharing a file]
Native exports can include inventories, sign text and entities. [Clean the region before copying](/Forma/schematics/files/#before-you-share-a-build).
:::

## Save and browse

Copy a selection, then choose **Schematics → Save as schematic…**. Add notes so you can distinguish versions later. Open **Browse schematics…** to preview a build, restore a version or recover a deleted file from **Trash**. Files live under `schematics/`. Versions and trash stay on disk until removed.

Drag to orbit the preview, scroll to zoom and right-click to reset. Before overwriting a design, add a note describing the change. To keep two independent designs, save the second under a new name.

Loading a design or previewing a heightmap replaces the clipboard. [Try a complete transfer](/Forma/guides/reuse/).

## Review materials before placing

Hover over **Place** in schematic review or **Preview paste** in the clipboard to see source block counts. Right-click the button to copy a tab-separated report without placing anything. It lists registry names, metadata, known GregTech machine IDs, block entities to configure manually and excluded cells. Resolve missing mappings before building. The report counts source blocks before destination masks and existing terrain. Survival item costs may differ. Pin the paste to preview how many blocks would be placed or cleared and how many destinations are protected. Repeat spacing is listed separately from omissions.

Copy the current workshop, then open the proposed schematic for review. Choose **Copy list** for the complete build list or **Copy differences** to copy a table of additions and removals to the system clipboard. The proposed counts include repetitions and replacements in the preview. The table lists up to 128 differing block positions as local X, Y, Z offsets from each build’s minimum corner. A moved row changes positions even when totals stay the same. Positions compare block type, metadata and known GregTech machine IDs. Inventory contents and settings are excluded. A clipboard-only block may sit in a protected gap, so this list does not predict what Paste air will clear. Check the manual configuration and missing mappings separately. Your in-game clipboard and world stay unchanged.
