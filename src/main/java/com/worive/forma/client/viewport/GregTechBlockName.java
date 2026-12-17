package com.worive.forma.client.viewport;

import net.minecraft.util.EnumChatFormatting;

import com.worive.forma.client.editor.EditorState.Target;
import com.worive.forma.common.core.BlockPos;
import com.worive.forma.common.core.Cuboid;

final class GregTechBlockName {

    private GregTechBlockName() {}

    // StructureLib offsets are relative to the controller, with B increasing down the profile.
    static Cuboid bounds(Target target, Object tile, int height) {
        if (tile == null || !"gregtech:gt.blockmachines".equals(target.registry)) return null;
        try {
            Object meta = tile.getClass()
                .getMethod("getMetaTileEntity")
                .invoke(tile);
            if (meta == null) return null;
            String name = meta.getClass()
                .getName();
            int top = switch (name) {
                case "gregtech.common.tileentities.machines.multi.MTEElectricBlastFurnace" -> 3;
                case "gregtech.common.tileentities.machines.multi.MTELargeChemicalReactor", "gregtech.common.tileentities.machines.multi.MTECokeOven", "gregtech.common.tileentities.machines.multi.MTEVacuumFreezer", "gregtech.common.tileentities.machines.multi.MTEImplosionCompressor" -> 1;
                default -> -1;
            };
            if (top < 0) return null;
            Object facing = meta.getClass()
                .getMethod("getExtendedFacing")
                .invoke(meta);
            if (facing == null) return null;
            return footprint(target.position, facing, top, height);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError unavailable) {
            return null;
        }
    }

    static Cuboid footprint(BlockPos at, Object facing, int top, int height) throws ReflectiveOperationException {
        java.lang.reflect.Method transform = facing.getClass()
            .getMethod("getWorldOffset", int[].class, int[].class);
        int[] a = new int[3], b = new int[3];
        transform.invoke(facing, new int[] { -1, -top, 0 }, a);
        transform.invoke(facing, new int[] { 1, top == 3 ? 0 : 1, 2 }, b);
        Cuboid box = new Cuboid(
            new BlockPos(at.x + a[0], at.y + a[1], at.z + a[2]),
            new BlockPos(at.x + b[0], at.y + b[1], at.z + b[2]));
        return box.min.y < 0 || box.max.y >= height ? null : box;
    }

    // Machine block metadata describes the casing. Only the synced meta tile knows the machine name.
    static Target identify(Target target, Object tile) {
        if (!"gregtech:gt.blockmachines".equals(target.registry)) return target;
        String name = "GregTech machine";
        if (tile != null) {
            try {
                Object meta = tile.getClass()
                    .getMethod("getMetaTileEntity")
                    .invoke(tile);
                if (meta != null && meta.getClass()
                    .getMethod("getLocalName")
                    .invoke(meta) instanceof String local) {
                    String plain = EnumChatFormatting.getTextWithoutFormattingCodes(local)
                        .trim();
                    if (!plain.isEmpty() && !plain.endsWith(".name")) name = plain;
                }
            } catch (ReflectiveOperationException | RuntimeException | LinkageError unavailable) {
                // A tile can still be waiting for client synchronization.
            }
        }
        return name.equals(target.name) ? target : new Target(target.position, name, target.registry, target.metadata);
    }
}
