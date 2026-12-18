package com.worive.forma.client.editor;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

import com.worive.forma.common.api.BuildRequest.Recolor;
import com.worive.forma.common.api.EditCodec;
import com.worive.forma.common.core.BlockPos;
import com.worive.forma.common.core.BlockVariant;
import com.worive.forma.common.core.Cuboid;
import com.worive.forma.common.core.Selection;
import com.worive.forma.common.core.SelectionShapes;

/** A draft owns its source positions. Changing the output never changes membership. */
public final class RecolorSession {

    public static final class Band {

        public final BlockVariant source;
        public final List<BlockPos> cells = new ArrayList<>();
        public BlockVariant target;

        Band(BlockVariant source) {
            this.source = target = source;
        }
    }

    public static final class Role {

        public String name;
        public final List<Band> bands = new ArrayList<>();
        public boolean locked, excluded;
        private GroupPattern pattern, paused;
        private int focused = -1;

        public GroupPattern pattern() {
            return pattern;
        }

        public int focused() {
            return focused;
        }

        public int size() {
            return pattern == null ? bands.size()
                : pattern.stops()
                    .size();
        }

        public BlockVariant material(int index) {
            return pattern == null ? bands.get(index).target
                : pattern.stops()
                    .get(index)
                    .block();
        }

        public BlockVariant source() {
            return bands.get(pattern == null ? Math.max(0, focused) : 0).source;
        }

        void pattern(GroupPattern next) {
            paused = null;
            pattern = next;
            focused = next == null ? -1 : 0;
        }

        /** Partition only for a preview or an edit. Keep the original cells intact while tweaking the recipe. */
        private List<Band> distribute(GroupPattern recipe) {
            var sample = recipe.sampler(this);
            List<Band> result = new ArrayList<>();
            for (Band band : bands) {
                Map<BlockVariant, Band> byOutput = new LinkedHashMap<>();
                for (BlockPos pos : band.cells) {
                    BlockVariant block = recipe.stops()
                        .get(sample.applyAsInt(pos))
                        .block();
                    Band part = byOutput.get(block);
                    if (part == null) {
                        part = new Band(band.source);
                        part.target = block;
                        byOutput.put(block, part);
                    }
                    part.cells.add(pos);
                }
                result.addAll(byOutput.values());
            }
            return result;
        }

        private void freeze() {
            if (pattern != null) {
                List<Band> current = distribute(pattern);
                bands.clear();
                bands.addAll(current);
            }
            pattern(null);
        }

        private Role(String name) {
            this.name = name;
        }

        Role(String name, Band band) {
            this(name);
            bands.add(band);
        }

        public int count() {
            int count = 0;
            for (Band band : bands) count += band.cells.size();
            return count;
        }

        public BlockVariant output() {
            return material(Math.max(0, focused));
        }
    }

    public enum Task {
        SPLIT,
        ISOLATE,
        REFERENCE
    }

    public RecolorLibrary library = new RecolorLibrary(new String[0], lines -> {});
    private RecolorSession reference;

    public RecolorSession reference() {
        return reference;
    }

    private Task task;
    private Runnable restoreSelection;
    private Area area;
    private long areaRevision = -1;
    private Selection areaSelection;
    private int inside;
    private Recolor areaPreview;
    private Role areaHighlight, retained, separated;
    private List<Cuboid> building = List.of();

    public Task task() {
        return task;
    }

    private final Set<BlockPos> multipart = new HashSet<>();
    private final Map<BlockVariant, Band> scanning = new LinkedHashMap<>();
    private final List<Role> roles = new ArrayList<>();
    private final List<Role> groups = java.util.Collections.unmodifiableList(roles);
    private long version, selectionVersion;
    private Iterator<Cuboid> boxes;
    private Iterator<BlockPos> cells;
    private long revision = -1;
    private int visited, collected;
    private String problem = "";
    private Role active;
    public Role highlight;

