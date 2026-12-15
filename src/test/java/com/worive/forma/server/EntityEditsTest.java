package com.worive.forma.server;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import net.minecraft.entity.item.EntityTNTPrimed;
import net.minecraft.entity.monster.EntityCreeper;
import net.minecraft.entity.monster.EntityIronGolem;
import net.minecraft.entity.passive.EntityBat;
import net.minecraft.entity.passive.EntityCow;
import net.minecraft.entity.passive.EntityVillager;
import net.minecraft.entity.passive.EntityWolf;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagDouble;
import net.minecraft.nbt.NBTTagFloat;
import net.minecraft.nbt.NBTTagList;

import org.junit.Test;

import com.worive.forma.common.api.BuildRequest.Cleanup.Kind;
import com.worive.forma.common.core.BlockPos;
import com.worive.forma.common.core.BlockTransform;
import com.worive.forma.common.core.Cuboid;

public class EntityEditsTest {

    @Test
    public void redoMayRemoveAgedDropsButPreservesMergedStacksAndChangedExperience() {
        NBTTagCompound item = new NBTTagCompound();
        item.setString("id", "Item");
        NBTTagCompound stack = new NBTTagCompound();
        stack.setShort("id", (short) 4);
        stack.setByte("Count", (byte) 1);
        item.setTag("Item", stack);
        NBTTagCompound aged = (NBTTagCompound) item.copy();
        aged.setShort("Age", (short) 200);
        assertTrue(EntityEdits.sameDrop(item, aged));

        aged.getCompoundTag("Item")
            .setByte("Count", (byte) 2);
        assertFalse(EntityEdits.sameDrop(item, aged));

        NBTTagCompound orb = new NBTTagCompound();
        orb.setString("id", "XPOrb");
        orb.setShort("Value", (short) 3);
        NBTTagCompound changed = (NBTTagCompound) orb.copy();
        assertTrue(EntityEdits.sameDrop(orb, changed));
        changed.setShort("Value", (short) 7);
        assertFalse(EntityEdits.sameDrop(orb, changed));
    }

    @Test
    public void classifiesMobsByVanillaTypesAndProtectsNamedAndTamedOnes() {
        assertEquals(Kind.HOSTILE, EntityEdits.classify(new EntityCreeper(null)));
        assertEquals(Kind.PASSIVE, EntityEdits.classify(new EntityCow(null)));
        assertEquals(Kind.AMBIENT, EntityEdits.classify(new EntityBat(null)));
        assertEquals(Kind.VILLAGERS, EntityEdits.classify(new EntityVillager(null)));
        assertEquals(Kind.GOLEMS, EntityEdits.classify(new EntityIronGolem(null)));
        EntityWolf wolf = new EntityWolf(null);
        assertEquals(Kind.PASSIVE, EntityEdits.classify(wolf));
        wolf.setTamed(true);
        assertEquals(Kind.PETS, EntityEdits.classify(wolf));
        EntityCreeper named = new EntityCreeper(null);
        named.setCustomNameTag("Boom");
        assertEquals(Kind.NAMED, EntityEdits.classify(named));
        assertEquals(Kind.TNT, EntityEdits.classify(new EntityTNTPrimed(null)));
        assertEquals(Kind.PROJECTILES, EntityEdits.classify(new net.minecraft.entity.projectile.EntityEgg(null)));
    }

    @Test
    public void placedEntitiesTurnWithTheirBlocksAndLoseTheirIdentity() {
        Cuboid span = new Cuboid(new BlockPos(0, 64, 0), new BlockPos(3, 64, 3));
        BlockTransform clockwise = BlockTransform.NONE.rotated(1, -1);
        NBTTagCompound pig = new NBTTagCompound();
        pig.setString("id", "Pig");
        pig.setLong("UUIDMost", 1);
        pig.setLong("UUIDLeast", 2);
        NBTTagList pos = new NBTTagList();
        for (double value : new double[] { 0.25, 0.5, 0.75 }) pos.appendTag(new NBTTagDouble(value));
        pig.setTag("Pos", pos);
        NBTTagList rotation = new NBTTagList();
        rotation.appendTag(new NBTTagFloat(0));
        rotation.appendTag(new NBTTagFloat(10));
        pig.setTag("Rotation", rotation);

        NBTTagCompound placed = EntityEdits
            .placed(pig, new BlockPos(0, 64, 0), clockwise, span, new BlockPos(100, 0, 0));
        assertFalse(placed.hasKey("UUIDMost"));
        assertFalse(placed.hasKey("UUIDLeast"));
        assertEquals(
            103.25,
            placed.getTagList("Pos", 6)
                .func_150309_d(0),
            1e-9);
        assertEquals(
            64.5,
            placed.getTagList("Pos", 6)
                .func_150309_d(1),
            1e-9);
        assertEquals(
            0.25,
            placed.getTagList("Pos", 6)
                .func_150309_d(2),
            1e-9);
        assertEquals(
            90,
            placed.getTagList("Rotation", 5)
                .func_150308_e(0),
            1e-4);
        assertEquals(
            10,
            placed.getTagList("Rotation", 5)
                .func_150308_e(1),
            1e-4);
        assertEquals(
            0.25,
            pig.getTagList("Pos", 6)
                .func_150309_d(0),
            1e-9);

        // An item frame facing south on the block at (1, 0, 1) faces west on the turned block.
        NBTTagCompound frame = (NBTTagCompound) pig.copy();
        frame.setString("id", "ItemFrame");
        frame.setByte("Direction", (byte) 0);
        frame.setInteger("TileX", 1);
        frame.setInteger("TileY", 0);
        frame.setInteger("TileZ", 1);
        NBTTagCompound hung = EntityEdits.placed(frame, new BlockPos(0, 64, 0), clockwise, span, new BlockPos(0, 0, 0));
        BlockPos tile = clockwise.apply(new BlockPos(1, 64, 1), span);
        assertEquals(1, hung.getByte("Direction"));
        assertEquals(tile.x, hung.getInteger("TileX"));
        assertEquals(64, hung.getInteger("TileY"));
        assertEquals(tile.z, hung.getInteger("TileZ"));
        assertEquals(
            2,
            EntityEdits
                .placed(frame, new BlockPos(0, 64, 0), BlockTransform.NONE.mirrored(2), span, new BlockPos(0, 0, 0))
                .getByte("Direction"));
        assertNull(
            EntityEdits
                .placed(frame, new BlockPos(0, 64, 0), BlockTransform.NONE.rotated(0, 1), span, new BlockPos(0, 0, 0)));
    }
}
