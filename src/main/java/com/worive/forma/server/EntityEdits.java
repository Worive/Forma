package com.worive.forma.server;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityHanging;
import net.minecraft.entity.EntityList;
import net.minecraft.entity.EntityLiving;
import net.minecraft.entity.INpc;
import net.minecraft.entity.IProjectile;
import net.minecraft.entity.item.EntityBoat;
import net.minecraft.entity.item.EntityFallingBlock;
import net.minecraft.entity.item.EntityItem;
import net.minecraft.entity.item.EntityItemFrame;
import net.minecraft.entity.item.EntityMinecart;
import net.minecraft.entity.item.EntityPainting;
import net.minecraft.entity.item.EntityTNTPrimed;
import net.minecraft.entity.item.EntityXPOrb;
import net.minecraft.entity.monster.EntityGolem;
import net.minecraft.entity.monster.IMob;
import net.minecraft.entity.passive.EntityAmbientCreature;
import net.minecraft.entity.passive.EntityAnimal;
import net.minecraft.entity.passive.EntityHorse;
import net.minecraft.entity.passive.EntityTameable;
import net.minecraft.entity.passive.EntityWaterMob;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.projectile.EntityFireball;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagDouble;
import net.minecraft.nbt.NBTTagFloat;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.util.MathHelper;
import net.minecraft.world.WorldServer;

import com.worive.forma.Forma;
import com.worive.forma.common.api.BuildRequest.Cleanup;
import com.worive.forma.common.api.BuildRequest.Cleanup.Kind;
import com.worive.forma.common.api.BuildResult.Outcome;
import com.worive.forma.common.core.BlockClipboard;
import com.worive.forma.common.core.BlockPos;
import com.worive.forma.common.core.BlockTransform;
import com.worive.forma.common.core.Cuboid;
import com.worive.forma.server.BuildHistory.Changes;

/**
 * Removes loaded entities of the chosen kinds without running their drop or pickup behavior, and copies, moves, and
 * places entities for Copy, Paste, Move, and Stack.
 */
final class EntityEdits {

    static final int MAX_REMOVALS = 4096;
    private static final String[] IDENTITY = { "UUIDMost", "UUIDLeast", "PersistentIDMSB", "PersistentIDLSB" };

    private EntityEdits() {}

    static void cleanup(EditJob job, WorldServer world, BuildHistory history, Cleanup request) {
        if (request.kinds()
            .isEmpty()) {
            job.finish("Choose an entity type to remove");
            return;
        }
        List<Entity> candidates = new ArrayList<>();
        Changes applied = new Changes();
        int[] skipped = { 0 };
        job.each(() -> new ArrayList<>(world.loadedEntityList).iterator(), entity -> {
            if (!eligible(world, entity, request)) return;
            if (candidates.size() == MAX_REMOVALS) {
                job.finish("More than " + MAX_REMOVALS + " entities in the area · Choose a smaller area");
                return;
            }
            candidates.add(entity);
        });
        job.then(() -> {
            job.onStop(() -> finish(job, history, applied, skipped[0], true));
            job.beginApplying(candidates.size());
        });
        job.eachWrite(candidates::iterator, entity -> {
            if (!eligible(world, entity, request)) return;
            Removal removal = Removal.capture(world, entity);
            if (removal == null) {
                skipped[0]++;
                return;
            }
            world.removeEntity(entity);
            applied.addEntity(removal);
        });
        job.then(() -> finish(job, history, applied, skipped[0], false));
    }

    /**
     * Collects the loaded entities whose block lies in the selection, never players, riders, or ridden entities. Stops
     * one past {@link #MAX_REMOVALS}, so callers can tell the area holds too many.
     */
    static void collect(EditJob job, WorldServer world, List<Cuboid> selection, List<Entity> into) {
        job.each(() -> new ArrayList<Entity>(world.loadedEntityList).iterator(), entity -> {
            if (into.size() > MAX_REMOVALS || entity instanceof EntityPlayer || !active(world, entity)) return;
            BlockPos at = position(entity);
            for (Cuboid box : selection) {
                if (box.contains(at.x, at.y, at.z)) {
                    into.add(entity);
                    return;
                }
            }
        });
    }