    // Presets are transferable, but returning from an audition must restore the exact bands, including
    // repeated names and gradients. Keep only the most recent unsaved draft for this selection.
    private record Assignment(List<BlockVariant> outputs, GroupPattern pattern, GroupPattern paused, int focus) {}

    private static Assignment assignment(Role role) {
        List<BlockVariant> outputs = new ArrayList<>(role.bands.size());
        for (Band band : role.bands) outputs.add(band.target);
        return new Assignment(outputs, role.pattern, role.paused, role.focused);
    }

    private static void assign(Role role, Assignment saved) {
        role.pattern = saved.pattern;
        role.paused = saved.paused;
        role.focused = saved.focus;
        for (int i = 0; i < role.bands.size(); i++) role.bands.get(i).target = saved.outputs.get(i);
    }

    // Membership lists are immutable once scanned or partitioned. History shares those cells,
    // retaining only the group composition and material choices for each edit.
    private record Group(Role role, String name, boolean locked, boolean excluded, List<Band> bands,
        Assignment colors) {

        Group(Role role) {
            this(role, role.name, role.locked, role.excluded, List.copyOf(role.bands), assignment(role));
        }

        void restore() {
            role.name = name;
            role.locked = locked;
            role.excluded = excluded;
            role.bands.clear();
            role.bands.addAll(bands);
            assign(role, colors);
        }
    }

    private record Draft(List<Group> groups, Role active, RecolorLibrary.Palette palette) {}

    private static final class History {

        private static final int LIMIT = 32;
        final ArrayDeque<Draft> previous = new ArrayDeque<>(), next = new ArrayDeque<>();
        Draft current;

        void record(Draft edit) {
            if (current != null) {
                if (current.groups.equals(edit.groups)) return;
                previous.addLast(current);
                if (previous.size() > LIMIT) previous.removeFirst();
                next.clear();
            }
            current = edit;
        }
    }

    private record Region(BlockPos min, BlockPos max) {}

    private record Parked(List<Region> area, Map<BlockVariant, Band> sources, Set<BlockPos> parts, History edits,
        boolean manual) {}

    private History history = new History();
    private List<Region> scannedArea = List.of();
    private Map<BlockVariant, Band> sources = Map.of();
    private Parked parked;

    private Draft snapshot() {
        List<Group> saved = new ArrayList<>(roles.size());
        for (Role role : roles) saved.add(new Group(role));
        return new Draft(saved, active, currentPalette);
    }

    public boolean canUndoColor() {
        return task == null && !history.previous.isEmpty();
    }

    public boolean canRedoColor() {
        return task == null && !history.next.isEmpty();
    }

    public void navigateColor(boolean undo) {
        if (undo ? !canUndoColor() : !canRedoColor()) return;
        (undo ? history.next : history.previous).addLast(snapshot());
        history.current = (undo ? history.previous : history.next).removeLast();
        restoreColors(history.current);
    }

    private void restoreColors(Draft saved) {
        discardDraft();
        roles.clear();
        for (Group group : saved.groups) {
            group.restore();
            roles.add(group.role);
        }
        select(saved.active);
        history.current = saved;
        highlight = null;
        refreshPreview();
        currentPalette = saved.palette;
    }

    private void parkColors(boolean manual) {
        if (history.previous.isEmpty() && history.next.isEmpty()) return;
        history.current = snapshot();
        parked = new Parked(scannedArea, sources, Set.copyOf(multipart), history, manual);
    }

    private boolean sameSource(BlockVariant source) {
        Band old = parked.sources.get(source);
        Band now = sources.get(source);
        if (old == null || now == null || !old.cells.equals(now.cells)) return false;
        if (parked.parts.isEmpty() && multipart.isEmpty()) return true;
        for (BlockPos pos : now.cells) if (parked.parts.contains(pos) != multipart.contains(pos)) return false;
        return true;
    }

