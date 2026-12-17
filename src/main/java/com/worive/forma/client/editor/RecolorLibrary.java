package com.worive.forma.client.editor;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Comparator;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Function;

import com.worive.forma.client.editor.RecolorSession.Band;
import com.worive.forma.client.editor.RecolorSession.Role;
import com.worive.forma.common.core.BlockVariant;

/** Client presets. Positions and block entity data never travel with a palette. */
public final class RecolorLibrary {

    public record Shade(BlockVariant source, BlockVariant output) {}

    public record Slot(String name, int count, List<Shade> shades, GroupPattern pattern) {

        public BlockVariant first() {
            return pattern == null ? shades.get(0).output
                : pattern.stops()
                    .get(0)
                    .block();
        }
    }

    public record Palette(String name, List<Slot> slots) {}

    private final List<Palette> saved = new ArrayList<>();
    private final Consumer<String[]> persist;

    public RecolorLibrary(String[] lines, Consumer<String[]> persist) {
        this.persist = persist;
        for (String line : lines) {
            try {
                Palette palette = decode(line);
                if (palette != null) saved.add(palette);
            } catch (IllegalArgumentException | IndexOutOfBoundsException malformed) {
                // Keep loading the other independent records.
            }
        }
    }

    public List<Palette> list() {
        return java.util.Collections.unmodifiableList(saved);
    }

    public static Palette capture(String name, RecolorSession draft) {
        List<Slot> slots = new ArrayList<>();
        for (Role role : draft.roles()) if (!role.excluded) {
            List<Shade> shades = new ArrayList<>();
            for (Band band : role.bands) shades.add(new Shade(band.source, band.target));
            slots.add(new Slot(role.name, role.count(), List.copyOf(shades), role.pattern()));
        }
        slots.sort(
            Comparator.comparingInt(Slot::count)
                .reversed());
        return new Palette(name.trim(), List.copyOf(slots));
    }

    public boolean save(Palette palette) {
        if (palette.name.isBlank() || palette.slots.isEmpty()
            || saved.stream()
                .anyMatch(p -> p.name.equalsIgnoreCase(palette.name)))
            return false;
        saved.add(palette);
        write();
        return true;
    }

    public void delete(Palette palette) {
        if (saved.remove(palette)) write();
    }

    private void write() {
        persist.accept(
            saved.stream()
                .map(RecolorLibrary::encode)
                .toArray(String[]::new));
    }

    /** Reserve name matches, then compare usage share and original color. */
    private static Slot closest(Role role, List<Slot> slots, int sourceTotal, int targetTotal,
        Function<BlockVariant, Material> resolve) {
        Material from = resolve.apply(role.bands.get(0).source);
        Slot best = null;
        double minimum = Double.POSITIVE_INFINITY;
        for (Slot slot : slots) {
            double score = Math.abs((double) role.count() / sourceTotal - (double) slot.count() / targetTotal);
            Material candidate = resolve.apply(slot.shades.get(0).source);
            if (from != null && candidate != null && from.sample != null && candidate.sample != null) {
                if (!from.sample.shape()
                    .equals(candidate.sample.shape())) score += 1;
                score += .25 * ColorMath.distance(from.sample.lab(), candidate.sample.lab());
            }
            if (score < minimum) {
                best = slot;
                minimum = score;
            }
        }
        return best;
    }

    public static int apply(Palette palette, RecolorSession draft, Function<BlockVariant, Material> resolve) {
        // Unmatched roles always show the original build, independent of the last preview.
        // Record the reset and new assignments as one undoable change.
        draft.resetOutputs();
        List<Slot> remaining = new ArrayList<>(palette.slots);
        List<Role> roles = new ArrayList<>(draft.roles());
        roles.sort(
            Comparator.comparingInt(Role::count)
                .reversed());
        int total = remaining.stream()
            .mapToInt(Slot::count)
            .sum();
        int skipped = 0;
        for (int pass = 0; pass < 2; pass++) {
            for (Role role : new ArrayList<>(roles)) {
                if (role.excluded) continue;
                Slot slot = pass == 0 ? remaining.stream()
                    .filter(s -> s.name.equalsIgnoreCase(role.name))
                    .findFirst()
                    .orElse(null) : closest(role, remaining, draft.total(), total, resolve);
                if (slot == null) continue;
                remaining.remove(slot);
                roles.remove(role);
                if (!role.locked) skipped += assign(slot, role, resolve);
            }
        }
        draft.invalidate();
        return skipped;
    }

