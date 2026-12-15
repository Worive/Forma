package com.worive.forma.client.editor;

import java.util.Collection;
import java.util.EnumSet;
import java.util.Set;
import java.util.function.Consumer;

/** The tools whose first-use hint the player has already dismissed or earned. */
public final class ToolHints {

    private final Set<Tool> seen = EnumSet.noneOf(Tool.class);
    private final Consumer<Set<Tool>> save;

    public ToolHints(Collection<Tool> seen, Consumer<Set<Tool>> save) {
        this.seen.addAll(seen);
        this.save = save;
    }

    public boolean pending(Tool tool) {
        return tool.available && !seen.contains(tool);
    }

    public void dismiss(Tool tool) {
        if (seen.add(tool)) save.accept(EnumSet.copyOf(seen));
    }

    public void reset() {
        seen.clear();
        save.accept(EnumSet.noneOf(Tool.class));
    }
}
