package com.worive.forma.client.ui.workspace;

import static com.worive.forma.client.ui.workspace.WorkspaceLayout.MIN_HEIGHT;
import static com.worive.forma.client.ui.workspace.WorkspaceLayout.MIN_WIDTH;
import static com.worive.forma.client.ui.workspace.WorkspaceLayout.clamp;

import java.util.EnumMap;
import java.util.Map;

import com.worive.forma.client.ui.core.Input;
import com.worive.forma.client.ui.core.Paint;
import com.worive.forma.client.ui.core.Rect;
import com.worive.forma.client.ui.core.Widget;
import com.worive.forma.client.ui.widget.Button;
import com.worive.forma.client.ui.widget.Icon;
import com.worive.forma.client.ui.widget.Theme;
import com.worive.forma.client.ui.workspace.WorkspaceLayout.Fit;
import com.worive.forma.client.ui.workspace.WorkspaceLayout.Resource;
import com.worive.forma.client.ui.workspace.WorkspaceLayout.Side;

/** Each frame is a root child so uncovered space stays available to the viewport and its controls. */
final class WorkspaceDocks {

    private static final int HEADER = 28, GRIP = 6;
    private final Map<Resource, Frame> frames = new EnumMap<>(Resource.class);
    private final MaterialShelf materials;
    private final MaskPanel mask;
    private final HistoryList history;
    private final ClipboardPanel clipboard;
    private Rect area = Rect.EMPTY;
    private Fit fit;
    private int minWorld;
    private Drop drop;
    WorkspaceLayout layout;

    WorkspaceDocks(Widget root, MaterialShelf materials, MaskPanel mask, HistoryList history, ClipboardPanel clipboard,
        WorkspaceLayout layout) {
        this.materials = materials;
        this.mask = mask;
        this.history = history;
        this.clipboard = clipboard;
        this.layout = layout;
        for (Resource key : Resource.values()) frames.put(key, root.add(new Frame(key)));
        frames.get(Resource.CLIPBOARD).body.add(clipboard);
    }

    boolean contains(int x, int y) {
        for (Frame frame : frames.values()) if (frame.visible && frame.bounds.contains(x, y)) return true;
        return false;
    }

    boolean shown(Resource key) {
        return frames.get(key).visible;
    }

    boolean waitingForSpace(Resource key) {
        return layout.visible.contains(key) && !shown(key);
    }

    boolean editingText() {
        return materials.editingText();
    }

    void scroll(Input input, int x, int y, int steps) {
        for (Frame frame : frames.values()) {
            if (!frame.visible || !frame.bounds.contains(x, y)) continue;
            int next = clamp(frame.scroll - 28 * steps, 0, frame.overflow);
            if (frame.key == Resource.MATERIALS && next != frame.scroll) frame.scroll = next;
            else if (!input.wheel(x, y, steps)) {
                if (frame.key == Resource.MATERIALS) materials.scroll(x, y, steps);
                else if (frame.key == Resource.HISTORY) history.wheel(x, y, steps);
                else frame.scroll = next;
            }
            return;
        }
    }

    Rect arrange(Rect area, int minWorld) {
        this.area = area;
        this.minWorld = minWorld;
        if (layout.visible.isEmpty() && (fit == null || fit.frames()
            .isEmpty())) return area;
        fit = layout.fit(area, minWorld);
        for (Frame frame : frames.values()) {
            frame.visible = fit.frames()
                .containsKey(frame.key);
            if (frame.visible) frame.place(
                fit.frames()
                    .get(frame.key));
        }
        return fit.world();
    }

    /** Move the live inspector widget between parents, preserving fields, keyboard focus and list selection. */
    void attach(Resource key, Widget child, Widget home, Runnable detach) {
        Frame frame = frames.get(key);
        if (frame.visible == frame.body.childrenView()
            .contains(child)) return;
        if (frame.visible) {
            detach.run();
            frame.body.add(child);
        } else {
            frame.body.release(child);
            home.add(child);
        }
    }

    private static final class Body extends Widget {

        private final Frame frame;

        Body(Frame frame) {
            this.frame = frame;
        }

        @Override
        protected int scrollForFocus(int delta) {
            int before = frame.scroll;
            frame.scroll = clamp(before + delta, 0, frame.overflow);
            return frame.scroll - before;
        }

        void release(Widget child) {
            remove(child);
        }
    }

    private final class Frame extends Widget {

        final Resource key;
        final Body body = add(new Body(this));
        final Widget title = add(new Title(this));
        final Button close;
        final Grip width = add(new Grip(this, true));
        final Grip height = add(new Grip(this, false));
        int scroll, overflow;