    private void resumeColors() {
        if (!canRestoreColors() || parked.manual
            || !parked.parts.equals(multipart)
            || sources.size() != parked.sources.size()) return;
        for (BlockVariant source : sources.keySet()) if (!sameSource(source)) return;
        history = parked.edits;
        parked = null;
        restoreColors(history.current);
    }

    public boolean canRestoreColors() {
        return parked != null && active != null
            && task == null
            && history.previous.isEmpty()
            && scannedArea.equals(parked.area);
    }

    /** After a world change, only reuse materials whose source cells still match the old scan. */
    public boolean restoreMatchingColors() {
        if (!canRestoreColors()) return false;
        Set<BlockVariant> matching = new HashSet<>();
        for (BlockVariant source : sources.keySet()) if (sameSource(source)) matching.add(source);
        // Keep split and merged groups together. A partially matching group cannot safely replace a new one.
        boolean removed;
        do {
            removed = false;
            for (Group group : parked.edits.current.groups) {
                if (group.bands.stream()
                    .anyMatch(b -> !matching.contains(b.source)))
                    for (Band band : group.bands) removed |= matching.remove(band.source);
            }
        } while (removed);
        Draft saved = parked.edits.current;
        parked = null;
        if (matching.isEmpty()) return false;
        roles.removeIf(role -> matching.contains(role.source()));
        for (Group group : saved.groups) if (matching.contains(group.bands.get(0).source)) {
            group.restore();
            roles.add(group.role);
        }
        select(roles.contains(saved.active) ? saved.active : roles.get(0));
        discardDraft();
        invalidate();
        return true;
    }

    private final Map<Role, Assignment> scratch = new LinkedHashMap<>();
    private boolean auditioning;
    private RecolorLibrary.Palette currentPalette, scratchPalette;

    public boolean hasDraft() {
        return !scratch.isEmpty();
    }

    public int audition(RecolorLibrary.Palette palette, Function<BlockVariant, Material> materials) {
        if (!auditioning) {
            scratchPalette = currentPalette;
            scratch.clear();
            for (Role role : roles) scratch.put(role, assignment(role));
        }
        int skipped = RecolorLibrary.apply(palette, this, materials);
        saved(palette);
        auditioning = true;
        return skipped;
    }

    public void restoreDraft() {
        if (!hasDraft()) return;
        scratch.forEach((role, saved) -> {
            if (role.locked || role.excluded) return;
            assign(role, saved);
        });
        invalidate();
        saved(scratchPalette);
        discardDraft();
    }

    public void deletePalette(RecolorLibrary.Palette palette) {
        library.delete(palette);
        if (currentPalette == palette) currentPalette = null;
        if (scratchPalette == palette) scratchPalette = null;
    }

    public RecolorLibrary.Palette currentPalette() {
        return currentPalette;
    }

    public void saved(RecolorLibrary.Palette palette) {
        currentPalette = palette;
        if (history.current != null) history.current = new Draft(history.current.groups, active, palette);
    }

    private void discardDraft() {
        auditioning = false;
        scratch.clear();
        scratchPalette = null;
    }

    void replaceBands() {
        discardDraft();
        invalidate();
    }

    /** Hover and keyboard candidates are never submitted by the Apply shortcut. */
    public boolean browsing;
    private boolean appending;

    public boolean appending() {
        return appending;
    }

    public void appendMode(boolean enabled) {
        if (enabled == appending) return;
        appending = enabled;
        preview = null;
        hovered = null;
    }

    private GroupPattern extended(BlockVariant block) {
        GroupPattern base = active.pattern == null ? GroupPattern.from(active, GroupPattern.Direction.MIX)
            : active.pattern;
        return base.append(block);
    }

    public void append(BlockVariant block) {
        if (active == null || active.locked || active.excluded) return;
        GroupPattern next = extended(block);
        boolean repeat = appending;
        pattern(
            next,
            next.stops()
                .size() - 1);
        appending = repeat;
    }

    private Recolor cached, hovered;
    private Function<BlockVariant, Material> resolve;
    private Iterable<Material> catalog;

