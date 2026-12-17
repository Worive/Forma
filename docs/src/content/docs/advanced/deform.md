---
title: "Deformation and noise"
description: "Resample the source region or distort it with repeatable noise."
sidebar:
  order: 2
---

Select a small striped test wall with spare space above and below. Distinct horizontal stripes make the sampling direction visible.

## Deform

In **Center** coordinates, enter `y += 1`. Each destination reads one block above itself. A stripe therefore appears one block lower. Check the boundary of the region before applying. Use **Move Blocks** for an ordinary relocation.

## Tune a built-in deformation

For an existing build, select the build and some air around it. Choose **Deform** and try **Twist**. Adjust the degrees slider to turn the upper layers while keeping the base fixed. **Taper**, **Shear** and **Bend** work the same way. Zero restores the original sampling. These examples use normalized coordinates and repeat edge blocks where the source would fall outside the selection.

## Distort

1. Keep **Seed** fixed while tuning the effect. The same seed reproduces the same offsets on the same input.
2. Start with low **Strength**. It limits the sample displacement in blocks on each axis.
3. Increase **Scale** for smoother variation across the selection. Reduce it for shorter, rougher changes.
4. Try **New seed** once the scale looks right.

Avoid machines and inventories when experimenting with resampling. [Review the original and the differences](/Forma/concepts/previews/).
