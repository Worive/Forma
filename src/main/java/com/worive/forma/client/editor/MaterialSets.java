package com.worive.forma.client.editor;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collections;
import java.util.List;
import java.util.function.BiConsumer;
import java.util.stream.Stream;

import com.worive.forma.client.editor.EditorState.PatternMode;
import com.worive.forma.common.api.OutputPattern;
import com.worive.forma.common.core.BlockVariant;

/**
 * Recently chosen block variants and named materials or weighted mixes, stored by registry name and metadata. Lines
 * that do not parse are written back unchanged, so a set is never lost to a version or hand edit.
 */
public final class MaterialSets {

    public static final int RECENT = 12;
    public static final int MAX_NAME = 48;

    private static final String SHARE_PREFIX = "M1:";
    private static final int MAX_SHARE = 16 * 1024;

    public record Entry(BlockVariant block, int weight) {}

    /** A weighted output can travel across tools and worlds. Its gradient pins belong to the current site. */
    public record Pattern(PatternMode mode, long seed, int scale, boolean spherical, int dither, int strength) {

        public Pattern(PatternMode mode, long seed, int scale, boolean spherical, int dither) {
            this(mode, seed, scale, spherical, dither, OutputPattern.DEFAULT_DAMP_STRENGTH);
        }

        public Pattern {
            if (mode == null || scale < 1
                || strength < 0
                || strength > 100
                || scale > OutputPattern.MAX_SCALE
                || dither < 0
                || dither > OutputPattern.MAX_DITHER) throw new IllegalArgumentException("Invalid material pattern");
        }

        public static Pattern capture(EditorState state) {
            if (!state.usesFillMix() || state.pairOutputs()) return null;
            return new Pattern(
                state.patternMode,
                state.patternSeed,
                state.clusterScale,
                state.gradientSpherical,
                state.gradientDither,
                state.patternMode == PatternMode.DAMP ? state.dampStrength : OutputPattern.DEFAULT_DAMP_STRENGTH);
        }

        public void restore(EditorState state) {
            state.patternMode = mode;
            state.patternSeed = seed;
            state.clusterScale = scale;
            state.gradientSpherical = spherical;
            state.gradientDither = dither;
            if (mode == PatternMode.DAMP) state.dampStrength = strength;
            state.gradientPicking = 0;
            state.gradientFrom = state.gradientTo = null;
        }
    }

    /** A null pattern keeps existing output controls unchanged when loading a plain or legacy set. */
    public record Set(String name, List<Entry> entries, Pattern pattern) {

        public Set(String name, List<Entry> entries) {
            this(name, entries, null);
        }

        public Set {
            entries = List.copyOf(entries);
        }

        /** Relative weights such as {@code 3:1}, or an empty string for one block. */
        public String ratio() {
            if (entries.size() < 2) return "";
            StringBuilder ratio = new StringBuilder();
            for (Entry entry : entries) ratio.append(ratio.length() == 0 ? "" : ":")
                .append(entry.weight);
            return ratio.toString();
        }
    }

    private final List<BlockVariant> recent = new ArrayList<>();
    private final List<Set> sets = new ArrayList<>();
    private final List<String> unreadable = new ArrayList<>();
    private final BiConsumer<String[], String[]> save;

    /** {@code save} receives the recent and set lines to persist. */
    public MaterialSets(String[] recentLines, String[] setLines, BiConsumer<String[], String[]> save) {
        this.save = save;
        for (String line : recentLines) {
            String[] parts = line.split("\t", -1);
            if (parts.length == 2 && recent.size() < RECENT) {
                try {
                    recent.add(new BlockVariant(parts[0], Integer.parseInt(parts[1])));
                } catch (NumberFormatException ignored) {}
            }
        }
        for (String line : setLines) {
            Set set = decode(line);
            if (set == null) unreadable.add(line);
            else sets.add(set);
        }
    }

    public static MaterialSets inMemory() {
        return new MaterialSets(new String[0], new String[0], (recent, sets) -> {});
    }

    public List<BlockVariant> recent() {
        return Collections.unmodifiableList(recent);
    }

    public List<Set> sets() {
        return Collections.unmodifiableList(sets);
    }

    public void used(BlockVariant block) {
        usedAll(List.of(block));
    }

    /** Promote a loaded set in row order, writing the recent strip just once. */
    public void usedAll(List<BlockVariant> blocks) {
        List<BlockVariant> next = Stream.concat(blocks.stream(), recent.stream())
            .distinct()
            .limit(RECENT)
            .toList();
        if (next.equals(recent)) return;
        recent.clear();
        recent.addAll(next);
        persist();
    }

    public static boolean validName(String name) {
        return !name.isEmpty() && name.length() <= MAX_NAME
            && name.equals(name.trim())
            && name.chars()
                .noneMatch(c -> c < ' ' || c == '<' || c == '>');
    }

    public Set find(String name) {
        for (Set set : sets) if (set.name.equalsIgnoreCase(name)) return set;
        return null;
    }

    /** Saves under a name, replacing a set with the same name in place. */
    public Set save(String name, List<Entry> entries) {
        return save(name, entries, null);
    }

    public Set save(String name, List<Entry> entries, Pattern pattern) {
        if (!validName(name) || entries.isEmpty()) throw new IllegalArgumentException("Invalid material set");
        Set saved = new Set(name, entries, pattern);
        int index = sets.indexOf(find(name));
        if (index < 0) sets.add(saved);
        else sets.set(index, saved);
        persist();
        return saved;
    }

