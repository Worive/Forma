package com.worive.forma.client.editor;

/** Editing tools offered by the workspace. Unavailable tools are listed but cannot be selected yet. */
public enum Tool {

    BOX("Select", "Select", Family.SELECTION, true),
    POLYGON("Lasso / Polygon", "Polygon", Family.SELECTION, true),
    WAND("Magic Wand", "Magic Wand", Family.SELECTION, true),
    SHAPE_SELECT("Shape Select", "Shape Select", Family.SELECTION, true),
    FILL("Fill / Replace", "Fill / Replace", Family.BUILD, true),
    RECOLOR("Recolor", "Recolor", Family.BUILD, true),
    HOLLOW("Hollow Existing", "Hollow", Family.BUILD, true),
    SHAPE("Shape & Path", "Shape & Path", Family.BUILD, true),
    MOVE("Move Blocks", "Move Blocks", Family.BUILD, true),
    STACK("Stack", "Stack", Family.BUILD, true),
    CLIPBOARD("Paste & Schematics", "Paste", Family.BUILD, true),
    PAINT("Paint", "Paint", Family.BRUSH, true),
    SMOOTH("Smooth Brush", "Smooth Brush", Family.BRUSH, true),
    SCULPT("Sculpt & Raise", "Sculpt & Raise", Family.BRUSH, true),
    DEFORM("Generate / Deform", "Generate", Family.BRUSH, true),
    ERASE("Erase", "Erase", Family.WORLD, true),
    FLOOD("Flood Fill", "Flood Fill", Family.WORLD, true),
    SURFACE("Surface / Liquids", "Surface / Liquids", Family.WORLD, true),
    VEGETATION("Vegetation", "Vegetation", Family.WORLD, true),
    LIGHTING("Lighting", "Lighting", Family.WORLD, true),
    BIOME("Biome & Regen", "Biome & Regen", Family.WORLD, true),
    INSPECT("Inspect", "Inspect", Family.WORLD, true),
    CLEANUP("Entity Cleanup", "Entity Cleanup", Family.WORLD, true),
    NONE("Tool settings", "Tool settings", Family.BUILD, false);

    public final String title;
    public final String railLabel;
    public final Family family;
    public final boolean available;

    Tool(String title, String railLabel, Family family, boolean available) {
        this.title = title;
        this.railLabel = railLabel;
        this.family = family;
        this.available = available;
    }

    /** Whether the tool's edits change blocks, so masks limit them. */
    public boolean masked() {
        return switch (this) {
            case FILL, RECOLOR, HOLLOW, SHAPE, MOVE, STACK, CLIPBOARD, PAINT, SMOOTH, SCULPT, DEFORM, ERASE, FLOOD, SURFACE, VEGETATION -> true;
            default -> false;
        };
    }

    public boolean supportsSymmetry() {
        return this == SHAPE || this == PAINT || this == SMOOTH;
    }

    public enum Family {

        SELECTION("Selection"),
        BUILD("Build & Transform"),
        BRUSH("Brush & Terrain"),
        WORLD("Utilities & World");

        public final String title;

        Family(String title) {
            this.title = title;
        }
    }
}
