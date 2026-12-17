package com.worive.forma.client.ui.workspace;

import java.util.ArrayList;
import java.util.List;

import com.worive.forma.client.ui.core.Input;
import com.worive.forma.client.ui.core.Paint;
import com.worive.forma.client.ui.core.Paint.Align;
import com.worive.forma.client.ui.core.Paint.Face;
import com.worive.forma.client.ui.core.Rect;
import com.worive.forma.client.ui.core.Widget;
import com.worive.forma.client.ui.widget.Button;
import com.worive.forma.client.ui.widget.Icon;
import com.worive.forma.client.ui.widget.Theme;

/**
 * Bottom-right notification stack. Success and info fade after a few seconds; warnings and errors wait to be closed.
 */
final class Toasts extends Widget {

    enum Kind {

        SUCCESS(Theme.READY, Icon.CHECK, 4000),
        INFO(Theme.ACCENT, Icon.CLIPBOARD, 4000),
        WARNING(Theme.PREVIEW, Icon.BLOCKED, 0),
        ERROR(Theme.INVALID, Icon.BLOCKED, 0);

        final int color;
        final Icon icon;
        final long lifetime;

        Kind(int color, Icon icon, long lifetime) {
            this.color = color;
            this.icon = icon;
            this.lifetime = lifetime;
        }
    }

    static final int WIDTH = 320;
    static final int MAX = 3;
    private static final int HEIGHT = 36;
    private static final int LINE = 14;
    private static final int MAX_LINES = 4;
    private static final int GAP = 6;

    private final class Toast {

        final Kind kind;
        final String text;
        Button action;
        final Button close;
        long remaining;
        long age;
        Rect bounds = Rect.EMPTY;
        List<String> lines = List.of();

        Toast(Kind kind, String text, String actionLabel, Runnable run) {
            this.kind = kind;
            this.text = text;
            remaining = kind.lifetime;
            close = add(new Button("", Icon.CLOSE, () -> dismiss(this)));
            close.quiet = true;
            close.help = "Dismiss";
            action = actionLabel == null ? null : add(new Button(actionLabel, null, () -> {
                run.run();
                dismiss(this);
            }));
            if (action != null) {
                action.primary = true;
                action.centerLabel = true;
            }
        }

        int actionWidth() {
            return action == null ? 0 : actionLabelWidth(action.label.get());
        }
    }

    private final List<Toast> toasts = new ArrayList<>();
    private Toast result;
    private Toast draft;
    boolean reducedMotion;
    private int right;
    private int bottom;
    private long last = System.currentTimeMillis();

    private static int actionLabelWidth(String label) {
        return Math.max(56, 22 + label.length() * 9);
    }

    void draft(String text, Runnable resume) {
        dismissDraft();
        push(Kind.INFO, text, "Resume", resume);
        draft = toasts.get(toasts.size() - 1);
    }

    void dismissDraft() {
        if (draft != null) dismiss(draft);
    }

    void push(Kind kind, String text, String actionLabel, Runnable run) {
        if (text.isEmpty()) return;
        toasts.add(new Toast(kind, text, actionLabel, run));
        if (toasts.size() > MAX) {
            // Keep Undo and Resume available when a hint arrives after two persistent notices.
            Toast oldest = null;
            for (int i = 0; i < MAX; i++) {
                Toast candidate = toasts.get(i);
                if (candidate.action != null) continue;
                if (oldest == null) oldest = candidate;
                if (candidate.kind.lifetime == 0) continue;
                oldest = candidate;
                break;
            }
            dismiss(oldest == null ? toasts.get(0) : oldest);
        }
        layout();
    }

    List<String> texts() {
        return toasts.stream()
            .map(toast -> toast.text)
            .toList();
    }

    /** New edits replace the last receipt. Keep problems visible, but retire their recovery action. */
    void result(Kind kind, String text, String actionLabel, Runnable run) {
        if (result != null) {
            if (result == review || result.kind.lifetime > 0 || result.kind == kind && result.text.equals(text))
                dismiss(result);
            else if (result.action != null) {
                remove(result.action);
                result.action = null;
            }
        }
        if (text.isEmpty()) return;
        push(kind, text, actionLabel, run);
        result = toasts.get(toasts.size() - 1);
    }