    /**
     * Entity data carried like the blocks around it: its position, and a hanging entity's block, shifted by
     * {@code base}, turned and mirrored about {@code span}, then shifted by {@code offset}, with its yaw or hanging
     * facing turned to match. Drops the saved UUID so the placed entity gets a fresh one. Null when the data has no
     * position, or a hanging entity would face up or down.
     */
    static NBTTagCompound placed(NBTTagCompound saved, BlockPos base, BlockTransform transform, Cuboid span,
        BlockPos offset) {
        NBTTagCompound tag = (NBTTagCompound) saved.copy();
        for (String key : IDENTITY) tag.removeTag(key);
        NBTTagList pos = tag.getTagList("Pos", 6);
        if (pos.tagCount() != 3) return null;
        double[] at = transform.apply(
            new double[] { pos.func_150309_d(0) + base.x, pos.func_150309_d(1) + base.y,
                pos.func_150309_d(2) + base.z },
            span);
        NBTTagList landed = new NBTTagList();
        landed.appendTag(new NBTTagDouble(at[0] + offset.x));
        landed.appendTag(new NBTTagDouble(at[1] + offset.y));
        landed.appendTag(new NBTTagDouble(at[2] + offset.z));
        tag.setTag("Pos", landed);
        NBTTagList rotation = tag.getTagList("Rotation", 5);
        if (tag.hasKey("TileX", 99) && tag.hasKey("Direction", 99)) {
            // Hanging directions 0–3 point south, west, north, and east, like yaws of 0, 90, 180, and 270.
            float facing = transform.yaw(tag.getByte("Direction") * 90f);
            if (Float.isNaN(facing)) return null;
            tag.setByte("Direction", (byte) (Math.round(facing / 90) & 3));
            BlockPos tile = transform
                .apply(
                    new BlockPos(
                        tag.getInteger("TileX") + base.x,
                        tag.getInteger("TileY") + base.y,
                        tag.getInteger("TileZ") + base.z),
                    span)
                .add(offset);
            tag.setInteger("TileX", tile.x);
            tag.setInteger("TileY", tile.y);
            tag.setInteger("TileZ", tile.z);
        } else if (rotation.tagCount() == 2) {
            float yaw = transform.yaw(rotation.func_150308_e(0));
            if (!Float.isNaN(yaw)) {
                NBTTagList turned = new NBTTagList();
                turned.appendTag(new NBTTagFloat(yaw));
                turned.appendTag(new NBTTagFloat(rotation.func_150308_e(1)));
                tag.setTag("Rotation", turned);
            }
        }
        return tag;
    }

    /** Creates the entity that placed data describes, or null when its chunk is not loaded or the game lacks it. */
    static Entity create(WorldServer world, NBTTagCompound tag) {
        NBTTagList pos = tag.getTagList("Pos", 6);
        double x = pos.func_150309_d(0);
        double y = pos.func_150309_d(1);
        double z = pos.func_150309_d(2);
        int blockY = MathHelper.floor_double(y);
        if (blockY < 0 || blockY >= world.getHeight()
            || !world.blockExists(MathHelper.floor_double(x), blockY, MathHelper.floor_double(z))) return null;
        Entity entity;
        try {
            entity = EntityList.createEntityFromNBT(tag, world);
        } catch (RuntimeException exception) {
            Forma.LOG.debug("Could not create a copied entity", exception);
            return null;
        }
        if (entity == null || entity instanceof EntityPlayer) return null;
        if (entity instanceof EntityHanging hanging) {
            // A mirror moves an even-width painting's anchor block by one along its wall.
            int dx = (int) Math.round(x - entity.posX);
            int dy = (int) Math.round(y - entity.posY);
            int dz = (int) Math.round(z - entity.posZ);
            if (dx != 0 || dy != 0 || dz != 0) {
                hanging.field_146063_b += dx;
                hanging.field_146064_c += dy;
                hanging.field_146062_d += dz;
                hanging.setDirection(hanging.hangingDirection);
            }
        }
        return entity;
    }