    public void materials(Function<BlockVariant, Material> resolve, Iterable<Material> catalog) {
        this.resolve = resolve;
        this.catalog = catalog;
    }

    public int total() {
        return collected;
    }

    /** Preserve each shape when one material is chosen for a mixed role. */
    private Function<Band, BlockVariant> mapping(BlockVariant output) {
        if (active.focused >= 0) {
            Band chosenBand = active.bands.get(active.focused);
            return band -> band == chosenBand ? output : band.target;
        }
        if (active.bands.size() < 2 || resolve == null) return band -> output;
        Material chosen = resolve.apply(output);
        if (chosen == null || chosen.sample == null) return band -> output;
        PaletteGenerator generator = new PaletteGenerator(catalog, resolve);
        return band -> {
            Material source = resolve.apply(band.source);
            if (source == null || source.sample == null
                || source.sample.shape()
                    .equals(chosen.sample.shape()))
                return output;
            BlockVariant match = generator.nearest(source.sample, chosen.sample.lab());
            return match == null ? band.source : match;
        };
    }

    private Material preview;
    private boolean dirty = true;

    public List<Role> roles() {
        return groups;
    }

    public Role active() {
        return active;
    }

    public String status() {
        return problem;
    }

    private int quietTicks, waitLimit;

    /** Integrated edits can finish before the client receives chunk and multipart descriptions. */
    public void refreshAfterEdit() {
        refreshAfterWorldChange();
    }

    boolean awaitingUndo() {
        return parked != null && !parked.manual
            && history.previous.isEmpty()
            && history.next.isEmpty()
            && !browsing
            && !limiting()
            && task == null;
    }

    public void rescan() {
        parkColors(true);
        clearScan();
    }

    public void refreshAfterWorldChange() {
        parkColors(false);
        clearScan();
        waitForWorld();
    }

    private void waitForWorld() {
        problem = "Waiting for updated blocks";
        quietTicks = 4;
        waitLimit = 20;
    }

    /** Coalesce bursts of chunk packets without blocking forever in an active world. */
    public void chunkUpdated() {
        if (waitLimit > 0) quietTicks = 4;
    }

    public void clear() {
        parked = null;
        clearScan();
    }

    private void clearScan() {
        history = new History();
        sources = Map.of();
        scannedArea = List.of();
        quietTicks = waitLimit = 0;
        task = null;
        reference = null;
        releaseSelection();
        revision = -1;
        boxes = null;
        cells = null;
        active = highlight = null;
        browsing = false;
        discardDraft();
        scanning.clear();
        multipart.clear();
        roles.clear();
        visited = collected = 0;
        problem = "";
        invalidate();
    }

    public void tick(Selection selection, Function<BlockPos, BlockVariant> read, Function<BlockVariant, String> name) {
        tick(selection, read, name, p -> null);
    }

    /** One sample per distinct material at a position, even when several strips use that same material. */
    public void tick(Selection selection, Function<BlockPos, BlockVariant> read, Function<BlockVariant, String> name,
        Function<BlockPos, Set<BlockVariant>> partsAt) {
        if (task != null) return;
        if (waitLimit > 0 && --waitLimit > 0 && --quietTicks > 0) return;
        if (revision != selection.revision()) {
            parkColors(false);
            clearScan();
            revision = selection.revision();
            if (selection.count() == 0) {
                problem = "Select a building first";
                return;
            }
            if (selection.count() > 1_048_576) {
                problem = "Select at most 1,048,576 cells";
                return;
            }
            List<Cuboid> region = selection.disjointSnapshot();
            scannedArea = region.stream()
                .map(box -> new Region(box.min, box.max))
                .toList();
            boxes = region.iterator();
        }
        if (boxes == null) return;
        for (int i = 0; i < 8192; i++) {
            if (cells == null || !cells.hasNext()) {
                if (!boxes.hasNext()) {
                    for (Band band : scanning.values()) roles.add(new Role(name.apply(band.source), band));
                    roles.sort(
                        Comparator.comparingInt(Role::count)
                            .reversed());
                    active = roles.isEmpty() ? null : roles.get(0);
                    sources = new LinkedHashMap<>(scanning);
                    finish(active == null ? "No editable blocks" : "");
                    resumeColors();
                    return;
                }
                cells = boxes.next()
                    .iterator();
            }
            BlockPos pos = cells.next();
            BlockVariant block = read.apply(pos);
            visited++;
            if (block == null) {
                finish("Unloaded blocks · rescan when loaded");
                return;
            }
            if (block.registry()
                .equals("minecraft:air")) continue;
            Set<BlockVariant> parts = partsAt.apply(pos);
            collected += parts == null ? 1 : parts.size();
            if (collected > EditCodec.MAX_ITEMS) {
                finish("Select at most 262,144 non-air blocks");
                return;
            }
            if (parts == null) scanning.computeIfAbsent(block, Band::new).cells.add(pos);
            else {
                multipart.add(pos);
                for (BlockVariant part : parts) scanning.computeIfAbsent(part, Band::new).cells.add(pos);
            }
        }
        problem = "Scanning " + visited + " / " + selection.count();
    }

