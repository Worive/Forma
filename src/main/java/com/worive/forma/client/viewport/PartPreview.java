package com.worive.forma.client.viewport;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import net.minecraft.block.Block;
import net.minecraft.client.renderer.RenderBlocks;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.AxisAlignedBB;
import net.minecraft.world.World;

import com.worive.forma.common.core.BlockPos;
import com.worive.forma.common.core.BlockVariant;
import com.worive.forma.common.world.PartMaterials;

/** Immutable boxes from the actual parts. Never replace a live client tile to draw a preview. */
record PartPreview(BlockPos pos, BlockVariant target, double x1, double y1, double z1, double x2, double y2,
    double z2) {

    private static List<PartMaterials.Slot> slots(TileEntity tile, String name) {
        if (tile == null) return List.of();
        NBTTagCompound data = new NBTTagCompound();
        tile.writeToNBT(data);
        return PartMaterials.slots(name, data);
    }

    static Set<BlockVariant> materials(World world, BlockPos pos) {
        String name = Block.blockRegistry.getNameForObject(world.getBlock(pos.x, pos.y, pos.z));
        if (!PartMaterials.supported(name)) return null;
        Set<BlockVariant> materials = new LinkedHashSet<>();
        try {
            for (var slot : slots(world.getTileEntity(pos.x, pos.y, pos.z), name)) materials.add(slot.source());
        } catch (RuntimeException | LinkageError unavailable) {
            return Set.of();
        }
        return materials;
    }

    static List<PartPreview> collect(World world, BlockPos pos, Map<BlockVariant, BlockVariant> changes) {
        String name = Block.blockRegistry.getNameForObject(world.getBlock(pos.x, pos.y, pos.z));
        if (!PartMaterials.supported(name)) return List.of();
        TileEntity tile = world.getTileEntity(pos.x, pos.y, pos.z);
        List<PartPreview> result = new ArrayList<>();
        Set<BlockVariant> found = new LinkedHashSet<>();
        try {
            for (var slot : slots(tile, name)) {
                BlockVariant target = changes.get(slot.source());
                if (target == null) continue;
                if (!PartMaterials.accepts(name, target)) return List.of();
                found.add(slot.source());
                if (PartMaterials.MICRO.equals(name)) {
                    List<?> parts = (List<?>) tile.getClass()
                        .getMethod("jPartList")
                        .invoke(tile);
                    Object part = parts.get(slot.index());
                    for (Object box : (Iterable<?>) part.getClass()
                        .getMethod("getCollisionBoxes")
                        .invoke(part)) {
                        AxisAlignedBB b = (AxisAlignedBB) box.getClass()
                            .getMethod("toAABB")
                            .invoke(box);
                        result.add(new PartPreview(pos, target, b.minX, b.minY, b.minZ, b.maxX, b.maxY, b.maxZ));
                    }
                } else {
                    NBTTagCompound t = slot.tag();
                    result.add(
                        new PartPreview(
                            pos,
                            target,
                            t.getInteger("bBox0minX") / 16d,
                            t.getInteger("bBox0minY") / 16d,
                            t.getInteger("bBox0minZ") / 16d,
                            t.getInteger("bBox0maxX") / 16d,
                            t.getInteger("bBox0maxY") / 16d,
                            t.getInteger("bBox0maxZ") / 16d));
                }
            }
        } catch (ReflectiveOperationException | LinkageError | RuntimeException unavailable) {
            return List.of();
        }
        return found.size() == changes.size() ? result : List.of();
    }

    void draw(RenderBlocks renderer, PlacementPreview light, BlockPos origin) {
        Block block = Block.getBlockFromName(target.registry());
        BlockPos offset = new BlockPos(pos.x - origin.x, pos.y - origin.y, pos.z - origin.z);
        renderer.setRenderBounds(x1, y1, z1, x2, y2, z2);
        faces(renderer, light, offset, block, target.metadata());
    }

    /** Custom GTNH render IDs often still expose six ordinary atlas sprites. */
    static void faces(RenderBlocks renderer, PlacementPreview light, BlockPos p, Block block, int meta) {
        Tessellator mesh = Tessellator.instance;
        mesh.setBrightness(light.getLightBrightnessForSkyBlocks(p.x, p.y, p.z, 0));
        int tint = block.getRenderColor(meta);
        for (int side = 0; side < 6; side++) {
            var icon = block.getIcon(side, meta);
            if (icon == null) continue;
            float shade = (side == 0 ? .5f : side == 1 ? 1f : side < 4 ? .8f : .6f) / 255f;
            mesh.setColorOpaque_F((tint >> 16 & 255) * shade, (tint >> 8 & 255) * shade, (tint & 255) * shade);
            switch (side) {
                case 0 -> renderer.renderFaceYNeg(block, p.x, p.y, p.z, icon);
                case 1 -> renderer.renderFaceYPos(block, p.x, p.y, p.z, icon);
                case 2 -> renderer.renderFaceZNeg(block, p.x, p.y, p.z, icon);
                case 3 -> renderer.renderFaceZPos(block, p.x, p.y, p.z, icon);
                case 4 -> renderer.renderFaceXNeg(block, p.x, p.y, p.z, icon);
                case 5 -> renderer.renderFaceXPos(block, p.x, p.y, p.z, icon);
            }
        }
    }
}
