---
title: "Previews and differences"
description: "Check an edit from several angles before changing the world."
sidebar:
  order: 6
---

| Control | What to check |
| --- | --- |
| Hold **O** | The original wall or landscape beneath the preview |
| Hold **I** | Which blocks would change, including hidden trim |
| **Ctrl+I** | Keep differences visible while moving the camera |
| **F** | Frame the whole selection to check the far end |

Try replacing a single wall material. Compare the count and check the back of the wall. If the outline is correct but the changes are wrong, inspect the [mask](/Forma/concepts/masks/) and source variant. Move closer or shrink the edit near unloaded chunks.

**Brush strokes commit on release.** Press **Esc** during a stroke to abandon it. For placements, check the confirmation control for the current tool. Once an edit has been applied, use [world history](/Forma/help/safety/).

## Read an incomplete preview

If the preview only shows outlines, read the reason above the tool controls. Move closer to load source and destination chunks, or shrink the edit to see more detail. Fill shows up to 262,144 preview cells. A warning means the full edit cannot be shown. Editable groups have their own limits.

Sculpt shows the new surface and marks removed blocks in red. Smooth, Gravity and Naturalize show their working footprint. Pin a paste and wait for its removal highlights before allowing **Paste air**.

## Look inside a build

Select the structure and choose **Isolate** to see and pick only selected blocks in loaded chunks. This stays active across tools. A placement can still extend beyond the selection.

Open **Cutaway**, cycle the axis and hide a few layers. **Flip** cuts from the other side. **Single layer** shows one floor or vertical slice at a time. This changes visibility only. For a [hollow shell](/Forma/tools/build/hollow/), count the wall layers before closing the view.

Choose **Reset** to show every layer and **Show world** to restore the surroundings. Hidden blocks still belong to the selection.