    /** Adds a created entity to the world and records it, so undo removes it. */
    static boolean spawn(WorldServer world, Entity entity, Changes applied) {
        if (!world.spawnEntityInWorld(entity)) return false;
        applied.addEntity(Removal.added(entity));
        return true;
    }

    /** Places saved entity data turned like its blocks; false when it cannot be placed. */
    static boolean place(WorldServer world, NBTTagCompound saved, BlockPos base, BlockTransform transform, Cuboid span,
        BlockPos offset, Changes applied) {
        NBTTagCompound tag = placed(saved, base, transform, span, offset);
        Entity entity = tag == null ? null : create(world, tag);
        return entity != null && spawn(world, entity, applied);
    }

    /** Clipboard copies of collected entities, positioned relative to {@code min}, up to {@link #MAX_REMOVALS}. */
    static List<BlockClipboard.Entity> copy(List<Entity> entities, BlockPos min) {
        BlockPos base = new BlockPos(-min.x, -min.y, -min.z);
        Cuboid any = new Cuboid(min, min);
        List<BlockClipboard.Entity> copied = new ArrayList<>();
        for (Entity entity : entities.subList(0, Math.min(MAX_REMOVALS, entities.size()))) {
            NBTTagCompound saved = new NBTTagCompound();
            if (!entity.writeToNBTOptional(saved)) continue;
            NBTTagCompound tag = placed(saved, base, BlockTransform.NONE, any, new BlockPos(0, 0, 0));
            if (tag == null) continue;
            NBTTagList pos = tag.getTagList("Pos", 6);
            copied.add(
                new BlockClipboard.Entity(
                    pos.func_150309_d(0),
                    pos.func_150309_d(1),
                    pos.func_150309_d(2),
                    WorldBlocks.pack(tag)));
        }
        return copied;
    }

    /** Moves an entity like the blocks around it, recording the removal and the copy for undo. */
    static boolean move(WorldServer world, Entity entity, BlockTransform transform, Cuboid span, BlockPos offset,
        Changes applied) {
        if (!active(world, entity)) return false;
        Removal removal = Removal.capture(world, entity);
        if (removal == null) return false;
        NBTTagCompound tag = placed(WorldBlocks.unpack(removal.data), new BlockPos(0, 0, 0), transform, span, offset);
        Entity moved = tag == null ? null : create(world, tag);
        if (moved == null) return false;
        world.removeEntity(entity);
        applied.addEntity(removal);
        return spawn(world, moved, applied);
    }

    private static boolean eligible(WorldServer world, Entity entity, Cleanup request) {
        Kind kind = classify(entity);
        if (kind == null || !request.kinds()
            .contains(kind)) return false;
        if (kind == Kind.ITEMS) {
            ItemStack stack = ((EntityItem) entity).getEntityItem();
            if (stack == null || stack.hasDisplayName()) return false;
        }
        if (!active(world, entity)) return false;

        BlockPos at = position(entity);
        for (Cuboid box : request.selection()) {
            if (box.contains(at.x, at.y, at.z)) return true;
        }
        return false;
    }