        Frame(Resource key) {
            this.key = key;
            close = add(new Button("", Icon.CLOSE, () -> layout.visible.remove(key)));
            close.quiet = true;
            close.help = "Hide " + key.title + " · Restore from View";
            visible = false;
        }

        void place(Rect box) {
            bounds = box;
            Side edge = fit.edges()
                .get(key);
            title.bounds = new Rect(box.x + GRIP, box.y, box.width - 40, HEADER);
            close.bounds = new Rect(box.right() - 32, box.y + 2, 24, 24);
            width.bounds = new Rect(edge == Side.RIGHT ? box.x : box.right() - GRIP, box.y, GRIP, box.height);
            height.visible = edge == Side.FLOAT || box.bottom() < area.bottom();
            height.bounds = new Rect(box.x, box.bottom() - GRIP, box.width, GRIP);
            body.bounds = new Rect(box.x + 8, box.y + HEADER, box.width - 16, box.height - HEADER - GRIP);
            int natural = switch (key) {
                case MATERIALS -> 104;
                case MASK -> mask.contentHeight();
                case CLIPBOARD -> ClipboardPanel.HEIGHT;
                case HISTORY -> HistoryList.ROW;
            };
            overflow = Math.max(0, natural - body.bounds.height);
            scroll = clamp(scroll, 0, overflow);
            Rect content = new Rect(
                body.bounds.x,
                body.bounds.y - scroll,
                body.bounds.width,
                body.bounds.height + overflow);
            switch (key) {
                case MATERIALS -> materials.layout(content);
                case MASK -> {
                    mask.visible = true;
                    mask.layout(content);
                }
                case CLIPBOARD -> clipboard.layout(content);
                case HISTORY -> history.bounds = content;
            }
        }

        @Override
        protected void draw(Paint paint, Input input) {
            Theme.surface(paint, bounds, 0, Theme.PANEL, Theme.LINE);
            if (overflow > 0) {
                int h = body.bounds.height;
                int thumb = Math.max(8, h * h / (h + overflow));
                int y = body.bounds.y + (h - thumb) * scroll / overflow;
                paint.fill(new Rect(bounds.right() - 7, y, 3, thumb), Theme.OUTLINE);
            }
        }
    }

    private record Drop(Side side, Resource before, Rect preview, String label) {}

    private Rect target(Side side) {
        int width = Math.min(98, area.width / 4);
        return new Rect(side == Side.LEFT ? area.x : area.right() - width, area.y, width, area.height);
    }

    private Drop destination(Frame source, int x, int y, int offsetX, int offsetY) {
        if (y < area.y || y >= area.bottom()) return null;
        Side side = x < target(Side.LEFT).right() ? Side.LEFT : x >= target(Side.RIGHT).x ? Side.RIGHT : Side.FLOAT;
        for (Resource key : layout.order) {
            Frame frame = frames.get(key);
            if (!frame.visible || frame == source
                || fit.edges()
                    .get(key) == Side.FLOAT)
                continue;
            Rect box = frame.bounds;
            if (!box.contains(x, y)) continue;
            side = fit.edges()
                .get(key);
            boolean above = y < box.y + box.height / 2;
            Resource before = above ? key : next(frame, source);
            Rect preview = new Rect(box.x, above ? box.y : box.y + box.height / 2, box.width, box.height / 2);
            return new Drop(side, before, preview, (above ? "Above " : "Below ") + key.title);
        }
        if (side != Side.FLOAT)
            return new Drop(side, null, target(side), side == Side.LEFT ? "Dock left" : "Dock right");
        Rect requested = new Rect(x - offsetX, y - offsetY, layout.floating.width, layout.floating.height);
        return new Drop(side, null, WorkspaceLayout.floatBounds(area, minWorld, requested), "Float");
    }

    private Resource next(Frame frame, Frame skip) {
        boolean found = false;
        for (Resource key : layout.order) {
            if (key == frame.key) found = true;
            else if (found && frames.get(key) != skip
                && fit.edges()
                    .get(key)
                    == fit.edges()
                        .get(frame.key))
                return key;
        }
        return null;
    }

    void drawTargets(Paint paint) {
        if (drop == null) return;
        highlight(paint, target(Side.LEFT), "Dock left", false);
        highlight(paint, target(Side.RIGHT), "Dock right", false);
        highlight(paint, drop.preview, drop.label, true);
    }

