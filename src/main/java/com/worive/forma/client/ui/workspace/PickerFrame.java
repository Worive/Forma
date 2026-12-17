package com.worive.forma.client.ui.workspace;

import com.worive.forma.client.ui.core.Input;
import com.worive.forma.client.ui.core.Paint;
import com.worive.forma.client.ui.core.Rect;
import com.worive.forma.client.ui.core.Widget;
import com.worive.forma.client.ui.widget.Theme;

/** Keep the floating picker and the world-preview picker independently positioned within this workspace. */
final class PickerFrame {

    private static final int EDGE = 8;
    private final Handle title, left, right, top, bottom;
    private WorkspaceLayout layout;
    private boolean browsing;

    PickerFrame(Widget popup) {
        title = popup.add(new Handle(0, 0));
        left = popup.add(new Handle(-1, 0));
        right = popup.add(new Handle(1, 0));
        top = popup.add(new Handle(0, -1));
        bottom = popup.add(new Handle(0, 1));
    }

    Rect layout(WorkspaceLayout layout, Rect screen, Rect initial, boolean browsing) {
        this.layout = layout;
        this.browsing = browsing;
        Rect saved = browsing ? layout.previewPicker : layout.picker;
        Rect r = saved == null ? initial : fit(screen, saved);
        left.bounds = new Rect(r.x, r.y, EDGE, r.height);
        right.bounds = new Rect(r.right() - EDGE, r.y, EDGE, r.height);
        top.bounds = new Rect(r.x, r.y, r.width, EDGE);
        bottom.bounds = new Rect(r.x, r.bottom() - EDGE, r.width, EDGE);
        return r;
    }

    void title(Rect area) {
        title.bounds = area;
    }

    private static Rect fit(Rect screen, Rect r) {
        int w = Math.min(screen.width, r.width);
        int h = Math.min(screen.height, r.height);
        return new Rect(
            WorkspaceLayout.clamp(r.x, screen.x, screen.right() - w),
            WorkspaceLayout.clamp(r.y, screen.y, screen.bottom() - h),
            w,
            h);
    }

    private final class Handle extends Widget {

        private final int horizontal, vertical;
        private int dx, dy, startX, startY;
        private Rect start;
        private boolean moved;

        Handle(int horizontal, int vertical) {
            this.horizontal = horizontal;
            this.vertical = vertical;
        }

        @Override
        public String tooltip(int x, int y) {
            return this == title ? "Drag to move · Drag edges or corners to resize" : "Drag to resize";
        }

        @Override
        protected void draw(Paint paint, Input input) {
            int color = input.hovered(this) ? Theme.ACCENT : Theme.MUTED;
            if (this == title) {
                int center = bounds.y + bounds.height / 2;
                for (int y = center - 5; y <= center + 3; y += 4) {
                    paint.fill(new Rect(bounds.x + 1, y, 2, 2), color);
                    paint.fill(new Rect(bounds.x + 5, y, 2, 2), color);
                }
            } else if (this == bottom) {
                for (int i = 0; i < 3; i++)
                    paint.fill(new Rect(bounds.right() - 10 + i * 3, bounds.bottom() - 3 - i * 2, 2, 2), color);
            } else if (input.hovered(this)) {
                paint.fill(new Rect(bounds.x + 3, bounds.y + 3, bounds.width - 6, bounds.height - 6), color);
            }
        }

        @Override
        protected boolean down(Input input, int x, int y, int button) {
            if (button != 0) return false;
            moved = false;
            start = input.clickable().bounds;
            startX = x;
            startY = y;
            dx = horizontal;
            dy = vertical;
            if (this != title) {
                if (dx == 0) dx = x < start.x + 16 ? -1 : x >= start.right() - 16 ? 1 : 0;
                if (dy == 0) dy = y < start.y + 16 ? -1 : y >= start.bottom() - 16 ? 1 : 0;
            }
            return true;
        }

        @Override
        protected void move(Input input, int x, int y) {
            Rect screen = input.screen();
            int mx = x - startX, my = y - startY;
            if (!moved && mx == 0 && my == 0) return;
            moved = true;
            Rect next;
            if (this == title) {
                next = fit(screen, new Rect(start.x + mx, start.y + my, start.width, start.height));
            } else {
                int minW = Math.min(306, start.width), minH = Math.min(350, start.height);
                int l = dx < 0 ? WorkspaceLayout.clamp(start.x + mx, screen.x, start.right() - minW) : start.x;
                int t = dy < 0 ? WorkspaceLayout.clamp(start.y + my, screen.y, start.bottom() - minH) : start.y;
                int r = dx > 0 ? WorkspaceLayout.clamp(start.right() + mx, l + minW, screen.right()) : start.right();
                int b = dy > 0 ? WorkspaceLayout.clamp(start.bottom() + my, t + minH, screen.bottom()) : start.bottom();
                next = new Rect(l, t, r - l, b - t);
            }
            if (browsing) layout.previewPicker = next;
            else layout.picker = next;
        }
    }
}
