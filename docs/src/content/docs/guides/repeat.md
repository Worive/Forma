---
title: "Repeat a factory bay"
description: "Turn one wall section into a production hall with evenly spaced windows."
sidebar:
  order: 4
---

Build one test bay facing north, running east along +X. Make a pillar, three columns of glass and an end pillar. The goal is three bays sharing pillars, with no doubled supports.

## Set a fixed step

1. [Select](/Forma/tools/selection/select/) the first pillar and three window columns, from floor to lintel. Leave out the end pillar. The repeating unit is four blocks wide.
2. Open **Stack → Line**. Turn off **Both sides** and choose **+X**. For a wall running south, use **+Z** instead. The direction preset places the next copy edge to edge.
3. Start with one new copy. The first copied pillar should line up with the end pillar. If you see two pillars together, recheck the selected width.
4. Set **New copies** to 2. Check for pillar centers at offsets 0, 4 and 8. Leave space for the final pillar. Confirm with **Enter**, then finish the wall with a pillar at offset 12.

If changing the count moves the first copy, you may have right-clicked an endpoint. Choose the direction preset again to restore the [fixed step](/Forma/tools/build/stack/#line).

## Return to a row later

To revise the spacing or materials across the entire row later, [save it as an editable section](/Forma/guides/editable-sections/).

## Follow a curve

For lamps along a road, copy one lamp and use [Shape & Path → Array](/Forma/tools/build/shape/#edit-a-route). Copies retain their orientation by default. Enable **Follow path** for supported quarter turns. Increase spacing on tight corners. For pillars around a circular hall use [Rotated copies](/Forma/tools/build/stack/#rotated-copies) around a common axis.