    /**
     * The cleanup kind of an entity, or null when cleanup never removes it. Interfaces and base classes are used so
     * modded entities that extend them are covered; the protected kinds take precedence over the mob categories.
     */
    static Kind classify(Entity entity) {
        if (entity instanceof EntityLiving mob) {
            if (mob.hasCustomNameTag()) return Kind.NAMED;
            if (entity instanceof EntityTameable pet && pet.isTamed()
                || entity instanceof EntityHorse horse && horse.isTame()) return Kind.PETS;
            if (entity instanceof INpc) return Kind.VILLAGERS;
            if (entity instanceof EntityGolem) return Kind.GOLEMS;
            if (entity instanceof IMob) return Kind.HOSTILE;
            if (entity instanceof EntityAmbientCreature) return Kind.AMBIENT;
            return entity instanceof EntityAnimal || entity instanceof EntityWaterMob ? Kind.PASSIVE : null;
        }
        if (entity.getClass() == EntityItem.class) return Kind.ITEMS;
        if (entity.getClass() == EntityXPOrb.class) return Kind.EXPERIENCE;
        if (entity instanceof IProjectile || entity instanceof EntityFireball) return Kind.PROJECTILES;
        if (entity instanceof EntityFallingBlock) return Kind.FALLING_BLOCKS;
        if (entity instanceof EntityPainting) return Kind.PAINTINGS;
        if (entity instanceof EntityItemFrame) return Kind.ITEM_FRAMES;
        if (entity instanceof EntityMinecart || entity instanceof EntityBoat) return Kind.VEHICLES;
        return entity instanceof EntityTNTPrimed ? Kind.TNT : null;
    }

    private static boolean active(WorldServer world, Entity entity) {
        return !entity.isDead && entity.ridingEntity == null
            && entity.riddenByEntity == null
            && entity.addedToChunk
            && world.getEntityByID(entity.getEntityId()) == entity
            && world.getChunkProvider()
                .chunkExists(entity.chunkCoordX, entity.chunkCoordZ);
    }

    private static BlockPos position(Entity entity) {
        return new BlockPos(
            MathHelper.floor_double(entity.posX),
            MathHelper.floor_double(entity.posY),
            MathHelper.floor_double(entity.posZ));
    }

    private static void finish(EditJob job, BuildHistory history, Changes applied, int skipped, boolean stopped) {
        int count = applied.size();
        history.record("Entity cleanup", applied);
        String skippedText = skipped == 0 ? "" : " · " + count(skipped) + " could not be saved";
        if (stopped) {
            job.finish(
                "Cleanup stopped · " + count(count) + " removed" + skippedText,
                null,
                count > 0,
                count == 0 ? Outcome.STOPPED : Outcome.PARTIAL);
        } else if (count == 0) {
            if (skipped == 0) job.finish("No matching loaded entities in the area", Outcome.UNCHANGED);
            else job.finish(count(skipped) + " could not be saved");
        } else {
            job.finish(
                "Removed " + count(count) + skippedText,
                null,
                true,
                skipped == 0 ? Outcome.COMPLETED : Outcome.PARTIAL);
        }
    }

    static String count(long count) {
        return count + (count == 1 ? " entity" : " entities");
    }

    /** Compares what a pickup would transfer, ignoring age and movement that advance on each tick. */
    static boolean sameDrop(NBTTagCompound before, NBTTagCompound now) {
        return before.getString("id")
            .equals(now.getString("id")) && Objects.equals(before.getTag("Item"), now.getTag("Item"))
            && Objects.equals(before.getTag("Value"), now.getTag("Value"))
            && before.getString("Owner")
                .equals(now.getString("Owner"))
            && before.getString("Thrower")
                .equals(now.getString("Thrower"));
    }

    enum Replay {
        CHANGED,
        CONFLICT,
        BLOCKED
    }

    static final class Removal {

        final BlockPos position;
        private final UUID uuid;
        private final byte[] data;
        // Vanilla NBT omits pickup delays.
        private final int pickupDelay;
        private Integer restoredId;
        private boolean discarded;
        /** Placed by the edit rather than removed, so undo removes it and redo places it again. */
        private boolean added;