    public Set rename(Set set, String name) {
        Set other = find(name);
        if (!validName(name) || other != null && other != set) throw new IllegalArgumentException("Invalid name");
        Set renamed = new Set(name, set.entries, set.pattern);
        sets.set(sets.indexOf(set), renamed);
        persist();
        return renamed;
    }

    public void delete(Set set) {
        if (sets.remove(set)) persist();
    }

    /** Import without replacing a builder's local mix. Repeated pastes select the same entry. */
    public Set importSet(Set incoming) {
        String base = incoming.name();
        String candidate = base;
        int number = 2;
        Set existing;
        while ((existing = find(candidate)) != null) {
            if (existing.entries.equals(incoming.entries)
                && java.util.Objects.equals(existing.pattern, incoming.pattern)) return existing;
            String suffix = " (" + number++ + ")";
            int length = Math.min(base.length(), MAX_NAME - suffix.length());
            if (Character.isHighSurrogate(base.charAt(length - 1))) length--;
            candidate = base.substring(0, length) + suffix;
        }
        return save(candidate, incoming.entries, incoming.pattern);
    }

    /** A single clipboard token, or null if the set cannot be shared. */
    public static String share(Set set) {
        if (set == null || set.entries.stream()
            .map(Entry::block)
            .distinct()
            .count() != set.entries.size()) return null;
        String line = encode(set);
        if (line.length() > MAX_SHARE || !set.equals(decode(line))) return null;
        return token(line);
    }

    private static String token(String line) {
        if (line.chars()
            .anyMatch(c -> c != '\t' && Character.isISOControl(c))) return null;
        String text = SHARE_PREFIX + Base64.getEncoder()
            .encodeToString(line.getBytes(StandardCharsets.UTF_8));
        return text.length() <= MAX_SHARE ? text : null;
    }

    /** Preview one set without saving it or updating recent blocks. */
    public static Set shared(String text) {
        if (text == null || text.length() > MAX_SHARE || !text.startsWith(SHARE_PREFIX)) return null;
        try {
            byte[] bytes = Base64.getDecoder()
                .decode(text.substring(SHARE_PREFIX.length()));
            Set set = decode(new String(bytes, StandardCharsets.UTF_8));
            // Require canonical Base64 and lossless UTF-8.
            return text.equals(share(set)) ? set : null;
        } catch (IllegalArgumentException ignored) {
            return null;
        }
    }

    private void persist() {
        String[] recentLines = recent.stream()
            .map(block -> block.registry() + "\t" + block.metadata())
            .toArray(String[]::new);
        List<String> setLines = new ArrayList<>();
        for (Set set : sets) setLines.add(encode(set));
        setLines.addAll(unreadable);
        save.accept(recentLines, setLines.toArray(new String[0]));
    }

    /**
     * {@code weight⇥registry⇥metadata} per block, optional pattern field, then the name. The extra field
     * breaks the legacy triple count, so older readers preserve the line as unreadable.
     */
    static String encode(Set set) {
        StringBuilder line = new StringBuilder();
        for (Entry entry : set.entries) line.append(entry.weight)
            .append('\t')
            .append(entry.block.registry())
            .append('\t')
            .append(entry.block.metadata())
            .append('\t');
        Pattern pattern = set.pattern;
        if (pattern != null) line.append("p1:")
            .append(pattern.mode.name())
            .append(':')
            .append(pattern.seed)
            .append(':')
            .append(pattern.scale)
            .append(':')
            .append(pattern.spherical ? 1 : 0)
            .append(':')
            .append(pattern.dither)
            .append(pattern.mode == PatternMode.DAMP ? ":" + pattern.strength : "")
            .append('\t');
        return line.append(set.name)
            .toString();
    }

    static Set decode(String line) {
        String[] parts = line.split("\t", -1);
        int end = parts.length - 1;
        if (end < 3) return null;
        String name = parts[end];
        if (!validName(name)) return null;
        List<Entry> entries = new ArrayList<>();
        Pattern pattern = null;
        try {
            if (end % 3 == 1) {
                String[] options = parts[--end].split(":", -1);
                if (options.length < 6 || options.length != (options[1].equals("DAMP") ? 7 : 6)
                    || !options[0].equals("p1")
                    || !options[4].equals("0") && !options[4].equals("1")) return null;
                pattern = new Pattern(
                    PatternMode.valueOf(options[1]),
                    Long.parseLong(options[2]),
                    Integer.parseInt(options[3]),
                    options[4].equals("1"),
                    Integer.parseInt(options[5]),
                    options.length == 7 ? Integer.parseInt(options[6]) : OutputPattern.DEFAULT_DAMP_STRENGTH);
            }
            if (end % 3 != 0) return null;
            for (int i = 0; i < end; i += 3) {
                int weight = Integer.parseInt(parts[i]);
                int metadata = Integer.parseInt(parts[i + 2]);
                if (weight < 1 || weight > OutputPattern.MAX_WEIGHT || metadata < 0 || parts[i + 1].isEmpty()) {
                    return null;
                }
                entries.add(new Entry(new BlockVariant(parts[i + 1], metadata), weight));
            }
        } catch (IllegalArgumentException ignored) {
            return null;
        }
        return new Set(name, entries, pattern);
    }
}
