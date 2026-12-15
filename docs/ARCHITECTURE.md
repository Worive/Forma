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

## Viewport integration

[EditorScreen](../src/main/java/com/worive/forma/client/EditorScreen.java) routes each gesture to one owner. `ViewportTools` handles targeting and confirmation. `ViewportTransform` handles gizmo drags. Keep UI, framebuffer and world coordinates distinct. Check picking after resize or scale changes. See [visual language](VISUAL-LANGUAGE.md).

## World edits

[BuildActions](../src/main/java/com/worive/forma/client/editor/BuildActions.java) turns a confirmed preview into a `BuildRequest`. The [backend](../src/main/java/com/worive/forma/common/api/BuildBackend.java) returns a result, timeline and any updated clipboard. Remote requests go through [server validation](../src/main/java/com/worive/forma/server/RemoteEdits.java) on the server tick.

[BlockEdits](../src/main/java/com/worive/forma/server/BlockEdits.java) records actual changes. [BuildJournal](../src/main/java/com/worive/forma/server/BuildJournal.java) persists history per player and dimension within the save budget. Path and Recolor drafts have separate undo stacks. A draft can change without writing to the world.
