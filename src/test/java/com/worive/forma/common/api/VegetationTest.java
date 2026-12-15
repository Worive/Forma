package com.worive.forma.common.api;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.Collections;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

import org.junit.Test;

import com.worive.forma.common.api.BuildRequest.Vegetation;
import com.worive.forma.common.api.BuildRequest.Vegetation.Plant;
import com.worive.forma.common.core.BlockPos;
import com.worive.forma.common.core.BlockVariant;

public class VegetationTest {

    private static final BlockPos BASE = new BlockPos(5, 64, 7);

    private static Map<BlockPos, BlockVariant> grow(Plant plant, long seed) {
        return new Vegetation(Collections.emptyList(), plant, 100, seed).plantAt(BASE);
    }

    @Test
    public void everyTreeRootsAtTheBaseAndStaysAboveIt() {
        for (Plant plant : Plant.values()) {
            if (!plant.tree()) continue;
            for (long seed = 0; seed < 20; seed++) {
                Map<BlockPos, BlockVariant> blocks = grow(plant, seed);
                assertTrue(plant.title, blocks.containsKey(BASE));
                assertTrue(
                    plant.title,
                    blocks.keySet()
                        .stream()
                        .allMatch(pos -> pos.y >= BASE.y));
                assertEquals(plant.title, blocks, grow(plant, seed));
            }
        }
    }

    @Test
    public void mixedVegetationGroupsSpeciesAndIsStableAcrossHeightChanges() {
        for (Plant plant : new Plant[] { Plant.WOODS, Plant.MEADOW }) {
            Vegetation request = new Vegetation(Collections.emptyList(), plant, 100, 7);
            Set<BlockVariant> variants = new HashSet<>();
            int sameNeighbor = 0;
            for (int z = -32; z < 32; z += 8) {
                BlockVariant previous = null;
                for (int x = -32; x < 32; x++) {
                    var base = new BlockPos(x, 64, z);
                    var higher = new BlockPos(x, 68, z);
                    BlockVariant root = request.plantAt(base)
                        .get(base);
                    assertEquals(
                        root,
                        request.plantAt(higher)
                            .get(higher));
                    if (root.equals(previous)) sameNeighbor++;
                    variants.add(root);
                    previous = root;
                }
            }
            assertEquals(3, variants.size());
            assertTrue(sameNeighbor > 300);
        }
    }

    @Test
    public void speciesUseTheirOwnWood() {
        assertEquals(
            "minecraft:log",
            grow(Plant.SPRUCE, 1).get(BASE)
                .registry());
        assertEquals(
            1,
            grow(Plant.SPRUCE, 1).get(BASE)
                .metadata());
        assertEquals(
            "minecraft:log2",
            grow(Plant.ACACIA, 1).get(BASE)
                .registry());
        assertEquals(
            "minecraft:log2",
            grow(Plant.DARK_OAK, 1).get(BASE)
                .registry());
        assertFalse(grow(Plant.DARK_OAK, 1).get(BASE.add(new BlockPos(1, 0, 1))) == null);
    }
}
