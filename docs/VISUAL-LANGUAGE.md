# World previews

[WorldViewport](../src/main/java/com/worive/forma/client/viewport/WorldViewport.java) draws the overlays. [TransformGizmo](../src/main/java/com/worive/forma/client/viewport/TransformGizmo.java) owns the handles.

| Meaning | Treatment |
| --- | --- |
| Selection | Amber outline and tint |
| Pending input | Teal bounds or pins |
| Added blocks | Real textures with green bounds |
| Changes in place | Blue difference highlight |
| Removed blocks | Red shell on affected faces |
| Invalid placement | Red outline without a ghost |
| Cursor target | Cream outline with a dark key |

## Depth and opacity

The standard preview draws the same geometry twice. The first pass writes depth. The second uses `GL_EQUAL` and constant opacity so only the nearest surface blends. At full opacity Recolor uses texture alpha in one pass to preserve stained glass transparency.

Keep hidden outlines faint. Isolation requires loaded chunks. When the preview is incomplete, show the bounds and explain the limit. Omit counts that imply a complete scan.

## Draw order

Follow `drawOverlays` for the active tool. Move draws before selection outlines. Stack, paste and edit previews follow the selection. Within each placement, draw removal shells before ghosts. Draw pins and cursor feedback before the final axis guide.

Restore graphics state after the world pass. Verify depth, transparency and picking with Angelica after resizing the window.
