---
title: "Entity Cleanup"
description: "Review and remove selected types of loaded entities in an area."
sidebar:
  order: 8
---

**[Utilities & World](/Forma/tools/#utilities--world)** · A selection or radius · Review removal before confirming

Review and remove selected types of loaded entities in an area.

:::caution[Check history before removing entities]
An edit that removes entities can prevent earlier undo steps from surviving a reload. Back up first and [check the save window](/Forma/help/safety/#what-survives-a-reload).
:::

## Remove ordinary drops

1. Start with a small selection or choose **Radius** and right-click to pin the center.
2. Check only the categories you intend to remove. For loose drops choose **Dropped items** alone.
3. Click **Remove entities…** to review the proposed removal and cancel if any category is unexpected.

## Settings and behavior

Radius extends along each axis. Click **Radius** again to return to a camera-centered area. Only loaded entities count.

Players and mounted entities stay. Named items survive ordinary drop cleanup. Keep pets, named entities, villagers and golems unchecked to protect them. Back up before removing anything valuable.

### Check the boundaries

Radius is measured from the center along each axis, up to 64 blocks. Pin the center before moving the camera. Use **Selection** to confine cleanup to one room.

**Experience orbs**, **Item frames**, **Paintings** and **Minecarts & boats** are separate categories. Leave those unchecked when clearing drops in a decorated station. A block mask does not restrict entity removal.

## Next steps

[History and backups](/Forma/help/safety/)
