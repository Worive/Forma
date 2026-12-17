---
title: "FAQ and troubleshooting"
description: "Resolve common problems opening the editor, applying edits or finding files."
sidebar:
  order: 3
---

## Right Shift does nothing

Check **Options → Controls → Forma**. Rebind the key if another mod uses it. For shortcuts inside the editor, [change keybinds](/Forma/start/controls/#change-keybinds). Verify the instance has the regular jar, enter Creative mode and check [server permissions](/Forma/help/server/).

## The editor is missing a control

Press **F4** to restore hidden panels. Try a window at least 960 × 540 and reduce UI scale with **Ctrl+−**. Check your installed version against the [release notes](https://github.com/Worive/Forma/releases/latest). These docs follow the development build.

## My edit affects nothing

Clear the [mask](/Forma/concepts/masks/), select a small loaded area and choose an output different from the existing blocks. Check source metadata in Replace. For a terrain brush, try ground away from liquids, bedrock and machines.

## How can I protect windows while painting?

Choose **Replace** with the exact wall variant as **From**, or exclude the glass group in [Recolor](/Forma/tools/build/recolor/). Check with **I** before applying. For a brush, [mask just the brick](/Forma/guides/weather/#protect-windows-with-a-mask) and cancel with **Esc** before releasing if the glass changes.

## Undo moved a pin instead of removing blocks

Open **Edit → World edit history** while in a draft, or **Review recent edits** outside it. Check the entry and step count before choosing it. Use **Edit → Undo world edit** when you want to undo the placed blocks directly. [Choose the right undo](/Forma/help/safety/#choose-the-right-undo).

## A saved build is missing

Check the active instance’s `schematics/` folder and the browser’s **Trash**. A clipboard copy alone is temporary. [Review file formats](/Forma/schematics/files/).

## Report a bug

[Open a GitHub issue](https://github.com/Worive/Forma/issues/new?template=bug_report.md). Include both versions, singleplayer or server, the tool and settings, what you expected and the smallest steps that reproduce the problem. Attach a screenshot or relevant log excerpt after removing private details.
