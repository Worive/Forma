package com.worive.forma.client.ui.workspace;

import com.worive.forma.client.editor.Tool;
import com.worive.forma.client.editor.Tool.Family;
import com.worive.forma.client.ui.widget.Icon;
import com.worive.forma.client.ui.widget.Theme;

/** How tools and tool families appear in the workspace. */
final class ToolStyle {

    private ToolStyle() {}

    static Icon icon(Tool tool) {
        return switch (tool) {
            case BOX -> Icon.BOX;
            case POLYGON -> Icon.POLYGON;
            case WAND -> Icon.WAND;
            case SHAPE_SELECT -> Icon.SHAPE_SELECT;
            case FILL -> Icon.FILL;
            case RECOLOR -> Icon.RECOLOR;
            case HOLLOW -> Icon.HOLLOW;
            case SHAPE -> Icon.SHAPE;
            case MOVE -> Icon.TRANSFORM;
            case STACK -> Icon.STACK;
            case CLIPBOARD -> Icon.CLIPBOARD;
            case PAINT -> Icon.BRUSH;
            case SMOOTH -> Icon.SMOOTH;
            case SCULPT -> Icon.SCULPT;
            case DEFORM -> Icon.GENERATE;
            case ERASE -> Icon.ERASE;
            case FLOOD -> Icon.FLOOD;
            case SURFACE -> Icon.SURFACE;
            case VEGETATION -> Icon.VEGETATION;
            case LIGHTING -> Icon.LIGHTING;
            case BIOME -> Icon.BIOME;
            case INSPECT -> Icon.SEARCH;
            case CLEANUP -> Icon.CLEAR;
            case NONE -> Icon.CUBE;
        };
    }

    static int color(Tool tool) {
        return color(tool.family);
    }

    static int color(Family family) {
        return switch (family) {
            case SELECTION -> Theme.PREVIEW;
            case BUILD -> Theme.ACCENT;
            case BRUSH -> Theme.READY;
            case WORLD -> Theme.WORLD;
        };
    }
}