    private void finish(String message) {
        boxes = null;
        cells = null;
        scanning.clear();
        problem = message;
        invalidate();
    }

    /** An explicit pick should reveal even an already selected group scrolled out of view. */
    public long selectionVersion() {
        return selectionVersion;
    }

    public void select(Role role) {
        selectionVersion++;
        if (active == role) return;
        active = role;
        if (history.current != null && history.current.groups.stream()
            .anyMatch(group -> group.role == role))
            history.current = new Draft(history.current.groups, role, currentPalette);
        appending = false;
        highlight = null;
        preview = null;
        hovered = null;
    }

    public void pick(BlockPos pos) {
        Role first = null;
        boolean next = false;
        for (Role role : roles) for (Band band : role.bands) if (band.cells.contains(pos)) {
            if (next) {
                select(role);
                return;
            }
            if (first == null) first = role;
            next = role == active;
            break;
        }
        if (first != null) select(first);
    }

    public void focusMaterial(int index) {
        if (active == null || index >= active.size() || index < (active.pattern == null ? -1 : 0)) return;
        appending = false;
        active.focused = index;
        preview = null;
        hovered = null;
    }

    public void useMapped() {
        if (active == null || active.pattern == null || active.locked || active.excluded) return;
        GroupPattern saved = active.pattern;
        pattern(null, 0);
        active.paused = saved;
        history.current = snapshot();
    }

    public GroupPattern lastPattern() {
        return active.pattern == null ? active.paused : active.pattern;
    }

    public void pattern(GroupPattern next, int focus) {
        if (active == null || active.locked || active.excluded) return;
        active.pattern(next);
        focusMaterial(focus);
        invalidate();
    }

    public void set(BlockVariant block) {
        if (active == null || active.locked || active.excluded) return;
        if (active.pattern != null) {
            pattern(active.pattern.replace(active.focused, block), active.focused);
            return;
        }
        var targets = mapping(block);
        for (Band band : active.bands) band.target = targets.apply(band);
        invalidate();
    }

    /** Locking changes editability, so keep the palette cursor and the pre-audition assignments. */
    public void toggleLock() {
        if (active == null || task != null) return;
        active.locked = !active.locked;
        refreshPreview();
        history.record(snapshot());
    }

    public void reset() {
        resetOutputs();
        invalidate();
    }

    void resetOutputs() {
        for (Role role : roles) if (!role.locked) {
            role.pattern(null);
            for (Band band : role.bands) band.target = band.source;
        }
    }

    public List<Cuboid> region() {
        List<BlockPos> cells = new ArrayList<>();
        for (Band band : active.bands) cells.addAll(band.cells);
        return SelectionShapes.merge(new ArrayList<>(new java.util.LinkedHashSet<>(cells)));
    }

