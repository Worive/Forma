package com.worive.forma.client.editor;

import java.util.ArrayList;
import java.util.List;

import com.worive.forma.client.editor.EditorState.MatchEntry;
import com.worive.forma.common.core.BlockMask;
import com.worive.forma.common.core.Cuboid;
import com.worive.forma.common.core.Selection;

/** The editable rules of one mask: the global mask or a tool's own. See {@link BlockMask}. */
public final class MaskSettings {

    public final List<MatchEntry> blocks = new ArrayList<>();
    public boolean except;
    public boolean air;
    public boolean solid;
    public boolean surface;
    public BlockMask.Face face = BlockMask.Face.ANY;
    public boolean skipDevices;
    public BlockMask.Slope slope = BlockMask.Slope.ANY;
    public final List<MatchEntry> nearby = new ArrayList<>();
    public int radius = 2;
    public boolean avoid = true;
    public boolean sky;
    public boolean anyNeighbor;
    public Integer minY;
    public Integer maxY;
    public final List<MatchEntry> above = new ArrayList<>();
    public final List<MatchEntry> below = new ArrayList<>();
    public final List<MatchEntry> touching = new ArrayList<>();

    private List<BlockMask.Reserved> reserved = List.of();

    public int reservedCount() {
        return reserved.size();
    }

    public void clearReserved() {
        reserved = List.of();
        inspecting = overrideOnce = false;
    }

    public boolean inspecting;
    public boolean overrideOnce;

    public List<BlockMask.Reserved> reservations() {
        return reserved;
    }

    BlockMask reservationsOnly(boolean devices) {
        if (!devices && (overrideOnce || reserved.isEmpty())) return null;
        MaskSettings protection = new MaskSettings();
        if (!overrideOnce) protection.reserved = reserved;
        return protection.mask(devices);
    }

    /** Reject the entire addition if even one part cannot be protected. */
    public String reserve(Selection selection, boolean apply) {
        List<Cuboid> boxes = selection.outlines();
        if (boxes.isEmpty()) return "Select an area first";
        if (boxes.size() > BlockMask.MAX_RESERVED) return "Select at most " + BlockMask.MAX_RESERVED + " boxes";
        List<BlockMask.Reserved> next = new ArrayList<>(reserved);
        for (Cuboid box : boxes) {
            try {
                var area = new BlockMask.Reserved(box.min, box.max);
                if (!next.contains(area)) next.add(area);
            } catch (IllegalArgumentException invalid) {
                return "Select boxes within the world of at most 65,536 blocks each";
            }
        }
        if (next.size() > BlockMask.MAX_RESERVED) return "At most " + BlockMask.MAX_RESERVED + " reserved boxes";
        if (next.size() == reserved.size()) return "Already reserved";
        if (apply) {
            reserved = List.copyOf(next);
            overrideOnce = false;
        }
        return null;
    }

    public boolean combinesNeighbors() {
        return (!above.isEmpty() ? 1 : 0) + (!below.isEmpty() ? 1 : 0) + (!touching.isEmpty() ? 1 : 0) >= 2;
    }

    public boolean active() {
        return !reserved.isEmpty() || !blocks.isEmpty()
            || air
            || solid
            || face != BlockMask.Face.ANY
            || slope != BlockMask.Slope.ANY
            || !nearby.isEmpty()
            || skipDevices
            || surface
            || sky
            || minY != null
            || maxY != null
            || !above.isEmpty()
            || !below.isEmpty()
            || !touching.isEmpty();
    }

    /** Whether the Y range is empty, so the mask allows nothing. */
    public boolean inverted() {
        return minY != null && maxY != null && minY > maxY;
    }

    public void clear() {
        clearReserved();
        blocks.clear();
        above.clear();
        below.clear();
        touching.clear();
        nearby.clear();
        radius = 2;
        avoid = true;
        slope = BlockMask.Slope.ANY;
        except = air = solid = surface = sky = anyNeighbor = false;
        face = BlockMask.Face.ANY;
        skipDevices = false;
        minY = maxY = null;
    }

    /** The mask, or null when it allows every block. */
    public BlockMask mask() {
        return mask(skipDevices);
    }

    BlockMask mask(boolean protectDevices) {
        if (!protectDevices && !active()) return null;
        return new BlockMask(
            except,
            MatchEntry.entries(blocks),
            air,
            solid,
            surface,
            minY,
            maxY,
            MatchEntry.entries(above),
            MatchEntry.entries(below),
            MatchEntry.entries(touching),
            sky,
            anyNeighbor && combinesNeighbors(),
            face,
            protectDevices,
            slope,
            nearby.isEmpty() ? null : new BlockMask.Proximity(MatchEntry.entries(nearby), radius, avoid),
            reserved);
    }

    /** A short summary, such as "Only Stone +1 · Below Grass · Y 10–64", or "" when inactive. */
    public String label() {
        List<String> parts = new ArrayList<>();
        for (MatchEntry match : blocks) parts.add(match.material.name + (match.anyMetadata ? " (any)" : ""));
        if (air) parts.add("Air");
        if (solid) parts.add("Solid");
        List<String> rules = new ArrayList<>();
        if (!parts.isEmpty()) rules.add((except ? "Except " : "Only ") + list(parts));
        List<String> neighbors = new ArrayList<>();
        neighbor(neighbors, "Above ", above);
        neighbor(neighbors, "Below ", below);
        neighbor(neighbors, "Touching ", touching);
        if (!neighbors.isEmpty()) rules.add(String.join(anyNeighbor ? " or " : " · ", neighbors));
        if (slope != BlockMask.Slope.ANY) rules.add(slope.label);
        neighbor(rules, (avoid ? "Avoid " : "Near ") + "(" + radius + ") ", nearby);
        if (!reserved.isEmpty()) rules.add("Reserved " + reserved.size());
        if (skipDevices) rules.add("Skip devices");
        if (face != BlockMask.Face.ANY) rules.add(face.label);
        else if (surface) rules.add("Surface");
        if (sky) rules.add("Open to sky");
        if (minY != null || maxY != null)
            rules.add("Y " + (minY == null ? "…" : minY) + "–" + (maxY == null ? "…" : maxY));
        return String.join(" · ", rules);
    }

    private static void neighbor(List<String> rules, String prefix, List<MatchEntry> entries) {
        if (entries.isEmpty()) return;
        List<String> names = new ArrayList<>();
        for (MatchEntry entry : entries) names.add(entry.material.name);
        rules.add(prefix + list(names));
    }

    private static String list(List<String> names) {
        return names.get(0) + (names.size() > 1 ? " +" + (names.size() - 1) : "");
    }
}