        private Removal(Entity entity, byte[] data) {
            this.position = position(entity);
            this.uuid = entity.getUniqueID();
            this.data = data;
            this.pickupDelay = entity instanceof EntityItem item ? item.delayBeforeCanPickup
                : entity instanceof EntityXPOrb orb ? orb.field_70532_c : 0;
        }

        private static Removal capture(WorldServer world, Entity entity) {
            if (entity instanceof EntityXPOrb orb && (orb.xpValue <= 0 || orb.xpValue > Short.MAX_VALUE
                || orb.xpOrbAge < Short.MIN_VALUE
                || orb.xpOrbAge > Short.MAX_VALUE)) return null;
            if (entity instanceof EntityItem item && (item.age < Short.MIN_VALUE || item.age > Short.MAX_VALUE)) {
                return null;
            }
            try {
                NBTTagCompound saved = new NBTTagCompound();
                if (!entity.writeToNBTOptional(saved)) return null;
                Removal removal = new Removal(entity, WorldBlocks.pack(saved));
                // Confirm the registered class and data survive vanilla and Forge's NBT readers.
                Entity restored = removal.create(world);
                NBTTagCompound roundTrip = new NBTTagCompound();
                return restored != null && restored.getClass() == entity.getClass()
                    && restored.writeToNBTOptional(roundTrip)
                    && saved.equals(roundTrip) ? removal : null;
            } catch (RuntimeException exception) {
                Forma.LOG.debug("Could not save a drop selected for cleanup", exception);
                return null;
            }
        }

        private static Removal added(Entity entity) {
            NBTTagCompound saved = new NBTTagCompound();
            entity.writeToNBTOptional(saved);
            Removal removal = new Removal(entity, WorldBlocks.pack(saved));
            removal.added = true;
            removal.restoredId = entity.getEntityId();
            return removal;
        }

        int cost() {
            return 1 + data.length / 100;
        }

        private Entity create(WorldServer world) {
            Entity entity = EntityList.createEntityFromNBT(WorldBlocks.unpack(data), world);
            if (entity instanceof EntityItem item) item.delayBeforeCanPickup = pickupDelay;
            else if (entity instanceof EntityXPOrb orb) orb.field_70532_c = pickupDelay;
            return entity;
        }

        boolean needsReplay(boolean forward) {
            return !discarded && (forward != added) == (restoredId != null);
        }

        /** Whether this playback direction puts the entity back into the world. */
        boolean spawns(boolean forward) {
            return forward == added;
        }

        Replay replay(WorldServer world, boolean forward) {
            if (!spawns(forward)) {
                Entity restored = world.getEntityByID(restoredId);
                // A consumed, merged, unloaded, or altered drop may have contributed its contents elsewhere.
                if (restored == null || !active(world, restored)
                    || !uuid.equals(restored.getUniqueID())
                    || !sameDrop(restored)) return discard();
                world.removeEntity(restored);
                restoredId = null;
                return Replay.CHANGED;
            }

            for (Entity entity : world.loadedEntityList) {
                if (!entity.isDead && uuid.equals(entity.getUniqueID())) return discard();
            }
            Entity restored = create(world);
            if (restored == null || restored.isDead || !uuid.equals(restored.getUniqueID())) return Replay.BLOCKED;
            try {
                if (!world.spawnEntityInWorld(restored)) return Replay.BLOCKED;
                return Replay.CHANGED;
            } finally {
                // A Forge callback can throw after insertion. Track the insertion even on an interrupted replay.
                if (world.loadedEntityList.contains(restored)) {
                    restoredId = restored.getEntityId();
                }
            }
        }

        private Replay discard() {
            discarded = true;
            return Replay.CONFLICT;
        }

        private boolean sameDrop(Entity entity) {
            NBTTagCompound before = WorldBlocks.unpack(data);
            NBTTagCompound now = new NBTTagCompound();
            if (!entity.writeToNBTOptional(now)) return false;
            return EntityEdits.sameDrop(before, now);
        }
    }
}