    /** The normal selection tools can draw the cut or sample without replacing the draft. */
    public void begin(Task next, Selection selection) {
        if (active == null || task != null || selection.revision() != revision) return;
        task = next;
        if (next == Task.REFERENCE) reference = new RecolorSession();
        if (task == Task.SPLIT) {
            building = selection.disjointSnapshot();
            area = Area.ONLY_INSIDE;
        }
        restoreSelection = selection.beginTemporary();
        highlight = null;
        if (task == Task.ISOLATE) selection.commit(region(), false);
    }

    private void releaseSelection() {
        if (restoreSelection != null) restoreSelection.run();
        restoreSelection = null;
        building = List.of();
        areaSelection = null;
        areaRevision = -1;
        areaHighlight = retained = separated = null;
        areaPreview = null;
        inside = 0;
    }

    public void restore(Selection selection) {
        if (task == null) return;
        releaseSelection();
        revision = selection.revision();
        task = null;
        reference = null;
    }

    public boolean limiting() {
        return task == Task.SPLIT;
    }

    public List<Cuboid> building() {
        return building;
    }

    public enum Area {
        SPLIT,
        ONLY_INSIDE,
        PROTECT_INSIDE
    }

    public Area area() {
        return area;
    }

    public void area(Area next) {
        if (area == next) return;
        area = next;
        areaRevision = -1;
    }

    public int inside(Selection selection) {
        areaPreview(selection);
        return inside;
    }

    public Role areaHighlight() {
        return areaHighlight;
    }

    /** Preview only. The draft stays intact and cannot be submitted while the selection tools own the area. */
    public Recolor areaPreview(Selection selection) {
        if (!limiting()) return null;
        if (selection == areaSelection && selection.revision() == areaRevision) return areaPreview;
        areaSelection = selection;
        areaRevision = selection.revision();
        partition(selection);
        Role editable = retained == null ? active : area == Area.SPLIT ? separated : retained;
        // Splitting keeps the current colors. Mark the new group, or the editable part of an unmapped group.
        boolean original = active.pattern == null && active.bands.stream()
            .allMatch(b -> b.source.equals(b.target));
        areaHighlight = area == Area.SPLIT || original ? editable : null;
        return areaPreview = buildRequest(null, area == Area.SPLIT ? active : editable);
    }

    /** Partition once per selection change. Confirmation adopts exactly the bands used for the preview. */
    private void partition(Selection selection) {
        inside = 0;
        retained = separated = null;
        if (selection.count() == 0) return;
        boolean split = area == Area.SPLIT;
        Role keep = new Role(active.name);
        Role part = new Role(active.name + (split ? " 2" : " · Protected"));
        part.excluded = !split;
        // A split freezes the old distribution. A limited gradient resamples over the remaining extent.
        if (!split) keep.pattern = active.pattern;
        List<Band> source = split && active.pattern != null ? active.distribute(active.pattern) : active.bands;
        for (Band band : source) {
            Band kept = new Band(band.source);
            kept.target = band.target;
            Band cut = new Band(band.source);
            if (split) cut.target = band.target;
            for (BlockPos p : band.cells) {
                boolean selected = selection.allows(p.x, p.y, p.z);
                if (selected) inside++;
                boolean move = area == Area.ONLY_INSIDE ? !selected : selected;
                (move ? cut : kept).cells.add(p);
            }
            if (!kept.cells.isEmpty()) keep.bands.add(kept);
            if (!cut.cells.isEmpty()) part.bands.add(cut);
        }
        if (keep.bands.isEmpty() || part.bands.isEmpty()) return;
        retained = keep;
        separated = part;
    }

    public boolean split(Selection selection) {
        return split(selection, Area.SPLIT);
    }

