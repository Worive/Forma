package com.worive.forma.client.editor;

import java.util.List;
import java.util.Set;

import com.worive.forma.common.api.BuildRequest;
import com.worive.forma.common.core.BlockPos;
import com.worive.forma.common.core.BuildSection;

/** A portable section has no world location, ownership, previous terrain or detached buildings. */
public final class SharedSection {

    private static final String PREFIX = "Forma/";
    private static final BlockPos ZERO = new BlockPos(0, 0, 0);

    private SharedSection() {}

    public static String copy(EditorState state) {
        BuildSection section = state.section();
        if (section == null || state.detaching()) return "";
        String body = new SectionRecipe(
            section.source(),
            ZERO,
            state.shapeRepeat,
            section.substitutions(),
            section.roles()).encode();
        return body.isEmpty() ? "" : PREFIX + body;
    }

    /** Resolve everything before changing the current tool or its draft. */
    public static void preview(String code, BlockPos at, List<Material> materials, int height, EditorState state,
        Runnable select) {
        if (code == null || code.length() > BuildRequest.PlaceShape.MAX_RECIPE + PREFIX.length() + 16)
            throw new IllegalArgumentException("Copy a Forma section code first");
        String text = code.trim();
        SectionRecipe recipe = text.startsWith(PREFIX) ? SectionRecipe.decode(text.substring(PREFIX.length())) : null;
        if (recipe == null || !ZERO.equals(recipe.pin())) throw new IllegalArgumentException("Invalid section code");
        if (at == null || state.shapePinned() || state.pausedBuild())
            throw new IllegalArgumentException("Finish the current draft and select a destination");
        BuildSection section = new BuildSection(recipe.source()).withMaterials(recipe.substitutions())
            .withRoles(recipe.roles());
        ShapeDraft draft = BuildRecipe.sectionDraft(section, at, recipe.repeat(), materials, height, Set.of());
        select.run();
        draft.restore(state);
        state.revisingShape = false;
        state.reopened = null;
    }
}
