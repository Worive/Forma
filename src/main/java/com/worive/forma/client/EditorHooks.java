package com.worive.forma.client;

import java.io.File;
import java.util.List;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiMainMenu;
import net.minecraft.client.resources.IReloadableResourceManager;
import net.minecraft.client.settings.KeyBinding;
import net.minecraft.client.shader.Framebuffer;
import net.minecraft.launchwrapper.Launch;
import net.minecraft.world.IBlockAccess;
import net.minecraft.world.World;
import net.minecraftforge.client.event.DrawBlockHighlightEvent;
import net.minecraftforge.client.event.GuiOpenEvent;
import net.minecraftforge.client.event.GuiScreenEvent;
import net.minecraftforge.client.event.RenderGameOverlayEvent;
import net.minecraftforge.client.event.RenderHandEvent;
import net.minecraftforge.client.event.RenderPlayerEvent;
import net.minecraftforge.client.event.RenderWorldLastEvent;
import net.minecraftforge.common.MinecraftForge;

import org.lwjgl.input.Keyboard;

import com.worive.forma.client.editor.BuildActions;
import com.worive.forma.client.editor.EditorState;
import com.worive.forma.client.editor.Material;
import com.worive.forma.client.editor.ToolPreferences;
import com.worive.forma.client.integrated.IntegratedBuildBackend;
import com.worive.forma.client.integrated.IntegratedWorldSession;
import com.worive.forma.client.render.BlockCatalog;
import com.worive.forma.client.viewport.MoveHiding;

import cpw.mods.fml.client.registry.ClientRegistry;
import cpw.mods.fml.common.FMLCommonHandler;
import cpw.mods.fml.common.Loader;
import cpw.mods.fml.common.eventhandler.EventPriority;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.TickEvent;

public final class EditorHooks {

    private final Minecraft mc = Minecraft.getMinecraft();
    private final KeyBinding toggle = new KeyBinding(
        "key.forma.workspace",
        Keyboard.KEY_RSHIFT,
        "key.categories.forma");
    private World world;
    private int dimension;
    private EditorState state;
    private EditorScreen.Views views;
    private IntegratedWorldSession session;
    private RemoteWorldSession remote;
    private BuildActions builds;
    private EditorWorldControls worldActions;
    private List<Material> materials;
    private GuiButton previewButton;
    private ToolPreferences toolPreferences;