    private static int assign(Slot slot, Role role, Function<BlockVariant, Material> resolve) {
        int skipped = 0;
        if (slot.pattern != null) {
            for (var stop : slot.pattern.stops()) {
                Material m = resolve.apply(stop.block());
                if (m == null || m.blockEntity) skipped++;
            }
            if (skipped == 0) role.pattern(slot.pattern);
            return skipped;
        }
        for (int i = 0; i < role.bands.size(); i++) {
            Band band = role.bands.get(i);
            Shade shade = slot.shades.get(Math.min(i, slot.shades.size() - 1));
            if (!shade.source.equals(band.source)) {
                for (Shade candidate : slot.shades) if (candidate.source.equals(band.source)) {
                    shade = candidate;
                    break;
                }
            }
            Material material = resolve.apply(shade.output);
            if (material == null || material.blockEntity) skipped++;
            else band.target = shade.output;
        }
        return skipped;
    }

    private static String text(String s) {
        return Base64.getUrlEncoder()
            .withoutPadding()
            .encodeToString(s.getBytes(StandardCharsets.UTF_8));
    }

    private static String read(String s) {
        return new String(
            Base64.getUrlDecoder()
                .decode(s),
            StandardCharsets.UTF_8);
    }

    private static String encode(Palette palette) {
        boolean hasFade = palette.slots.stream()
            .anyMatch(
                slot -> slot.pattern != null && (slot.pattern.direction() == GroupPattern.Direction.BASE
                    || slot.pattern.fadeHeight() != GroupPattern.DEFAULT_FADE));
        StringBuilder out = new StringBuilder(hasFade ? "v4:" : "v3:").append(text(palette.name));
        for (Slot slot : palette.slots) {
            out.append('|')
                .append(text(slot.name))
                .append(':')
                .append(slot.count);
            for (Shade shade : slot.shades) for (BlockVariant b : List.of(shade.source, shade.output)) out.append(':')
                .append(text(b.registry()))
                .append(':')
                .append(b.metadata());
            GroupPattern pattern = slot.pattern;
            if (pattern != null) {
                out.append('~')
                    .append(pattern.direction())
                    .append(':')
                    .append(pattern.clustered() ? 1 : 0)
                    .append(':')
                    .append(pattern.seed())
                    .append(':')
                    .append(pattern.spread());
                if (hasFade) out.append(':')
                    .append(pattern.fadeHeight());
                for (var stop : pattern.stops()) out.append(':')
                    .append(
                        text(
                            stop.block()
                                .registry()))
                    .append(':')
                    .append(
                        stop.block()
                            .metadata())
                    .append(':')
                    .append(stop.weight());
            }
        }
        return out.toString();
    }

    private static BlockVariant variant(String[] fields, int offset) {
        int meta = Integer.parseInt(fields[offset + 1]);
        String id = read(fields[offset]);
        if (meta < 0 || meta > 15 || id.isBlank()) throw new IllegalArgumentException();
        return new BlockVariant(id, meta);
    }

    private static Palette decode(String line) {
        boolean legacy = line.startsWith("v1:");
        boolean hasFade = line.startsWith("v4:");
        boolean hasSpread = hasFade || line.startsWith("v3:");
        if (!legacy && !hasSpread && !line.startsWith("v2:")) return null;
        String[] parts = line.substring(3)
            .split("[|]", -1);
        String name = read(parts[0]);
        if (parts.length < 2 || name.isBlank()) return null;
        List<Slot> slots = new ArrayList<>();
        for (int i = 1; i < parts.length; i++) {
            String[] sections = parts[i].split("~", -1);
            if (sections.length > 2 || legacy && sections.length > 1) return null;
            GroupPattern pattern = null;
            if (sections.length == 2) {
                String[] recipe = sections[1].split(":", -1);
                int firstStop = hasFade ? 5 : hasSpread ? 4 : 3;
                if (recipe.length < firstStop + 3 || (recipe.length - firstStop) % 3 != 0) return null;
                List<GroupPattern.Stop> stops = new ArrayList<>();
                for (int j = firstStop; j < recipe.length; j += 3)
                    stops.add(new GroupPattern.Stop(variant(recipe, j), Integer.parseInt(recipe[j + 2])));
                pattern = new GroupPattern(
                    stops,
                    GroupPattern.Direction.valueOf(recipe[0]),
                    recipe[1].equals("1"),
                    Integer.parseInt(recipe[2]),
                    hasSpread ? Integer.parseInt(recipe[3]) : 1,
                    hasFade ? Integer.parseInt(recipe[4]) : GroupPattern.DEFAULT_FADE);
            }
            String[] fields = sections[0].split(":", -1);
            if (fields.length < 6 || fields.length % 4 != 2) return null;
            List<Shade> shades = new ArrayList<>();
            for (int j = 2; j < fields.length; j += 4)
                shades.add(new Shade(variant(fields, j), variant(fields, j + 2)));
            int count = Integer.parseInt(fields[1]);
            if (count <= 0) return null;
            slots.add(new Slot(read(fields[0]), count, List.copyOf(shades), pattern));
        }
        return new Palette(name, List.copyOf(slots));
    }
}
