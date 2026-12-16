# Architecture

[ArchitectureTest](../src/test/java/com/worive/forma/ArchitectureTest.java) enforces package dependencies. The client and server share contracts and world logic. Dedicated servers must be able to load common code without client classes.

| Package | Responsibility |
| --- | --- |
| `common/core`, `common/api` | Pure models, requests, results and backend interfaces |
| `common/world` | Minecraft world reads shared by previews and edits |
| `client/editor`, `client/ui` | Editor state, drafts, controls and layout without Minecraft dependencies |
| `client/viewport`, `client/render` | Picking, camera, overlays and drawing |
| `client/integrated` | Bridge from the client to the integrated server |
| `network`, `server` | Packet limits, sessions, permissions, world writes and history |

## Workspace preferences

`ToolPalette` and `ToolCatalog` share `ToolSearch` results. A favorite stores the tool ID or a specific action ID so selecting an action can restore its mode. `EditorPreferences` persists the ordered IDs and workspace layouts through `ToolPreferences`.

`ToolPalette` defaults to labeled rows grouped by family. Auto switches to a strip below 840 logical pixels. Only Grid reserves space below its tiles for the material browser. `Workspace` moves the single output and Sets there when they fit. Other layouts keep output controls in the inspector. Pinning uses the same `MaterialShelf` in a dock.

`WorkspaceDocks` handles panel drags and resizing. `WorkspaceLayout` fits the preferred geometry to the available viewport without overwriting it. Slot 0 holds the current layout on close. Slots 1–3 hold explicit saves and survive a layout reset. `MaterialShelf` and the picker share `PaletteGrid`. Group headers expand registry IDs. Only individual variants can be applied.

## Viewport integration

[EditorScreen](../src/main/java/com/worive/forma/client/EditorScreen.java) routes each gesture to one owner. `ViewportTools` handles targeting and confirmation. `ViewportTransform` handles gizmo drags. Keep UI, framebuffer and world coordinates distinct. Check picking after resize or scale changes. See [visual language](VISUAL-LANGUAGE.md).

## World edits

[BuildActions](../src/main/java/com/worive/forma/client/editor/BuildActions.java) turns a confirmed preview into a `BuildRequest`. The [backend](../src/main/java/com/worive/forma/common/api/BuildBackend.java) returns a result, timeline and any updated clipboard. Remote requests go through [server validation](../src/main/java/com/worive/forma/server/RemoteEdits.java) on the server tick.

[BlockEdits](../src/main/java/com/worive/forma/server/BlockEdits.java) records actual changes. [BuildJournal](../src/main/java/com/worive/forma/server/BuildJournal.java) persists history per player and dimension within the save budget. Path, Recolor and paste drafts have separate client-side undo stacks.

During placement, `Workspace` routes Undo and Redo to `PasteHistory` even when a stack is empty. Explicit world commands still use the backend. Each completed gesture records one change to the anchor, transform or pivot. A null anchor means the preview follows the cursor.

`EditorState` keeps the paused pose and history with the source clipboard while another tool owns the transform frame. Resume requires the same clipboard instance. `ViewportTools` checks the submitted placement and revision before clearing adjustments on success so a late reply cannot erase a newer preview. Repeated placements start with empty stacks.