    private static void highlight(Paint paint, Rect box, String text, boolean selected) {
        Theme.surface(paint, box, 0, selected ? 0x663B78B1 : 0x55373E47, selected ? Theme.ACCENT : Theme.OUTLINE);
        Rect label = new Rect(box.x, box.y + box.height / 2 - 12, box.width, 24);
        paint.fill(label, Theme.CHROME);
        paint.label(text, label, selected ? Theme.ACCENT : Theme.TEXT, Paint.Face.SMALL, Paint.Align.CENTER);
    }

    private final class Title extends Widget {

        final Frame frame;
        int startX, startY;

        Title(Frame frame) {
            this.frame = frame;
        }

        @Override
        protected void draw(Paint paint, Input input) {
            int color = input.hovered(this) ? Theme.ACCENT : Theme.MUTED;
            for (int i = 0; i < 3; i++) paint.fill(new Rect(bounds.x + 4, bounds.y + 10 + i * 4, 9, 1), color);
            paint.label(
                frame.key.title,
                new Rect(bounds.x + 20, bounds.y, bounds.width - 20, HEADER),
                Theme.TEXT,
                Paint.Face.BODY,
                Paint.Align.LEFT);
        }

        @Override
        public String tooltip(int x, int y) {
            return "Drag to either side, above or below a panel, or into the world to float";
        }

        @Override
        protected boolean down(Input input, int x, int y, int button) {
            startX = x;
            startY = y;
            return button == 0;
        }

        @Override
        protected void move(Input input, int x, int y) {
            if (Math.abs(x - startX) + Math.abs(y - startY) < 4) drop = null;
            else drop = destination(frame, x, y, startX - frame.bounds.x, startY - frame.bounds.y);
        }

        @Override
        protected void up(Input input, int x, int y) {
            if (drop == null) return;
            layout.move(frame.key, drop.side, drop.before);
            if (drop.side == Side.FLOAT) layout.floating = drop.preview;
            drop = null;
        }

        @Override
        protected void cancelCapture() {
            drop = null;
        }
    }

    private final class Grip extends Widget {

        final Frame frame;
        final boolean horizontal;
        int origin;
        Rect start;
        Resource other;
        int pairHeight, maxWidth;

        Grip(Frame frame, boolean horizontal) {
            this.frame = frame;
            this.horizontal = horizontal;
        }

        @Override
        protected void draw(Paint paint, Input input) {
            int color = input.hovered(this) ? Theme.ACCENT : Theme.OUTLINE;
            paint.fill(
                horizontal ? new Rect(bounds.x + 2, bounds.y + bounds.height / 2 - 12, 2, 24)
                    : new Rect(bounds.x + bounds.width / 2 - 12, bounds.y + 2, 24, 2),
                color);
        }

        @Override
        public String tooltip(int x, int y) {
            return horizontal ? "Drag to resize width" : "Drag to resize height";
        }

        @Override
        protected boolean down(Input input, int x, int y, int button) {
            if (button != 0) return false;
            origin = horizontal ? x : y;
            start = frame.bounds;
            maxWidth = start.width + fit.world().width - minWorld;
            if (fit.edges()
                .containsValue(Side.FLOAT)) maxWidth -= MIN_WIDTH;
            other = next(frame, null);
            if (other != null) pairHeight = start.height + frames.get(other).bounds.height;
            return true;
        }

        @Override
        protected void move(Input input, int x, int y) {
            Side side = fit.edges()
                .get(frame.key);
            if (side == Side.FLOAT) {
                int w = horizontal ? clamp(
                    start.width + x - origin,
                    MIN_WIDTH,
                    fit.world()
                        .right() - start.x)
                    : start.width;
                int h = horizontal ? start.height
                    : clamp(start.height + y - origin, MIN_HEIGHT, area.bottom() - start.y);
                layout.floating = new Rect(start.x, start.y, w, h);
            } else if (horizontal) {
                if (side == Side.LEFT) layout.left = clamp(start.width + x - origin, MIN_WIDTH, maxWidth);
                else layout.right = clamp(start.width + origin - x, MIN_WIDTH, maxWidth);
            } else if (other != null && pairHeight > 2 * MIN_HEIGHT) {
                int h = clamp(start.height + y - origin, MIN_HEIGHT + 1, pairHeight - MIN_HEIGHT - 1);
                for (Resource key : layout.order) {
                    if (fit.edges()
                        .get(key) != side) continue;
                    int size = key == frame.key ? h : key == other ? pairHeight - h : frames.get(key).bounds.height;
                    layout.weights.put(key, Math.max(1, size - MIN_HEIGHT));
                }
            }
        }
    }
}
