package com.worive.forma.client.ui.core;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;

import org.junit.Test;

public class TextEditTest {

    @Test
    public void typingSelectionClipboardAndNavigationUseSingleLine() {
        MemoryClipboard clipboard = new MemoryClipboard();
        TextEdit text = new TextEdit("stone", 20, value -> true, clipboard);
        text.key(UiKey.A, 'a', false, true);
        text.key(UiKey.C, 'c', false, true);
        assertEquals("stone", clipboard.read());
        text.key(UiKey.OTHER, 'é', false, false);
        assertEquals("é", text.value());
        clipboard.write("brick\n🧱");
        text.key(UiKey.V, 'v', false, true);
        assertEquals("ébrick🧱", text.value());
        text.key(UiKey.BACKSPACE, '\0', false, false);
        assertEquals("ébrick", text.value());
        text.key(UiKey.HOME, '\0', true, false);
        text.key(UiKey.X, 'x', false, true);
        assertEquals("", text.value());
        assertEquals("ébrick", clipboard.read());
        assertFalse(text.key(UiKey.OTHER, '\n', false, false));
    }

    @Test
    public void numericFieldRejectsLettersAndOverlongPaste() {
        MemoryClipboard clipboard = new MemoryClipboard();
        TextEdit text = new TextEdit("3", 2, value -> value.matches("[0-9]*"), clipboard);
        text.key(UiKey.A, 'a', false, true);
        text.key(UiKey.OTHER, '7', false, false);
        text.key(UiKey.OTHER, 'w', false, false);
        clipboard.write("123");
        text.key(UiKey.V, 'v', false, true);
        assertEquals("7", text.value());
    }

    private static final class MemoryClipboard implements TextEdit.Clipboard {

        private String content;

        @Override
        public String read() {
            return content;
        }

        @Override
        public void write(String text) {
            content = text;
        }
    }
}
