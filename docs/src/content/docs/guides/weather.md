---
title: "Weather a brick wall"
description: "Use a material mask and weighted variation to age a wall."
sidebar:
  order: 2
---

Use a brick wall with a glass window. For a small practice wall, make it five blocks wide and three high with a single glass pane in the center. [Check how the mask narrows the selection](/Forma/concepts/selections/#what-will-change).

## Protect windows with a mask

1. Choose [Paint](/Forma/tools/terrain/paint/) and leave **Include buried blocks** off.
2. Open **Mask** and clear previous rules. Choose **Only**, add the existing brick variant and enable **Use mask for Paint**. Leave **Solid** off because it broadens the match.
3. Choose **Weighted** and add regular brick with weight 4 and a darker variant with weight 1. This gives each random draw a one-in-five chance of the darker block.
4. Choose **Random**. Right-drag across a short strip including the window. Press **Esc** during the stroke if glass is affected. Otherwise release to apply.
5. Check the window from both sides. On the next strip, try **Clustered** with the same weights. Compare the size of the patches from across the room.

## Put more wear near the corners

Try **Wear** with the darker variant later in the list. For a damp base, try **Damp** with clean brick first and stained blocks later. Adjust height and strength. A [gradient](/Forma/concepts/patterns/) can also fade from dark at the bottom to clean brick above.

Clear the mask when finished. If a second pass skips the darker blocks, the original rule still accepts only regular brick.
