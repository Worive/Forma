---
title: "Repeat and revise a hand-built section"
description: "Build an editable row, change shared materials and customize one bay."
sidebar:
  order: 8
---

Build a small brick pier with a stone lintel in a Creative test world. Select the whole bay, including the space beneath the lintel. Use ordinary blocks such as brick and stone.

Select one finished section, such as a brick pier with a stone lintel. Choose **Repeat…** beside the selection actions or **Edit → Repeat selection…**. Use **Frame group** to see all the copies. After detaching a bay, choose **Select detached bay** on the result to frame and select it. Two copies appear beside the original. Drag the arrows to move them, adjust **Repeat**, direction and **Gap**, then choose **Place group**. The count excludes the original. Empty spaces in the section leave existing blocks untouched.

Switch tools to pause an unfinished group. Choose **Resume** or return to **Shape & Path** to keep editing its placement, material names and palette history. Use **Cancel** to discard the preview.

**Try another palette.** Under **Materials**, hover over a row or focus it with **Tab** to highlight that part of every linked copy. The count excludes the source, open bays and detached bays. Click the row and hover over blocks to preview a change. Choose a block to keep it in the draft or press **Esc** to leave that row alone. You can also drop a swatch onto a row.

For example, try birch planks for both the brick piers and stone lintels. The original swatches stay separate. Use the curved arrow on the stone row to restore only the lintels, or **Reset all** to return to the captured palette. While editing the section, **Undo** and **Redo** step through draft material changes. Use **Edit → Undo world edit** for a placed build.

Your clipboard stays intact. The group saves a snapshot, so later edits to the source won’t change the copies.

**Revise in place.** Point at a block of a placed group and press **G**, even with no selection. The camera stays put. Choose **Leave opening** to skip the bay you pointed at. The red outline marks its position even when the original terrain was solid. Right-click a different bay to move the opening before applying. Clicking outside the group leaves it in place. You can also change materials and adjust the number of copies. If multiple builds overlap, choose one in **Edit → Saved builds… → Reopen**. The lookup only checks your own saved builds in the current dimension. Hold the comparison key to see the placed blocks before you apply the revision. Undo rolls back the whole revision.

Choose up to 8,192 ordinary blocks available in the palette. Complex sections can exceed the save limit. Remove entities and blocks with stored data first. Turn off masks, symmetry and settling. Sections keep their orientation.

**Repeat floors under one roof.** Select a foundation, three floors with a balcony on the third, and a roof. Choose **Edit → Repeat selection…**, set the direction to **Up** and choose **Keep ends**. Set **Bottom** and **Top** to the thickness of the foundation and roof in blocks. With **Repeat** at 3, you get nine floors, three balconies and one roof. Set either thickness to zero to repeat that end too. A gap separates the repeated parts only.

The same technique works horizontally for a wall between two pillars. Keep ends appears on sections at least three blocks long along the chosen axis. Changing to a different axis clears the fixed ends. **Leave opening** and **Detach bay** apply to whole repeated sections. To return to those controls, turn off **Keep ends**.

Choose **Names** and label each original material, for example Frame or Glass. Choose **Done** to return to replacements. If you give two roles the same block, you can still change them separately later. Apply a rename to save it even when the blocks stay the same. Undo restores the previous names.

To share an open section, choose **Schematics → Copy section code** and send the text. The other builder selects the destination and chooses **Schematics → Preview section code**. The preview starts at the minimum corner of the active box. It includes names, replacements and spacing. The copy has no link to the original build.

## Detach a bay for custom work

To customize one pier in a complete group of at least two bays, point at the pier and press **G**. Choose **Detach bay…** and check the amber highlight. Right-click a different bay or change its number to move the highlight. Count from the original pin, starting at 1. Confirm with **Detach bay**. You can now edit those blocks independently. **Cancel** returns to the group settings without changing ownership.

**Leave opening** skips a position and can restore the terrain under a previously placed bay. **Detach bay** keeps every block in place. The group remembers the detached space even if you shorten the row. The inspector shows the detached bay number. If a later revision would build there, choose **Skip detached bay** or move the group clear.

Detach before changing the group settings or editing the blocks by hand. Each group can have one detached bay. Undo and redo of the detachment change group membership without changing blocks. If you undo detachment after customizing the bay, those edits may conflict with the next group revision.

## Check the result

Reopen the group with **G**. Change the lintel material and check that all linked copies show the change. The original bay and a detached bay should keep their own blocks. Cancel to leave the placed group as it was.

[Stack settings](/Forma/tools/build/stack/#keep-copies-editable) · [Repeat a generated shape](/Forma/tools/build/shape/#repeat-a-shape)