    public static void register() {
        RemoteWorldSession.register();
        EditorHooks hooks = new EditorHooks();
        EditorShortcut.load(
            new File(
                Loader.instance()
                    .getConfigDir(),
                "forma-shortcuts.cfg"));
        hooks.toolPreferences = EditorPreferences.load(
            new File(
                Loader.instance()
                    .getConfigDir(),
                "forma-tools.cfg"));
        ClientRegistry.registerKeyBinding(hooks.toggle);
        MinecraftForge.EVENT_BUS.register(hooks);
        FMLCommonHandler.instance()
            .bus()
            .register(hooks);
        if (hooks.mc.getResourceManager() instanceof IReloadableResourceManager manager) {
            manager.registerReloadListener(resources -> {
                hooks.materials = null;
                com.worive.forma.client.render.MaterialIndex.reload(resources);
                EditorScreen screen = active();
                if (screen != null) screen.reloadAssets();
            });
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void openMenuChild(GuiOpenEvent event) {
        EditorScreen editor = active();
        if (editor != null && mc.theWorld != null && editor.menu.navigate(event.gui)) event.setCanceled(true);
    }

    public static int menuMouse(int original, boolean horizontal) {
        EditorScreen editor = active();
        return editor == null ? original : editor.menu.eventCoordinate(original, horizontal);
    }

    private static EditorScreen active() {
        return Minecraft.getMinecraft().currentScreen instanceof EditorScreen screen ? screen : null;
    }

    public static boolean isWorkspaceOpen() {
        return active() != null;
    }

    public static void beginWorld(float partialTicks) {
        EditorScreen screen = active();
        if (screen != null) screen.beginWorld(partialTicks);
    }

    public static boolean orthographicPass() {
        EditorScreen screen = active();
        return screen != null && screen.orthographicPass();
    }

    public static void finishVisibility() {
        EditorScreen screen = active();
        if (screen != null) screen.finishVisibility();
    }

    public static void projectPanel(float partialTicks) {
        EditorScreen screen = active();
        if (screen != null) screen.project(partialTicks);
    }

    public static void mainFramebufferBound(Framebuffer framebuffer) {
        EditorScreen screen = active();
        if (screen != null && framebuffer == Minecraft.getMinecraft()
            .getFramebuffer()) screen.rebindPanel();
    }

    /** Whether client rendering skips this block because the Move tool is previewing it elsewhere. */
    public static boolean hidesBlock(IBlockAccess access, int x, int y, int z) {
        return MoveHiding.hides(access, x, y, z);
    }

    /** After camera setup, an isolated panel owns the whole world pass. */
    public static boolean drawIsolatedPanel() {
        EditorScreen screen = active();
        if (screen == null || !screen.state().isolated || Minecraft.getMinecraft().gameSettings.anaglyph) return false;
        try {
            screen.drawWorldFeedback();
        } finally {
            screen.restoreViewport();
            Minecraft.getMinecraft().mcProfiler.endSection();
        }
        return true;
    }

    public static void restoreViewport() {
        EditorScreen screen = active();
        if (screen != null) screen.restoreViewport();
    }

    @SubscribeEvent
    @SuppressWarnings("unchecked")
    public void addPreviewButton(GuiScreenEvent.InitGuiEvent.Post event) {
        if (!(event.gui instanceof GuiMainMenu)
            || !Boolean.TRUE.equals(Launch.blackboard.get("fml.deobfuscatedEnvironment"))) return;
        previewButton = new GuiButton(6401, event.gui.width - 132, event.gui.height - 34, 128, 20, "Forma UI Preview");
        event.buttonList.add(previewButton);
    }

    @SubscribeEvent
    public void openPreview(GuiScreenEvent.ActionPerformedEvent.Pre event) {
        if (previewButton == null || event.button != previewButton) return;
        event.setCanceled(true);
        if (materials == null) materials = BlockCatalog.discover();
        mc.displayGuiScreen(new EditorPreviewScreen(mc, event.gui, materials, toggle.getKeyCode(), toolPreferences));
    }

    @SubscribeEvent
    public void tick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        boolean creative = mc.thePlayer != null && mc.thePlayer.capabilities.isCreativeMode;
        if (mc.theWorld != world || world != null && world.provider.dimensionId != dimension
            || state != null && !creative
            || remote != null && (!remote.matchesPlayer() || privateWorld())
            || session != null && !privateWorld()) {
            if (active() != null) mc.displayGuiScreen(null);
            world = mc.theWorld;
            dimension = world == null ? 0 : world.provider.dimensionId;
            state = null;
            if (session != null) session.close();
            if (remote != null) remote.close();
            session = null;
            remote = null;
            builds = null;
            worldActions = null;
        }
        EditorScreen editor = active();
        if (session != null) {
            session.update();
            IntegratedWorldSession
                .views(editor == null || editor.workspace().views.count() == 1 ? List.of() : editor.visibleChunks());
        }
        if (remote != null) {
            remote.update();
            remote.views(editor == null ? List.of() : editor.visibleChunks());
        }
        if (editor != null && builds != null) builds.requestHistory();
        if (worldActions != null) worldActions.update();
        if (!toggle.isPressed() || !creative || world == null || mc.currentScreen != null) return;
        if (materials == null) {
            materials = BlockCatalog.discover();
            if (state != null && state.material != null) {
                Material selected = state.material;
                state.material = materials.stream()
                    .filter(item -> item.registry.equals(selected.registry) && item.metadata == selected.metadata)
                    .findFirst()
                    .orElse(null);
            }
        }
        if (state == null) {
            state = new EditorState();
            views = new EditorScreen.Views();
            if (privateWorld()) {
                session = new IntegratedWorldSession(mc);
                builds = new BuildActions(
                    state,
                    new IntegratedBuildBackend(session, mc.thePlayer.getUniqueID()),
                    world::getHeight,
                    pos -> world.blockExists(pos.x, pos.y, pos.z) && world.isAirBlock(pos.x, pos.y, pos.z));
                worldActions = new EditorWorldControls(session);
            } else {
                remote = new RemoteWorldSession(mc);
                builds = new BuildActions(
                    state,
                    remote,
                    world::getHeight,
                    pos -> world.blockExists(pos.x, pos.y, pos.z) && world.isAirBlock(pos.x, pos.y, pos.z));
                worldActions = new EditorWorldControls(remote);
                remote.update();
            }
        }
        if (state.material == null) {
            state.material = materials.stream()
                .filter(item -> item.registry.equals("minecraft:stonebrick") && item.metadata == 0)
                .findFirst()
                .orElse(materials.isEmpty() ? null : materials.get(0));
        }
        if (mc.getIntegratedServer() != null) EditorViews.bind(
            new File(
                Loader.instance()
                    .getConfigDir(),
                "forma-views.cfg"),
            mc.getIntegratedServer()
                .getFolderName(),
            state.cameraViews);
        if (mc.getIntegratedServer() != null) {
            net.minecraftforge.common.config.Configuration config = new net.minecraftforge.common.config.Configuration(
                new File(
                    Loader.instance()
                        .getConfigDir(),
                    "forma-selections.cfg"));
            config.load();
            net.minecraftforge.common.config.Property regions = config.get(
                "selections",
                mc.getIntegratedServer()
                    .getFolderName() + "_"
                    + mc.thePlayer.dimension,
                new String[0]);
            state.namedSelections.bind(regions.getStringList(), lines -> {
                regions.set(lines);
                config.save();
            });
        }
        mc.displayGuiScreen(
            new EditorScreen(mc, toggle, state, materials, builds, worldActions, toolPreferences, views));
    }

    private boolean privateWorld() {
        return mc.getIntegratedServer() != null && !mc.getIntegratedServer()
            .getPublic();
    }

    @SubscribeEvent
    public void serverTick(TickEvent.ServerTickEvent event) {
        if (event.phase == TickEvent.Phase.END) IntegratedWorldSession.serverTick(active() != null);
    }

    @SubscribeEvent
    public void renderTick(TickEvent.RenderTickEvent event) {
        if (event.phase != TickEvent.Phase.START) return;
        EditorScreen screen = active();
        if (screen != null) screen.prepareFrame(event.renderTickTime);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void worldLast(RenderWorldLastEvent event) {
        EditorScreen screen = active();
        if (screen != null) screen.drawWorldFeedback();
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public void overlay(RenderGameOverlayEvent.Pre event) {
        if (active() != null && event.type == RenderGameOverlayEvent.ElementType.ALL) event.setCanceled(true);
    }

    @SubscribeEvent
    public void hand(RenderHandEvent event) {
        if (active() != null) event.setCanceled(true);
    }

    @SubscribeEvent
    public void player(RenderPlayerEvent.Pre event) {
        if (active() != null && event.entityPlayer == mc.thePlayer && mc.renderViewEntity != mc.thePlayer) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public void outline(DrawBlockHighlightEvent event) {
        if (active() != null) event.setCanceled(true);
    }
}
