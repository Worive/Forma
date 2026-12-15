package com.worive.forma.client.ui.core;

import java.util.function.Predicate;

public final class TextEdit {

    public interface Clipboard {

        String read();

        void write(String text);
    }

    private final Clipboard clipboard;
    private final Predicate<String> accepts;
    private final int limit;
    private String value;
    private int caret;
    private int anchor;

    public TextEdit(String value, int limit, Predicate<String> accepts, Clipboard clipboard) {
        this.limit = limit;
        this.accepts = accepts;
        this.clipboard = clipboard;
        set(value);
    }

    public void set(String value) {
        this.value = value;
        select(value.length(), false);
    }

    public String value() {
        return value;
    }

    public int caret() {
        return caret;
    }

    public int start() {
        return Math.min(caret, anchor);
    }

    public int end() {
        return Math.max(caret, anchor);
    }

    public void select(int index, boolean extend) {
        caret = index;
        if (!extend) anchor = caret;
    }

    public boolean key(UiKey key, char character, boolean shift, boolean control) {
        if (control) {
            switch (key) {
                case A -> {
                    anchor = 0;
                    caret = value.length();
                }
                case C -> copy();
                case X -> {
                    copy();
                    replace(start(), end(), "");
                }
                case V -> {
                    String text = clipboard.read();
                    if (text != null) replace(start(), end(), text.replaceAll("[\\p{Cc}\\p{Cs}]", ""));
                }
                default -> {
                    return false;
                }
            }
            return true;
        }
        switch (key) {
            case LEFT -> select(!shift && start() != end() ? start() : left(), shift);
            case RIGHT -> select(!shift && start() != end() ? end() : right(), shift);
            case HOME -> select(0, shift);
            case END -> select(value.length(), shift);
            case BACKSPACE -> replace(start() == end() ? left() : start(), end(), "");
            case DELETE -> replace(start(), start() == end() ? right() : end(), "");
            default -> {
                if (character < ' ' || Character.isISOControl(character) || Character.isSurrogate(character)) {
                    return false;
                }
                replace(start(), end(), String.valueOf(character));
            }
        }
        return true;
    }

    private void copy() {
        if (start() != end()) clipboard.write(value.substring(start(), end()));
    }

    private int left() {
        return caret == 0 ? 0 : value.offsetByCodePoints(caret, -1);
    }

    private int right() {
        return caret == value.length() ? caret : value.offsetByCodePoints(caret, 1);
    }

    private void replace(int from, int to, String text) {
        String next = value.substring(0, from) + text + value.substring(to);
        if (next.length() > limit || !accepts.test(next)) return;
        value = next;
        select(from + text.length(), false);
    }
}
