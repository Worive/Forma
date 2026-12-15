package com.worive.forma.client.viewport;

import java.lang.reflect.Method;
import java.nio.FloatBuffer;
import java.util.HashMap;
import java.util.Map;
import java.util.function.IntPredicate;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GLAllocation;
import net.minecraft.client.renderer.RenderGlobal;
import net.minecraft.entity.player.EntityPlayer;

import org.lwjgl.opengl.ARBOcclusionQuery;

import com.worive.forma.Forma;

import cpw.mods.fml.common.Loader;

/** Vanilla has one moving grid of display lists. Repositioning it between passes discards distant terrain. */
public final class PaneTerrain {

    private final Map<Integer, Grid> grids = new HashMap<>();
    private final Minecraft game;
    private final Angelica angelica;
    private final boolean vanilla;
    private final FloatBuffer lastProjection = FloatBuffer.allocate(16);
    private boolean parallel;
    private boolean refresh;
    private RenderGlobal original;
    private int primary = -1;
    private int editFrames;

    public void edited() {
        editFrames = 12;
    }

    public PaneTerrain(Minecraft game) {
        this.game = game;
        vanilla = !Loader.isModLoaded("angelica");
        angelica = vanilla ? null : Angelica.find();
    }

    public void retain(int focused, IntPredicate visible) {
        if (!vanilla) return;
        if (primary < 0 || !visible.test(primary)) primary = focused;
        grids.entrySet()
            .removeIf(entry -> {
                if (entry.getKey() != primary && visible.test(entry.getKey())) return false;
                entry.getValue()
                    .release();
                return true;
            });
    }

    /** Keep grids bound to their cameras even when the user focuses another pane. */
    public void begin(int id) {
        if (!vanilla || id == primary) return;
        Grid grid = grids.computeIfAbsent(id, ignored -> new Grid(game));
        original = grid.bind();
    }

    public void end() {
        if (original == null) return;
        game.renderGlobal = original;
        original = null;
    }

    public void close() {
        end();
        retain(-1, ignored -> false);
        if (parallel) angelica.invalidate();
        parallel = false;
    }

    public void project(WorldViewport scene, boolean split) {
        if (angelica == null) return;
        // Angelica tracks position and rotation, but orthographic zoom changes neither.
        WorldViewport.Frame frame = scene.frame;
        refresh = split || parallel != frame.orthographic
            || frame.orthographic && !lastProjection.equals(frame.projection);
        parallel = frame.orthographic;
        if (!refresh) return;
        if (parallel) {
            for (int i = 0; i < 16; i++) lastProjection.put(i, frame.projection.get(i));
        }
        angelica.update(frame);
    }

    // Normally visibility is consumed next frame. In a split that would be another camera's list.
    public void finishVisibility(boolean focused) {
        // Vanilla normally rebuilds at most two distant sections per pass. Give the focused view
        // a short, bounded catch-up window while the server's block updates arrive.
        if (vanilla && focused && editFrames > 0) {
            editFrames--;
            long start = System.nanoTime();
            for (int pass = 0; pass < 3; pass++) {
                if (game.renderGlobal.updateRenderers(game.renderViewEntity, false)) break;
                if (System.nanoTime() - start >= 2_000_000L) break;
            }
        }
        if (!refresh) return;
        try {
            Object manager = angelica.manager.invoke(angelica.renderer);
            if (manager != null) angelica.finish.invoke(manager);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Could not finish Angelica visibility", e);
        }
    }

    // Celeritas owns a singleton section manager. Refresh its camera inputs before frustum traversal.
    private record Angelica(Object state, Method projection, Method view, Method position, Object renderer,
        Method dirty, Method manager, Method finish) {

        static Angelica find() {
            try {
                Class<?> state = Class.forName("com.gtnewhorizons.angelica.rendering.RenderingState");
                Class<?> renderer = Class
                    .forName("com.gtnewhorizons.angelica.rendering.celeritas.CeleritasWorldRenderer");
                Object instance = renderer.getMethod("getInstanceOrNull")
                    .invoke(null);
                if (instance == null) return null;
                Method manager = renderer.getMethod("getRenderSectionManager");
                return new Angelica(
                    state.getField("INSTANCE")
                        .get(null),
                    state.getMethod("setProjectionMatrix", FloatBuffer.class),
                    state.getMethod("setModelViewMatrix", FloatBuffer.class),
                    state.getMethod("setCameraPosition", double.class, double.class, double.class),
                    instance,
                    renderer.getMethod("scheduleTerrainUpdate"),
                    manager,
                    manager.getReturnType()
                        .getMethod("finishAllGraphUpdates"));
            } catch (ReflectiveOperationException | LinkageError e) {
                Forma.LOG.warn("Could not refresh Angelica terrain for editor views", e);
                return null;
            }
        }

        void update(WorldViewport.Frame frame) {
            try {
                projection.invoke(state, frame.projection);
                view.invoke(state, frame.view);
                position.invoke(state, frame.originX, frame.originY, frame.originZ);
            } catch (ReflectiveOperationException e) {
                throw new IllegalStateException("Could not update the Angelica camera", e);
            }
            invalidate();
        }

        void invalidate() {
            try {
                dirty.invoke(renderer);
            } catch (ReflectiveOperationException e) {
                throw new IllegalStateException("Could not refresh Angelica terrain", e);
            }
        }
    }

    /** Listen to block changes, but leave sounds and particles to the main world listener. */
    private static final class Grid extends RenderGlobal {

        private final Minecraft game;

        Grid(Minecraft game) {
            super(game);
            this.game = game;
            setWorldAndLoadRenderers(game.theWorld);
        }

        // Keep the Grid-to-RenderGlobal assignment here so verifying PaneTerrain doesn't load
        // this vanilla-only class and send its ARB cleanup through Angelica's GL redirector.
        RenderGlobal bind() {
            RenderGlobal previous = game.renderGlobal;
            game.renderGlobal = this;
            return previous;
        }

        void release() {
            setWorldAndLoadRenderers(null);
            net.minecraft.client.renderer.entity.RenderManager.instance.set(game.theWorld);
            deleteAllDisplayLists();
            GLAllocation.deleteDisplayLists(starGLCallList);
            GLAllocation.deleteDisplayLists(displayListEntities);
            if (glOcclusionQueryBase != null) {
                glOcclusionQueryBase.rewind();
                ARBOcclusionQuery.glDeleteQueriesARB(glOcclusionQueryBase);
            }
        }

        @Override
        public void spawnParticle(String name, double x, double y, double z, double dx, double dy, double dz) {}

        @Override
        public void playRecord(String name, int x, int y, int z) {}

        @Override
        public void broadcastSound(int sound, int x, int y, int z, int data) {}

        @Override
        public void playAuxSFX(EntityPlayer player, int sound, int x, int y, int z, int data) {}
    }
}
