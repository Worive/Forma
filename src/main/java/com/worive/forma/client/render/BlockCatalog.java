package com.worive.forma.client.render;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import net.minecraft.block.Block;
import net.minecraft.init.Blocks;
import net.minecraft.init.Items;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.util.EnumChatFormatting;

import com.worive.forma.Forma;
import com.worive.forma.client.editor.Material;

public final class BlockCatalog {

    private static final List<String> FIRST = Arrays.asList(
        "minecraft:stone",
        "minecraft:stonebrick",
        "minecraft:cobblestone",
        "minecraft:mossy_cobblestone",
        "minecraft:planks",
        "minecraft:log",
        "minecraft:log2",
        "minecraft:brick_block",
        "minecraft:sandstone",
        "minecraft:air",
        "minecraft:glass",
        "minecraft:wool");

    public static final class Icon {

        final ItemStack stack;
        public final Block block;
        final int metadata;

        Icon(ItemStack stack, Block block, int metadata) {
            this.stack = stack;
            this.block = block;
            this.metadata = metadata;
        }
    }

    private BlockCatalog() {}

    public static List<Material> discover() {
        List<Material> entries = new ArrayList<>();
        Set<String> identities = new HashSet<>();
        for (Object key : Block.blockRegistry.getKeys()) {
            String registry = key.toString();
            Block block = (Block) Block.blockRegistry.getObject(registry);
            Item item = Item.getItemFromBlock(block);
            if (item == null) continue;
            List<ItemStack> variants = new ArrayList<>();
            try {
                block.getSubBlocks(item, block.getCreativeTabToDisplayOn(), variants);
            } catch (RuntimeException | LinkageError exception) {
                Forma.LOG.debug("Could not enumerate variants for {}", registry, exception);
            }
            if (variants.isEmpty()) variants.add(new ItemStack(item));
            for (ItemStack stack : variants) {
                if (stack == null || stack.getItem() != item) continue;
                try {
                    int metadata = item.getMetadata(stack.getItemDamage());
                    if (metadata < 0 || metadata > 15) metadata = stack.getItemDamage() & 15;
                    String name = displayName(block, stack);
                    if (identities.add(registry + "/" + stack.getItemDamage() + "/" + name)) {
                        Material material = new Material(
                            name,
                            registry,
                            metadata,
                            new Icon(stack.copy(), block, metadata));
                        // The Blocks tab is usable before the asynchronous texture index finishes.
                        material.blockEntity = block.hasTileEntity(metadata);
                        entries.add(material);
                    }
                } catch (RuntimeException | LinkageError exception) {
                    Forma.LOG.debug("Could not read a palette variant of {}", registry, exception);
                }
            }
        }
        // Still liquids have no item of their own, so the palette shows them with their bucket.
        entries.add(
            new Material("Water", "minecraft:water", 0, new Icon(new ItemStack(Items.water_bucket), Blocks.water, 0)));
        entries
            .add(new Material("Lava", "minecraft:lava", 0, new Icon(new ItemStack(Items.lava_bucket), Blocks.lava, 0)));
        entries
            .add(new Material("Air", "minecraft:air", 0, new com.worive.forma.client.ui.core.Paint.PixelArt("erase")));
        entries.sort(
            Comparator.comparingInt((Material item) -> priority(item.registry))
                .thenComparing(item -> item.name)
                .thenComparing(item -> item.registry)
                .thenComparingInt(item -> item.metadata));
        Forma.LOG.debug("Forma discovered {} block palette entries", entries.size());
        return Collections.unmodifiableList(entries);
    }

    private static int priority(String registry) {
        int index = FIRST.indexOf(registry);
        return index < 0 ? FIRST.size() : index;
    }

    public static String displayName(Block block, ItemStack stack) {
        String name;
        try {
            name = stack != null ? stack.getDisplayName() : block.getLocalizedName();
        } catch (RuntimeException | LinkageError exception) {
            name = String.valueOf(Block.blockRegistry.getNameForObject(block));
        }
        return EnumChatFormatting.getTextWithoutFormattingCodes(name);
    }
}
