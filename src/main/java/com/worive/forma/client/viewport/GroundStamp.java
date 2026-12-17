package com.worive.forma.client.viewport;

import java.util.function.BiPredicate;
import java.util.function.Predicate;

import com.worive.forma.client.editor.EditorState;
import com.worive.forma.client.editor.PlacementSnap;
import com.worive.forma.common.core.BlockClipboard;
import com.worive.forma.common.core.BlockMask;
import com.worive.forma.common.core.BlockPos;
import com.worive.forma.common.core.BlockVariant;
import com.worive.forma.common.core.Cuboid;
import com.worive.forma.common.core.Navigation;

/** Read-only destination checks shared by the floating preview and the click. */
record GroundStamp(EditorState state, int height, Navigation.Space ground, Predicate<BlockVariant> device,
    Predicate<BlockPos> loaded, Predicate<BlockPos> air, BiPredicate<BlockMask, BlockPos> allows) {

    private static final int LIMIT = 4096;
    private static final String TOO_LARGE = "Use at most 4,096 blocks";

    record Target(BlockPos anchor, String problem) {}

    Target land(BlockClipboard source, BlockPos anchor) {
        if (source.cells.size() > LIMIT) return new Target(null, TOO_LARGE);
        if (state.pasteAir || source.blockEntities > 0 || !source.entities.isEmpty())
            return new Target(null, "Use regular Paste for air, devices or entities");
        PlacementSnap.Result snap = PlacementSnap.paste(state, source, anchor, ground, height);
        if (!snap.problem()
            .isEmpty()) return new Target(null, snap.problem());
        BlockPos landed = anchor.add(new BlockPos(0, snap.shift(), 0));
        Cuboid span = source.span(landed);
        Cuboid bounds = state.pasteTransform.apply(span, span);
        if (bounds.min.y < 0 || bounds.max.y >= height) return new Target(null, "Outside world height");
        String problem = problem(source, landed, state.pasteMask());
        return new Target(problem.isEmpty() ? landed : null, problem);
    }

    /** Grid stamps fall back to confirmation. Ground stamps skip the whole detail on any conflict. */
    String problem(BlockClipboard source, BlockPos anchor, BlockMask mask) {
        if (source.cells.size() > LIMIT) return TOO_LARGE;
        Cuboid span = source.span(anchor);
        for (BlockClipboard.Cell cell : source.cells) {
            BlockPos pos = state.pasteTransform.apply(anchor.add(cell.offset), span);
            if (device.test(cell.block)) return "Use regular Paste for devices";
            if (pos.y < 0 || pos.y >= height) return "Outside world height";
            if (!loaded.test(pos)) return "Terrain not loaded";
            if (!air.test(pos)) return "Destination occupied";
            if (mask != null && !allows.test(mask, pos)) return "Mask excludes part of the stamp";
        }
        return "";
    }
}
