package com.worive.forma.client.editor;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.Collections;
import java.util.EnumSet;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.Test;

public class ToolHintsTest {

    @Test
    public void dismissIsSavedAndResetClearsIt() {
        AtomicReference<Set<Tool>> saved = new AtomicReference<>();
        ToolHints hints = new ToolHints(Collections.emptyList(), saved::set);
        assertTrue(hints.pending(Tool.FILL));
        hints.dismiss(Tool.FILL);
        assertFalse(hints.pending(Tool.FILL));
        assertEquals(EnumSet.of(Tool.FILL), saved.get());
        hints.reset();
        assertTrue(hints.pending(Tool.FILL));
        assertTrue(
            saved.get()
                .isEmpty());
    }

    @Test
    public void unavailableToolsNeverHint() {
        assertFalse(new ToolHints(Collections.emptyList(), s -> {}).pending(Tool.NONE));
    }
}
