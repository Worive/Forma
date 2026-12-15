package com.worive.forma.client.render;

import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;

import net.minecraft.block.Block;
import net.minecraft.block.BlockFalling;
import net.minecraft.block.BlockSlab;
import net.minecraft.block.BlockStairs;
import net.minecraft.client.resources.IResourceManager;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.crafting.CraftingManager;
import net.minecraft.item.crafting.IRecipe;

import com.worive.forma.client.editor.ColorMath;
import com.worive.forma.client.editor.Material;
import com.worive.forma.client.editor.MaterialColors.Sample;
import com.worive.forma.client.editor.MaterialColors.Texture;

/** Only the decoder reads PNG data off-thread. The editor tick owns game objects and publishes samples. */
public final class MaterialIndex {

    private static final TextureColors textures = new TextureColors();
    private static final BlockShapes shapes = new BlockShapes();
    private static final ArrayDeque<Pending> pending = new ArrayDeque<>();
    private static List<Material> catalog;
    private static int next;

    private record Output(Item item, int damage) {

        Output(ItemStack stack) {
            this(stack.getItem(), stack.getItemDamage());
        }
    }

    private static final Set<Output> outputs = new HashSet<>();
    private static int recipeIndex;

    private MaterialIndex() {}

    private record Layout(TextureSignature[] faces) implements Texture {

        public double distance(Texture other) {
            return TextureSignature.distance(faces, ((Layout) other).faces);
        }
    }

    private record Pending(Material material, TextureColors.FaceTextures faces, CompletableFuture<Void> ready) {

        void publish() {
            if (ready.isCompletedExceptionally()) return;
            Block block = ((BlockCatalog.Icon) material.icon).block;
            TextureColors.Faces f = faces.colors(block.getRenderColor(material.metadata));
            if (f == null) return;
            String shape = block instanceof BlockStairs ? "stairs"
                : block instanceof BlockSlab ? "slab"
                    : shapes.fillsCube(block, material.metadata) ? "cube"
                        : block.getClass()
                            .getName();
            material.sample = new Sample(
                f.rgb,
                ColorMath.lab(f.rgb),
                shape,
                f.pattern.label,
                f.opaque,
                f.uniform,
                f.lowContrast,
                BlockShapes.hasCollision(block),
                block instanceof BlockFalling,
                new Layout(f.signatures));
        }
    }

    public static void reload(IResourceManager resources) {
        if (catalog != null) for (Material m : catalog) m.sample = null;
        catalog = null;
        pending.clear();
        textures.reload(resources);
        textures.setForeground(true);
    }

    public static void tick(List<Material> materials) {
        if (catalog != materials) {
            catalog = materials;
            next = recipeIndex = 0;
            outputs.clear();
            pending.clear();
        }
        long deadline = System.nanoTime() + 1_500_000;
        // Index crafting table outputs once, sharing the texture index's per-tick time budget.
        List<?> recipes = CraftingManager.getInstance()
            .getRecipeList();
        while (System.nanoTime() < deadline) {
            try {
                if (recipeIndex < recipes.size()) {
                    if (recipes.get(recipeIndex++) instanceof IRecipe recipe) {
                        ItemStack output = recipe.getRecipeOutput();
                        if (output != null && output.getItem() != null) outputs.add(new Output(output));
                    }
                } else if (!pending.isEmpty() && pending.peek().ready.isDone()) {
                    pending.remove()
                        .publish();
                } else if (next < materials.size() && pending.size() < 48) {
                    Material m = materials.get(next++);
                    if (!(m.icon instanceof BlockCatalog.Icon icon)) continue;
                    m.hasRecipe = outputs.contains(new Output(icon.stack));
                    if (icon.block.getMaterial()
                        .isLiquid()) continue;
                    var faces = textures.faceTextures(icon.block, m.metadata, true);
                    pending.add(new Pending(m, faces, faces.whenReady()));
                } else return;
            } catch (RuntimeException | LinkageError unsupported) {
                // Some modded blocks require a placed tile or a live world to return an icon.
            }
        }
    }
}