    private Toast bay, copied, review;

    void bayResult() {
        bay = result;
    }

    boolean showingBay() {
        return bay != null && bay == result;
    }

    void copyResult() {
        copied = result;
    }

    void reviewResult() {
        review = result;
    }

    void placement(boolean placing, boolean reviewing) {
        if (placing && copied != null) dismiss(copied);
        if (!reviewing && review != null) dismiss(review);
    }

    void dismissSuccess() {
        if (result != null && result.kind == Kind.SUCCESS) dismiss(result);
    }

    /** Anchors the stack's bottom-right corner. */
    void anchor(int right, int bottom) {
        this.right = right;
        this.bottom = bottom;
        layout();
    }

    private void dismiss(Toast toast) {
        if (!toasts.remove(toast)) return;
        if (toast == result) result = null;
        if (toast == draft) draft = null;
        if (toast == bay) bay = null;
        if (toast == copied) copied = null;
        if (toast == review) review = null;
        remove(toast.close);
        if (toast.action != null) remove(toast.action);
        layout();
    }

    private void layout() {
        int y = bottom;
        int top = bottom;
        for (int i = toasts.size() - 1; i >= 0; i--) {
            Toast toast = toasts.get(i);
            int height = HEIGHT + Math.max(0, toast.lines.size() - 1) * LINE;
            y -= height;
            toast.bounds = new Rect(right - WIDTH, y, WIDTH, height);
            toast.close.bounds = new Rect(toast.bounds.right() - 30, y + 6, 24, 24);
            if (toast.action != null) {
                int width = toast.actionWidth();
                toast.action.bounds = new Rect(toast.close.bounds.x - width - 4, y + 6, width, 24);
            }
            top = y;
            y -= GAP;
        }
        bounds = toasts.isEmpty() ? Rect.EMPTY : new Rect(right - WIDTH, top, WIDTH, bottom - top);
    }

    @Override
    protected void draw(Paint paint, Input input) {
        long now = System.currentTimeMillis();
        long elapsed = Math.min(now - last, 250);
        last = now;
        List<Toast> expired = new ArrayList<>();
        boolean relayout = false;
        for (Toast toast : toasts) {
            toast.age += elapsed;
            boolean hovered = input.hovered(this, toast.bounds) || input.hovered(toast.close)
                || toast.action != null && input.hovered(toast.action);
            if (toast.kind.lifetime > 0 && !hovered && (toast.remaining -= elapsed) <= 0) expired.add(toast);
            int textRight = (toast.action != null ? toast.action.bounds.x : toast.close.bounds.x) - 6;
            List<String> lines = Paint
                .wrap(toast.text, textRight - toast.bounds.x - 34, MAX_LINES, text -> paint.measure(text, Face.BODY));
            if (lines.size() != toast.lines.size()) relayout = true;
            toast.lines = lines;
        }
        expired.forEach(this::dismiss);
        if (relayout) layout();
        for (Toast toast : toasts) {
            Rect box = toast.bounds;
            List<String> lines = toast.lines;
            int textRight = (toast.action != null ? toast.action.bounds.x : toast.close.bounds.x) - 6;
            Theme.surface(paint, box, 4, Theme.PANEL, Theme.LINE);
            int height = box.height;
            if (toast == result && toast.kind == Kind.SUCCESS && !reducedMotion && toast.age < 140) {
                float remaining = 1 - toast.age / 140f;
                height = Math.round(height * (1 - remaining * remaining));
            }
            paint.roundedFill(new Rect(box.x, box.y + (box.height - height) / 2, 4, height), 0, toast.kind.color);
            toast.kind.icon
                .draw(paint, box.x + 12, box.y + (box.height - toast.kind.icon.size()) / 2, toast.kind.color);
            int top = box.y + (box.height - (lines.size() - 1) * LINE - Paint.LABEL_HEIGHT) / 2;
            for (int i = 0; i < lines.size(); i++) paint.label(
                lines.get(i),
                new Rect(box.x + 34, top + i * LINE, textRight - box.x - 34, Paint.LABEL_HEIGHT),
                Theme.TEXT,
                Face.BODY,
                Align.LEFT);
        }
    }
}