    /** Limit only the active group's materials, including those sharing a cell with another group. */
    public boolean split(Selection selection, Area mode) {
        if (!limiting() || active.locked || active.excluded) return false;
        area(mode);
        areaPreview(selection);
        if (retained == null) return false;
        discardDraft();
        active.bands.clear();
        active.bands.addAll(retained.bands);
        if (mode == Area.SPLIT) active.pattern(null);
        else if (active.pattern == null) active.focused = -1;
        roles.add(roles.indexOf(active) + 1, separated);
        select(mode == Area.SPLIT ? separated : active);
        restore(selection);
        invalidate();
        return true;
    }

    public boolean merge(Role other) {
        if (!mergeBands(other)) return false;
        invalidate();
        return true;
    }

    private boolean mergeBands(Role other) {
        if (other == null || active == null
            || other == active
            || active.locked
            || other.locked
            || other.excluded
            || active.excluded
            || !roles.remove(other)) return false;
        discardDraft();
        active.freeze();
        other.freeze();
        active.bands.addAll(other.bands);
        return true;
    }

    public int group(Function<BlockVariant, Material> resolve, double tolerance) {
        if (active == null) return 0;
        Material first = resolve.apply(active.bands.get(0).source);
        if (first == null) return 0;
        int merged = 0;
        for (Role role : new ArrayList<>(roles)) {
            Material m = resolve.apply(role.bands.get(0).source);
            if (m == null) continue;
            boolean matches = tolerance == 0 ? family(m).equals(family(first))
                : m.sample != null && first.sample != null
                    && ColorMath.distance(m.sample.lab(), first.sample.lab()) <= tolerance * tolerance;
            if (matches && mergeBands(role)) merged++;
        }
        if (merged > 0) invalidate();
        return merged;
    }

    private static String family(Material material) {
        String name = material.name.toLowerCase(java.util.Locale.ROOT)
            .replaceAll("\\b(wooden|wood|planks|stairs|slab|slabs|fence|gate|wall)\\b", "")
            .trim()
            .replaceAll(" +", " ");
        return name.isEmpty() ? material.registry : name;
    }

    /** Changes to searchable assignments and group membership, independent of hover and focus. */
    public long version() {
        return version;
    }

    public void invalidate() {
        currentPalette = null;
        auditioning = false;
        refreshPreview();
        if (active != null) history.record(snapshot());
    }

    private void refreshPreview() {
        version++;
        appending = false;
        dirty = true;
        preview = null;
        cached = hovered = null;
    }

    public Recolor request(Selection selection, Material candidate) {
        if (task != null || revision != selection.revision() || active == null) return null;
        if (!dirty && candidate == null) return cached;
        if (candidate != null && candidate == preview) return hovered;
        Recolor request = buildRequest(candidate, active);
        if (candidate != null) {
            preview = candidate;
            return hovered = request;
        }
        dirty = false;
        return cached = request;
    }

    private Recolor buildRequest(Material candidate, Role editable) {
        List<Recolor.Row> rows = new ArrayList<>();
        for (Role group : roles) {
            Role role = group == active ? editable : group;
            if (role.excluded) continue;
            boolean trying = candidate != null && role == active && !role.locked;
            GroupPattern recipe = role.pattern;
            if (trying && appending) recipe = extended(candidate.block());
            else if (trying && recipe != null) recipe = recipe.replace(role.focused, candidate.block());
            var targets = trying && recipe == null ? mapping(candidate.block()) : null;
            for (Band band : recipe == null ? role.bands : role.distribute(recipe)) {
                BlockVariant output = targets == null ? band.target : targets.apply(band);
                if (band.source.equals(output)) continue;
                if (multipart.isEmpty()) rows.add(new Recolor.Row(band.source, output, band.cells));
                else {
                    List<BlockPos> blocks = new ArrayList<>(), parts = new ArrayList<>();
                    for (BlockPos pos : band.cells) (multipart.contains(pos) ? parts : blocks).add(pos);
                    if (!blocks.isEmpty()) rows.add(new Recolor.Row(band.source, output, blocks));
                    if (!parts.isEmpty()) rows.add(new Recolor.Row(band.source, output, parts, true));
                }
            }
        }
        return rows.isEmpty() ? null : new Recolor(rows);
    }
}
