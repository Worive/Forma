package com.worive.forma.client.viewport;

import java.nio.FloatBuffer;
import java.nio.IntBuffer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Predicate;
import java.util.function.UnaryOperator;

import net.minecraft.block.Block;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.OpenGlHelper;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.texture.TextureMap;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.init.Blocks;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.AxisAlignedBB;
import net.minecraft.util.IIcon;
import net.minecraft.util.MovingObjectPosition;
import net.minecraft.util.Vec3;
import net.minecraft.world.EnumSkyBlock;
import net.minecraft.world.IWorldAccess;
import net.minecraft.world.World;
import net.minecraft.world.biome.BiomeGenBase;
import net.minecraft.world.chunk.Chunk;
import net.minecraftforge.common.util.ForgeDirection;

import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.EXTBlendColor;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL14;
import org.lwjgl.util.glu.GLU;
import org.lwjgl.util.vector.Matrix4f;

import com.worive.forma.Forma;
import com.worive.forma.client.editor.BlockCounts;
import com.worive.forma.client.editor.ConstructionGuides;
import com.worive.forma.client.editor.EditorState;
import com.worive.forma.client.editor.EditorState.Inspection;
import com.worive.forma.client.editor.EditorState.StackMode;
import com.worive.forma.client.editor.EditorState.Target;
import com.worive.forma.client.editor.Material;
import com.worive.forma.client.editor.SchematicPayload;
import com.worive.forma.client.editor.Tool;
import com.worive.forma.client.render.BlockCatalog;
import com.worive.forma.client.ui.core.Paint;
import com.worive.forma.client.ui.core.Paint.Align;
import com.worive.forma.client.ui.core.Paint.Face;
import com.worive.forma.client.ui.core.Rect;
import com.worive.forma.client.ui.core.ScreenMetrics;
import com.worive.forma.client.viewport.TransformGizmo.AxisGuide;
import com.worive.forma.common.api.BuildRequest;
import com.worive.forma.common.api.BuildRequest.BlockEntities;
import com.worive.forma.common.api.BuildRequest.Entities;
import com.worive.forma.common.api.BuildRequest.PaintStroke;
import com.worive.forma.common.api.BuildRequest.Stack;
import com.worive.forma.common.api.BuildRequest.Vegetation;
import com.worive.forma.common.api.OutputPattern;
import com.worive.forma.common.core.BlockClipboard;
import com.worive.forma.common.core.BlockMask;
import com.worive.forma.common.core.BlockPath;
import com.worive.forma.common.core.BlockPos;
import com.worive.forma.common.core.BlockTransform;
import com.worive.forma.common.core.BlockVariant;
import com.worive.forma.common.core.Brush;
import com.worive.forma.common.core.Brush.FaceBlock;
import com.worive.forma.common.core.Brush.Footprint;
import com.worive.forma.common.core.BuildSection;
import com.worive.forma.common.core.Cuboid;
import com.worive.forma.common.core.LiquidColumn;
import com.worive.forma.common.core.Measure;
import com.worive.forma.common.core.PathDeck;
import com.worive.forma.common.core.PlanSteps;
import com.worive.forma.common.core.Scatter;
import com.worive.forma.common.core.Selection;
import com.worive.forma.common.core.SelectionHull;
import com.worive.forma.common.core.SelectionShapes;
import com.worive.forma.common.core.Shape;
import com.worive.forma.common.core.Shape.Preview;
import com.worive.forma.common.core.Shape.Surface;
import com.worive.forma.common.core.ShapeRepeat;
import com.worive.forma.common.core.Symmetry;
import com.worive.forma.common.core.Terrain;
import com.worive.forma.common.world.BlockOrientation;
import com.worive.forma.common.world.PaintSurface;
import com.worive.forma.common.world.ScatterPlan;
import com.worive.forma.common.world.WorldMask;

public final class WorldViewport {

    // Vanilla rayTraceBlocks gives up after 200 block crossings, so long rays are traced in short segments.
    private static final double TRACE_SEGMENT = 64.0;
    // Previews are compiled once, so these bound the one-time build hitch rather than per-frame cost.
    static final int MAX_MODELED_CLIPBOARD_CELLS = SchematicPayload.MAX_PREVIEW_CELLS;
    private static final int MAX_ENTITY_MARKS = 256;
    // Larger selections are not scanned for a move preview; their moved bounds still show.
    private static final long MAX_MOVE_PREVIEW_VOLUME = 524288;

    /** Every ghost of blocks an edit adds or changes; see docs/VISUAL-LANGUAGE.md. */
    private float opacity() {
        return state.previewOpacity / 100f;
    }

    private final IsolatedSelection isolation = new IsolatedSelection();

    private void drawIsolation() {
        if (!state.isolated) {
            isolation.close();
            return;
        }
        watchWorld();
        GL11.glClearColor(0.09f, 0.10f, 0.12f, 1);
        GL11.glDepthMask(true);
        GL11.glClear(GL11.GL_COLOR_BUFFER_BIT | GL11.GL_DEPTH_BUFFER_BIT);
        GL11.glPushAttrib(GL11.GL_ENABLE_BIT | GL11.GL_COLOR_BUFFER_BIT);
        try {
            GL11.glEnable(GL11.GL_TEXTURE_2D);
            GL11.glEnable(GL11.GL_ALPHA_TEST);
            // Match vanilla's solid pass for cutout textures such as leaves.
            GL11.glAlphaFunc(GL11.GL_GREATER, 0.5f);
            GL11.glEnable(GL11.GL_CULL_FACE);
            GL11.glDisable(GL11.GL_BLEND);
            mc.getTextureManager()
                .bindTexture(TextureMap.locationBlocksTexture);
            if (!isolation.draw(mc.theWorld, state.selection, state.guides.cutaway, frame)) {
                state.isolated = false;
                isolation.close();
            }
            state.isolationLoading = isolation.loading();
        } finally {
            GL11.glPopAttrib();
            GL11.glDepthMask(false);
        }
    }

    private static final float REMOVED_ALPHA = 0.45f;
    private static final int MOVE_SHADOW = 0x5c6168;
    /**
     * Removed and invalid share the hue but never a form: removed is a shell or edge on a block, invalid a keyed box.
     */
    static final int REMOVED = 0xF87171;
    private static final int INVALID = 0xF87171;
    static final int ADD_BOUNDS = 0x4ADE80;
    static final long MAX_REPLACED_SPAN = 1 << 18;
    private static final long HIDE_SETTLE_NANOS = 150_000_000L;
    private static final long MAX_GHOST_COLUMNS = 65536;
    /** What Scatter schematics places copies of, set each frame by the tools. */
    List<BlockClipboard> scatterSources = Collections.emptyList();
    // Block updates for one edit arrive over several ticks, so the preview refreshes once they stop.
    private static final long MOVE_SETTLE_NANOS = 250_000_000L;
    private static final double AXIS_GUIDE_REACH = 4096.0;
    private static final double OFFSET = 0.004;
    private static final int SELECTION_TINT = 0xd97707;
    private static final int SELECTION_EDGE = 0xffb769;
    private static final long BREATH_PERIOD_NANOS = 3_000_000_000L;
    private static final double SELECTION_EDGE_RADIUS = 1.35;
    private static final int PENDING_TINT = 0x0f6e6e;
    static final int PENDING_EDGE = 0x9eedec;
    private static final int TARGET_EDGE = 0xfff4de;
    static final int EDGE_SHADOW = 0x101c25;
    private static final float VOLUME_KEY_ALPHA = 0.35f;
    // Each corner uses xyz bits. Faces follow Minecraft's -Y, +Y, -Z, +Z, -X, +X ordering.
    static final int[][] FACES = { { 0, 1, 5, 4 }, { 2, 6, 7, 3 }, { 0, 2, 3, 1 }, { 4, 5, 7, 6 }, { 0, 4, 6, 2 },
        { 1, 3, 7, 5 } };
    private static final int[] EDGES = { 0, 1, 1, 3, 3, 2, 2, 0, 4, 5, 5, 7, 7, 6, 6, 4, 0, 4, 1, 5, 2, 6, 3, 7 };
    static final float[] SHADE = { 0.55f, 1.0f, 0.80f, 0.80f, 0.68f, 0.68f };

    private final Minecraft mc;
    private final EditorState state;
    private List<SelectionHull> hulls;
    private Selection hullSelection;
    private long hullRevision;
    private BlockPos hullOffset;
    private BlockTransform hullTurn;

    // Retain the last projection of each tab for picking before its next render.
    static final class Frame {

        final FloatBuffer projection = BufferUtils.createFloatBuffer(16);
        final FloatBuffer view = BufferUtils.createFloatBuffer(16);
        private final Matrix4f inverseView = new Matrix4f();
        private final IntBuffer area = BufferUtils.createIntBuffer(16);
        private final FloatBuffer near = BufferUtils.createFloatBuffer(3);
        private final FloatBuffer far = BufferUtils.createFloatBuffer(3);
        private Rect panel = Rect.EMPTY;
        private double focalPixels;
        boolean orthographic;
        private double orthoDistance = 16;
        double originX;
        double originY;
        double originZ;
        private boolean hasCameraPosition;
        private boolean live;
    }

    Frame frame = new Frame();

    Vec3 centerHit() {
        Rect panel = frame.panel;
        return pickPoint(panel.x + panel.width / 2, panel.y + panel.height / 2);
    }

    private AxisAlignedBB hoverBounds;
    private int hoverSide;
    private Preview shapePreview;
    private BlockPos shapePoint;
    private BlockPos surfacePin;
    private int shapeList;
    private Preview compiledShape;
    private IIcon[] compiledSprites;
    private int compiledOpacity;
    private Shape shapeSettings;
    private BuildSection previewSection;
    private ShapeRepeat previewRepeat;
    private BlockTransform previewShapeTurn;
    private SelectionHull polygonHull;
    private List<Cuboid> polygonBoxes = List.of();
    private BlockPath pathSettings;
    private PathDeck pathDeck;
    private BlockClipboard pathSource;
    private int arraySpacing;
    private boolean followPath;
    private EditorState.PathStyle copyStyle;
    private Material deckEdge;
    private BlockMask deckMask;
    private long deckMaskTick;
    private List<EditorState.PathPin> pathPins;
    private Material shapeMaterial;
    private Material previewTrim;
    private IIcon[] trimSprites;
    private Set<BlockPos> trimCells = Set.of();
    /** Placement cells rendered as actual block models when the surface preview cannot show them faithfully. */
    private Map<BlockPos, BlockVariant> shapeGhost;
    private Symmetry shapeSymmetry;
    private long shapeSelectionRevision;
    private PaintHover paintHover;
    private List<FaceBlock> paintHoverFaces = Collections.emptyList();
    private Material checkedMaterial;
    private boolean checkedPaintMaterial;
    private int paintColor;
    private IIcon[] sprites;
    private PlacementPreview placement;
    private Object targetKey;
    private long targetTick;
    private TargetPreview targetScan;
    private TargetPreview.SculptTerrain sculptTerrain;
    private boolean targetLimited;
    private TargetPreview.Changes targetChanges = TargetPreview.Changes.EMPTY;
    private EditorState.Impact targetImpact;
    private EditorState.PreviewMaterials targetMaterials;
    private String targetStatus;
    private boolean targetExact;
    private boolean invalidPart;
    private boolean browsingOutput;
    private Ghost targetGhost;
    private final FillDifference roleHighlight = new FillDifference();
    private Object highlighted;
    private int highlightedCount;
    private BlockVariant highlightedSource;
    private final FillDifference difference = new FillDifference();
    private final RegionErasePreview regionErase = new RegionErasePreview();
    private boolean eraseWholeRegion;
    private Object ghostKey;
    private VegetationTerrain vegetationTerrain;
    private Map<BlockPos, BlockVariant> ghostCells = Collections.emptyMap();
    private Ghost ghost;
    private StackPreviewKey stackKey;
    private Map<BlockPos, BlockVariant> stackChanges = Map.of();
    private Ghost stackGhost;
    private Set<BlockPos> stackClears = Set.of();
    private BlockClipboard moving;
    private BlockPos movingFrom;
    private long movingRevision;
    private int shadowList = -1;
    private Object shadowKey;
    private final Map<Object, Replaced> replacedLists = new HashMap<>();
    private final Set<Object> replacedUsed = new HashSet<>();
    // Null when a placement was added or removed. Shape revisions replace their air set as a whole.
    private Set<BlockPos> revisionAirSeen;
    private Set<BlockPos> overwrittenSeen = Collections.emptySet();
    private long overwrittenSince;
    // The moving blocks after the pending turn and mirror, and the corner they are drawn from.
    private BlockClipboard turned;
    private BlockTransform turnedBy;
    private BlockPos turnedFrom;
    private Cuboid movingSpan;
    private Cuboid dragSource;
    // The pasted clipboard after the pending turn and mirror.
    private BlockClipboard pasteSource;
    private BlockClipboard pasteTurned;
    private BlockTransform pasteTurnedBy;
    private PastePreview paste;
    private long pasteRefresh;
    private boolean movingUnloaded;
    private List<Cuboid> movingBoxes;
    private int[] movingIds;
    private boolean movingStale;
    private long movingChanged;
    private World watchedWorld;
    private final IWorldAccess sourceWatch = new SourceWatch();
    private List<BlockPos> measurePins = List.of();

    ConstructionGuides.Aim magneticAim(ConstructionGuides.Face face, BlockPos point, Cuboid relative) {
        var world = mc.theWorld;
        int x = point.x - (face.normal() == 0 ? face.sign() : 0);
        int y = point.y - (face.normal() == 1 ? face.sign() : 0);
        int z = point.z - (face.normal() == 2 ? face.sign() : 0);
        if (world == null || y < 0 || y >= world.getHeight() || !loadedColumn(world, x, z))
            return state.guides.align(face, point, relative, state.selection.activeBox());
        Block material = world.getBlock(x, y, z);
        int meta = world.getBlockMetadata(x, y, z);
        return state.guides.magnetic(face, point, relative, state.selection.activeBox(), p -> {
            if (p.y < 0 || p.y >= world.getHeight() || !loadedColumn(world, p.x, p.z)) return null;
            return world.getBlock(p.x, p.y, p.z) == material && world.getBlockMetadata(p.x, p.y, p.z) == meta;
        });
    }

    public WorldViewport(Minecraft mc, EditorState state) {
        this.mc = mc;
        this.state = state;
    }

    public void project(ScreenMetrics screen, Rect logicalPanel, float partialTicks, boolean centered, boolean split) {
        // Give the terrain renderer this frame to rebuild hidden cells when switching to Show original.
        if (state.original) MoveHiding.clear();
        frame.panel = screen.framebuffer(logicalPanel);
        frame.live = frame.panel.width > 0 && frame.panel.height > 0 && mc.renderViewEntity != null;
        if (!frame.live) {
            frame.focalPixels = 0;
            return;
        }

        applyViewport();
        GL11.glMatrixMode(GL11.GL_PROJECTION);
        GL11.glGetFloat(GL11.GL_PROJECTION_MATRIX, frame.projection);
        double anchorX = centered ? frame.panel.x + frame.panel.width / 2.0
            : ViewportProjection.anchor(screen.pixelsWide, frame.panel.x, frame.panel.width);
        double anchorY = centered ? frame.panel.y + frame.panel.height / 2.0
            : ViewportProjection.anchor(screen.pixelsHigh, frame.panel.y, frame.panel.height);
        frame.focalPixels = frame.projection.get(5) * screen.pixelsHigh / 2.0;
        float xScale = (float) ViewportProjection.horizontalScale(screen, frame.panel);
        float yScale = (float) ViewportProjection.verticalScale(screen, frame.panel);
        if (split) {
            // Preserve vertical field of view instead of cropping a tiny slice of the main camera.
            double scale = (double) frame.panel.height / screen.pixelsHigh;
            frame.focalPixels *= scale;
            xScale *= scale;
            yScale = 1;
        }
        frame.orthographic = state.guides.orthographic;
        if (frame.orthographic) {
            // Keep a constant clip W so handles retain their pixel size and picking uses the same inverse.
            float distance = (float) frame.orthoDistance;
            // Parallel rays enter from outside the scene. Clipping at the eye cuts diagonally
            // through nearby terrain when the camera is low or zoomed out.
            float extent = Math.max(256, mc.gameSettings.renderDistanceChunks * 32 + 64);
            float horizontal = frame.projection.get(0), vertical = frame.projection.get(5);
            for (int i = 0; i < 16; i++) frame.projection.put(i, 0);
            frame.projection.put(0, horizontal)
                .put(5, vertical)
                .put(10, -distance / extent)
                .put(15, distance);
        }
        float xOffset = ViewportProjection.offset(anchorX, frame.panel.x, frame.panel.width);
        float yOffset = ViewportProjection.offset(anchorY, frame.panel.y, frame.panel.height);
        // Apply the crop in clip space so the scene and the unprojected cursor use the same matrix.
        for (int column = 0; column < 16; column += 4) {
            float w = frame.projection.get(column + 3);
            frame.projection.put(column, xScale * frame.projection.get(column) + xOffset * w);
            frame.projection.put(column + 1, yScale * frame.projection.get(column + 1) + yOffset * w);
        }
        GL11.glLoadMatrix(frame.projection);
        GL11.glMatrixMode(GL11.GL_MODELVIEW);
        GL11.glGetFloat(GL11.GL_MODELVIEW_MATRIX, frame.view);
        frame.inverseView.load(frame.view);
        frame.view.rewind();
        frame.hasCameraPosition = Matrix4f.invert(frame.inverseView, frame.inverseView) != null;
        frame.area.put(0, frame.panel.x)
            .put(1, frame.panel.y)
            .put(2, frame.panel.width)
            .put(3, frame.panel.height);

        EntityLivingBase camera = mc.renderViewEntity;
        frame.originX = interpolate(camera.lastTickPosX, camera.posX, partialTicks);
        frame.originY = interpolate(camera.lastTickPosY, camera.posY, partialTicks);
        frame.originZ = interpolate(camera.lastTickPosZ, camera.posZ, partialTicks);
    }

    record ProjectedPoint(double x, double y, double w, float depth) {}

    ProjectedPoint projectPoint(double x, double y, double z) {
        return projectPoint(x, y, z, true);
    }

    ProjectedPoint projectGizmoVertex(double x, double y, double z) {
        // The marker pivot is already depth-clipped. Its overlay can straddle the near plane.
        return projectPoint(x, y, z, false);
    }

    double[] gizmoAxisSteps(Vec3 pivot, double size) {
        // The inverse view maps the eye to world coordinates relative to the render origin.
        if (state.guides.orthographic) return new double[] { Math.copySign(size, frame.view.get(2)),
            Math.copySign(size, frame.view.get(6)), Math.copySign(size, frame.view.get(10)) };
        double dx = frame.hasCameraPosition ? frame.originX + frame.inverseView.m30 - pivot.xCoord : 0;
        double dy = frame.hasCameraPosition ? frame.originY + frame.inverseView.m31 - pivot.yCoord : 0;
        double dz = frame.hasCameraPosition ? frame.originZ + frame.inverseView.m32 - pivot.zCoord : 0;
        return new double[] { Math.copySign(size, dx == 0 ? frame.view.get(2) : dx),
            Math.copySign(size, dy == 0 ? frame.view.get(6) : dy),
            Math.copySign(size, dz == 0 ? frame.view.get(10) : dz) };
    }

    private ProjectedPoint projectPoint(double x, double y, double z, boolean clipDepth) {
        if (!frame.live) return null;
        x -= frame.originX;
        y -= frame.originY;
        z -= frame.originZ;
        double vx = transform(frame.view, 0, x, y, z);
        double vy = transform(frame.view, 1, x, y, z);
        double vz = transform(frame.view, 2, x, y, z);
        double w = transform(frame.projection, 3, vx, vy, vz);
        double depth = transform(frame.projection, 2, vx, vy, vz);
        if (w <= 0 || clipDepth && (depth < -w || depth > w)) return null;
        return new ProjectedPoint(
            frame.panel.x + (1 + transform(frame.projection, 0, vx, vy, vz) / w) * frame.panel.width / 2,
            frame.panel.y + (1 + transform(frame.projection, 1, vx, vy, vz) / w) * frame.panel.height / 2,
            w,
            (float) ((depth / w + 1) / 2));
    }

    Vec3 unprojectPoint(int x, int y, float depth) {
        if (!frame.live
            || !GLU.gluUnProject(x + 0.5f, y + 0.5f, depth, frame.view, frame.projection, frame.area, frame.near))
            return null;
        return Vec3.createVectorHelper(
            frame.originX + frame.near.get(0),
            frame.originY + frame.near.get(1),
            frame.originZ + frame.near.get(2));
    }

    private static double transform(FloatBuffer matrix, int row, double x, double y, double z) {
        return matrix.get(row) * x + matrix.get(row + 4) * y + matrix.get(row + 8) * z + matrix.get(row + 12);
    }

    public double focalPixels() {
        return frame.focalPixels;
    }

    double frameDistance(double radius) {
        double distance = ViewportProjection.frameDistance(radius, frame.panel, frame.focalPixels);
        if (state.guides.orthographic) frame.orthoDistance = Math
            .max(0.65, radius * frame.focalPixels / Math.max(1, 0.4 * Math.min(frame.panel.width, frame.panel.height)));
        return distance;
    }

    double panScale(double depth) {
        return (state.guides.orthographic ? frame.orthoDistance : Math.max(0.1, depth)) / frame.focalPixels;
    }

    boolean zoomOrtho(int steps) {
        if (!state.guides.orthographic) return false;
        frame.orthoDistance = Math.max(0.65, Math.min(2048, frame.orthoDistance * Math.pow(1.18, -steps)));
        return true;
    }

    public void applyViewport() {
        if (frame.live) GL11.glViewport(frame.panel.x, frame.panel.y, frame.panel.width, frame.panel.height);
    }

    private static double interpolate(double previous, double current, float t) {
        return previous + (current - previous) * t;
    }

    BlockPos onPlane(ConstructionGuides.Face plane, int x, int y) {
        if (!frame.panel.contains(x, y)) return null;
        Vec3 near = unprojectPoint(x, y, 0);
        Vec3 far = unprojectPoint(x, y, 0.999f);
        if (near == null || far == null) return null;
        return plane.project(
            near.xCoord,
            near.yCoord,
            near.zCoord,
            far.xCoord - near.xCoord,
            far.yCoord - near.yCoord,
            far.zCoord - near.zCoord,
            mc.theWorld.getHeight(),
            mc.gameSettings.renderDistanceChunks * 16.0 + 16.0);
    }

    public BlockPos pick(int x, int y) {
        return blockPosition(traceBlock(x, y));
    }

    static BlockPos blockPosition(MovingObjectPosition hit) {
        return hit == null ? null : new BlockPos(hit.blockX, hit.blockY, hit.blockZ);
    }

    BlockPos pickPlacement(int x, int y) {
        return adjacentPosition(traceBlock(x, y));
    }

    static BlockPos adjacentPosition(MovingObjectPosition hit) {
        if (hit == null) return null;
        ForgeDirection face = ForgeDirection.getOrientation(hit.sideHit);
        return new BlockPos(hit.blockX + face.offsetX, hit.blockY + face.offsetY, hit.blockZ + face.offsetZ);
    }

    Vec3 pickPoint(int x, int y) {
        MovingObjectPosition hit = traceBlock(x, y);
        return hit == null ? null : hit.hitVec;
    }

    public MovingObjectPosition traceBlock(int x, int y) {
        if (!frame.live || !frame.panel.contains(x, y) || mc.theWorld == null) return null;
        if (!GLU.gluUnProject(x + 0.5f, y + 0.5f, 0, frame.view, frame.projection, frame.area, frame.near)
            || !GLU.gluUnProject(x + 0.5f, y + 0.5f, 1, frame.view, frame.projection, frame.area, frame.far))
            return null;

        Vec3 ray = Vec3.createVectorHelper(
            frame.far.get(0) - frame.near.get(0),
            frame.far.get(1) - frame.near.get(1),
            frame.far.get(2) - frame.near.get(2));
        Vec3 direction = ray.normalize();
        if (!Double.isFinite(direction.xCoord) || direction.lengthVector() == 0) return null;
        double x0 = frame.originX + frame.near.get(0), y0 = frame.originY + frame.near.get(1),
            z0 = frame.originZ + frame.near.get(2);
        // Use the last rendered matrix even if the user just switched projection.
        double reach = frame.orthographic ? ray.lengthVector() : mc.gameSettings.renderDistanceChunks * 16.0 + 16.0;
        if (state.isolated) return isolation.trace(x0, y0, z0, direction, reach);
        for (double from = 0; from < reach; from += TRACE_SEGMENT) {
            double to = Math.min(reach, from + TRACE_SEGMENT);
            // rayTraceBlocks mutates its start vector, so each segment gets fresh ones.
            MovingObjectPosition hit = mc.theWorld.rayTraceBlocks(
                Vec3.createVectorHelper(
                    x0 + direction.xCoord * from,
                    y0 + direction.yCoord * from,
                    z0 + direction.zCoord * from),
                Vec3.createVectorHelper(
                    x0 + direction.xCoord * to,
                    y0 + direction.yCoord * to,
                    z0 + direction.zCoord * to),
                state.tool == Tool.INSPECT);
            if (hit != null) {
                if (hit.typeOfHit != MovingObjectPosition.MovingObjectType.BLOCK) return null;
                return hit;
            }
        }
        return null;
    }

    public void inspect(MovingObjectPosition hit) {
        World world = mc.theWorld;
        BlockPos point = blockPosition(hit);
        inspectHover(world, hit, point);
        if (state.tool == Tool.INSPECT) {
            state.inspection = inspectDetails(world, state.editPin == null ? point : state.editPin);
        }
    }

    private void inspectHover(World world, MovingObjectPosition hit, BlockPos point) {
        if (point == null || world == null) {
            state.target = null;
            hoverBounds = null;
            return;
        }
        hoverSide = hit.sideHit;
        Block block = world.getBlock(point.x, point.y, point.z);
        int metadata = world.getBlockMetadata(point.x, point.y, point.z);
        state.target = readTarget(point, block, metadata, state.target);
        try {
            block.setBlockBoundsBasedOnState(world, point.x, point.y, point.z);
            hoverBounds = block.getSelectedBoundingBoxFromPool(world, point.x, point.y, point.z);
        } catch (RuntimeException | LinkageError exception) {
            hoverBounds = null;
        }
        if (hoverBounds == null) hoverBounds = AxisAlignedBB
            .getBoundingBox(point.x, point.y, point.z, point.x + 1, point.y + 1, point.z + 1);
    }

    private Inspection inspectDetails(World world, BlockPos point) {
        if (world == null || point == null || point.y < 0 || point.y >= world.getHeight()) return null;
        // The client provider returns a blank chunk while the real one is unavailable.
        Chunk chunk = world.getChunkFromBlockCoords(point.x, point.z);
        if (chunk.isEmpty()) return null;
        int x = point.x & 15;
        int z = point.z & 15;
        Block block = chunk.getBlock(x, point.y, z);
        int metadata = chunk.getBlockMetadata(x, point.y, z);
        Target previous = state.inspection == null ? state.target : state.inspection.target();
        Target target = readTarget(point, block, metadata, previous);
        TileEntity tile = chunk.getTileEntityUnsafe(x, point.y, z);
        BiomeGenBase biome = world.getBiomeGenForCoords(point.x, point.z);
        return new Inspection(
            GregTechBlockName.identify(target, tile),
            world.provider.dimensionId,
            biome.biomeName + " (#" + biome.biomeID + ")",
            chunk.getSavedLightValue(EnumSkyBlock.Block, x, point.y, z),
            world.provider.hasNoSky ? 0 : chunk.getSavedLightValue(EnumSkyBlock.Sky, x, point.y, z),
            tile == null ? block.hasTileEntity(metadata) ? "Unavailable" : ""
                : tile.getClass()
                    .getName(),
            state.editPin == null ? null : GregTechBlockName.bounds(target, tile, world.getHeight()),
            world.getHeight());
    }

    private static Target readTarget(BlockPos point, Block block, int metadata, Target previous) {
        String registry = String.valueOf(Block.blockRegistry.getNameForObject(block));
        if (previous != null && point.equals(previous.position)
            && metadata == previous.metadata
            && registry.equals(previous.registry)) return previous;
        Item item = Item.getItemFromBlock(block);
        return new Target(
            point,
            BlockCatalog
                .displayName(block, item == null ? null : new ItemStack(item, 1, block.damageDropped(metadata))),
            registry,
            metadata);
    }

    /** Show pin positions including the preview of a drag in progress. */
    void inspectMeasure(List<BlockPos> pins) {
        measurePins = pins;
    }

    public void drawLabels(Paint paint, ScreenMetrics screen) {
        if (!frame.live) return;
        if (state.tool == Tool.SHAPE && state.pathMode) {
            for (int i = 0; i < state.pathPoints.size(); i++) {
                BlockPos pin = state.pathPoints.get(i)
                    .pos();
                ProjectedPoint cube = projectPoint(pin.x + 0.5, pin.y + 0.5, pin.z + 0.5);
                worldLabel(paint, screen, state.pathPinLabel(i), cube, -23);
            }
        } else if (state.tool == Tool.POLYGON) {
            for (int i = 0; i < state.polygon.size(); i++) pinLabel(paint, screen, state.polygon.get(i), i);
        }
        for (int i = 1; i < measurePins.size(); i++) {
            BlockPos a = measurePins.get(i - 1);
            BlockPos b = measurePins.get(i);
            worldLabel(
                paint,
                screen,
                Measure.blocks(Measure.distance(a, b)),
                (a.x + b.x + 1) / 2.0,
                (a.y + b.y + 1) / 2.0,
                (a.z + b.z + 1) / 2.0);
        }
    }

    private void pinLabel(Paint paint, ScreenMetrics screen, BlockPos pin, int index) {
        ProjectedPoint point = projectPoint(pin.x + 0.5, pin.y + 1.15, pin.z + 0.5);
        worldLabel(paint, screen, Integer.toString(index + 1), point, -14);
    }

    private void worldLabel(Paint paint, ScreenMetrics screen, String text, double x, double y, double z) {
        worldLabel(paint, screen, text, projectPoint(x, y, z), 0);
    }

    private void worldLabel(Paint paint, ScreenMetrics screen, String text, ProjectedPoint point, int offsetY) {
        if (point == null) return;
        int width = paint.measure(text, Face.SMALL) + 10;
        int left = screen.logicalX((int) Math.floor(point.x())) - width / 2;
        int top = screen.logicalY((int) Math.floor(point.y())) - Paint.LABEL_HEIGHT / 2 + offsetY;
        Rect bounds = new Rect(left, top, width, Paint.LABEL_HEIGHT);
        paint.fill(bounds, 0xc0101c25);
        paint.label(text, bounds, 0xff000000 | PENDING_EDGE, Face.SMALL, Align.CENTER);
    }

    void inspectShape(BlockPos point, Material material, Material trim, BuildSection section) {
        pathSettings = null;
        state.repeatPreviewProblem = point == null ? "" : state.repeatProblem(point, mc.theWorld.getHeight());
        if (point == null || !state.repeatPreviewProblem.isEmpty() || state.shapeConflict != null) {
            shapePreview = null;
            if (highlightedSource != null) {
                roleHighlight.invalidate();
                highlighted = null;
                highlightedSource = null;
            }
            previewSection = null;
            shapeGhost = null;
            closeShape();
            state.mirroredShapeTooLarge = false;
            state.affected = 0;
            return;
        }
        long revision = state.clipsShape() ? state.selection.revision() : -1;
        if (state.editingSection()) material = null;
        boolean changed = previewTrim != trim
            || previewSection != section
                && (previewSection == null || section == null || section.source() != previewSection.source())
            || trim != null && shapeMaterial != material && !point.equals(surfacePin)
            || shapePreview == null
            || !state.shape.equals(shapeSettings)
            || !state.shapeRepeat.equals(previewRepeat)
            || !state.shapeTurn.equals(previewShapeTurn)
            || revision != shapeSelectionRevision
            || !state.symmetry.equals(shapeSymmetry);
        updateMaterial(material, false);
        if (changed || previewSection != section || !point.equals(shapePoint) || shapeMaterial != material) {
            if (changed || !point.equals(shapePoint) && !canTranslateShape(point)) {
                shapePreview = shapePreview(point);
                surfacePin = point;
                trimCells = trim == null || shapePreview.count() == 0 ? Set.of()
                    : state.trimBlocks(point, mc.theWorld.getHeight());
                previewTrim = trim;
                trimSprites = null;
                if (trim != null && trim.icon instanceof BlockCatalog.Icon icon) {
                    try {
                        trimSprites = icons(icon.block, trim.metadata, false);
                    } catch (RuntimeException | LinkageError error) {
                        Forma.LOG.debug("Could not read trim faces for {}", trim.registry, error);
                    }
                }
            }
            shapeGhost = null;
            if (section != null) {
                int height = mc.theWorld.getHeight();
                shapeGhost = section == state.section() ? state.sectionCells(point, height)
                    : section.cells(point, state.shapeRepeat, height, BuildRequest.PlaceShape.MAX_REVISION_CELLS);
            } else if ((sprites == null || trim != null && trimSprites == null) && material != null
                && shapePreview.count() > 0
                && shapePreview.count() <= MAX_MODELED_CLIPBOARD_CELLS) {
                    Map<BlockPos, BlockVariant> modeled = new LinkedHashMap<>();
                    BlockVariant block = material.block();
                    BlockVariant accent = trim == null ? block : trim.block();
                    for (BlockPos cell : state.shapeBlocks(point, mc.theWorld.getHeight()))
                        modeled.put(cell, trimCells.contains(cell) ? accent : block);
                    shapeGhost = modeled;
                }
            shapeMaterial = material;
            shapePoint = point;
            shapeSettings = state.shape;
            previewSection = section;
            previewRepeat = state.shapeRepeat;
            previewShapeTurn = state.shapeTurn;
            shapeSelectionRevision = revision;
            shapeSymmetry = state.symmetry;
        }
        state.affected = shapePreview.count();
    }

    /** Reuse the surface while dragging only when the old and new pin give identical local cells. */
    private boolean canTranslateShape(BlockPos point) {
        if (state.editingSection() || previewTrim != null && (sprites == null || trimSprites == null)) return false;
        if (state.shapeLimit()
            .count() != 0 || state.symmetry.active()
            || !state.shapeTurn.identity()) return false;
        if (point.y == surfacePin.y) return true;
        Cuboid before = state.shape.bounds(surfacePin);
        Cuboid after = state.shape.bounds(point);
        return Math.min(before.min.y, after.min.y) >= 0
            && Math.max(before.max.y, after.max.y) < mc.theWorld.getHeight();
    }

    void inspectPath(Material candidate) {
        surfacePin = null;
        previewSection = null;
        previewTrim = null;
        trimSprites = null;
        trimCells = Set.of();
        shapeSettings = null;
        Material material = candidate == null ? state.material : candidate;
        long revision = state.clipsShape() ? state.selection.revision() : -1;
        BlockMask mask = state.deck == null && state.path.surface() == null && !state.copyPath() ? null : state.mask();
        long maskTick = !state.needsPathPreview() ? 0 : mc.theWorld.getTotalWorldTime() / 10;
        BlockClipboard source = state.copyPath() ? state.pathSource : null;
        if (shapePreview == null || pathPins != state.pathPoints
            || !state.path.equals(pathSettings)
            || !Objects.equals(pathDeck, state.deck)
            || pathSource != source
            || copyStyle != state.copyStyle
            || arraySpacing != state.arraySpacing
            || followPath != state.followPath
            || deckEdge != state.deckEdge
            || !Objects.equals(deckMask, mask)
            || deckMaskTick != maskTick
            || shapeMaterial != material
            || revision != shapeSelectionRevision
            || !state.symmetry.equals(shapeSymmetry)) {
            Map<BlockPos, BlockVariant> cells = state.pathCells(mc.theWorld.getHeight());
            state.mirroredShapeTooLarge = cells == null;
            if (cells == null) cells = Map.of();
            state.previewMaskedDeck(null);
            if (state.needsPathPreview() && !state.mirroredShapeTooLarge) {
                boolean loaded = cells.keySet()
                    .stream()
                    .noneMatch(
                        pos -> mc.theWorld.getChunkFromBlockCoords(pos.x, pos.z)
                            .isEmpty());
                if (loaded && state.supportedDeck() && !state.symmetry.active()) {
                    state.deck.addPiers(
                        state.path.centerline(state.pathGeometry()),
                        cells,
                        state.shapeLimit(),
                        pos -> mc.theWorld.isAirBlock(pos.x, pos.y, pos.z) || mc.theWorld.getBlock(pos.x, pos.y, pos.z)
                            .getMaterial() == net.minecraft.block.material.Material.water);
                }
                if (mask != null) cells.keySet()
                    .removeIf(pos -> !maskAllows(mask, pos));
                if (loaded) state.previewMaskedDeck(cells);
            }
            shapePreview = Shape.previewCells(new ArrayList<>(cells.keySet()));
            shapeGhost = null;
            if (cells.size() <= MAX_MODELED_CLIPBOARD_CELLS) {
                if (candidate != null && !state.copyPath()) {
                    // The picker offers this only for a plain, single-material path. Keep placement cells intact.
                    shapeGhost = new LinkedHashMap<>();
                    BlockVariant block = candidate.block();
                    for (BlockPos cell : cells.keySet()) shapeGhost.put(cell, block);
                } else if (cells.values()
                    .stream()
                    .anyMatch(Objects::nonNull)) shapeGhost = withBlocks(cells);
            }
            pathPins = state.pathPoints;
            pathSettings = state.path;
            pathDeck = state.deck;
            copyStyle = state.copyStyle;
            pathSource = source;
            arraySpacing = state.arraySpacing;
            followPath = state.followPath;
            deckEdge = state.deckEdge;
            deckMask = mask;
            deckMaskTick = maskTick;
            shapeMaterial = material;
            shapeSelectionRevision = revision;
            shapeSymmetry = state.symmetry;
        }
        updateMaterial(material, false);
        state.affected = shapePreview.count();
    }

    private static Map<BlockPos, BlockVariant> withBlocks(Map<BlockPos, BlockVariant> cells) {
        Map<BlockPos, BlockVariant> placed = new LinkedHashMap<>();
        cells.forEach((cell, block) -> { if (block != null) placed.put(cell, block); });
        return placed;
    }

    private Preview shapePreview(BlockPos point) {
        int height = mc.theWorld.getHeight();
        if (state.groupingShape() || state.symmetry.active() || !state.shapeTurn.identity()) {
            List<BlockPos> blocks = state.shapeBlocks(point, height);
            state.mirroredShapeTooLarge = blocks == null;
            return blocks == null ? new Preview(0, List.of()) : Shape.previewCells(blocks);
        }
        state.mirroredShapeTooLarge = false;
        return state.shape.preview(point, state.shapeLimit(), height);
    }

    private void updateMaterial(Material material, boolean painting) {
        if (checkedMaterial == material && checkedPaintMaterial == painting) return;
        checkedMaterial = material;
        checkedPaintMaterial = painting;
        sprites = null;
        paintColor = 0xffffff;
        if (checkedMaterial == null || !(checkedMaterial.icon instanceof BlockCatalog.Icon icon)) return;
        try {
            if (painting) paintColor = icon.block.getRenderColor(checkedMaterial.metadata);
            sprites = icons(icon.block, checkedMaterial.metadata, painting);
        } catch (RuntimeException | LinkageError exception) {
            Forma.LOG.debug("Could not read material faces for {}", checkedMaterial.registry, exception);
        }
    }

    private static IIcon[] icons(Block block, int metadata, boolean painting) {
        if (!painting && (block.getRenderType() != 0 || !block.renderAsNormalBlock())) return null;
        IIcon[] result = new IIcon[6];
        for (int side = 0; side < result.length; side++) {
            result[side] = block.getIcon(side, metadata);
            if (result[side] == null) return null;
        }
        return result;
    }

    public void invalidateTextures() {
        isolation.close();
        closeShape();
        closePlacement();
        roleHighlight.close();
        highlighted = null;
        difference.close();
        checkedMaterial = null;
        previewTrim = null;
        shapeSettings = null;
        trimCells = Set.of();
        trimSprites = null;
        sprites = null;
    }

    List<FaceBlock> hoverPaintFaces(BlockPos point) {
        if (point == null || mc.theWorld == null) {
            state.mirroredStrokeTooLarge = false;
            return Collections.emptyList();
        }
        Symmetry symmetry = state.tool.supportsSymmetry() ? state.symmetry : Symmetry.OFF;
        boolean buried = state.tool == Tool.PAINT && state.paintBuried;
        PaintHover hover = new PaintHover(
            point,
            state.brushSize,
            state.brushFootprint,
            state.selection.revision(),
            state.tool == Tool.PAINT && state.paintVolume ? 0 : mc.theWorld.getTotalWorldTime(),
            symmetry,
            buried,
            state.sculptProfile(),
            state.tool == Tool.PAINT && state.paintVolume);
        if (!hover.equals(paintHover)) {
            paintHoverFaces = paintFaces(point, null, buried);
            paintHover = hover;
        }
        state.mirroredStrokeTooLarge = paintHoverFaces.size() > PaintStroke.MAX_BLOCKS;
        return state.mirroredStrokeTooLarge ? Collections.emptyList() : paintHoverFaces;
    }

    List<FaceBlock> paintFaces(BlockPos point, BlockPos previous, boolean includeBuried) {
        Symmetry symmetry = state.tool.supportsSymmetry() ? state.symmetry : Symmetry.OFF;
        return Brush.preview(
            point,
            previous,
            state.brushSize,
            state.brushFootprint,
            includeBuried,
            state.selection,
            new PaintSurface(mc.theWorld),
            symmetry,
            symmetry.active() ? PaintStroke.MAX_BLOCKS + 1 : Integer.MAX_VALUE,
            state.sculptProfile(),
            state.tool == Tool.PAINT && state.paintVolume);
    }

    public Set<BlockVariant> partsAt(BlockPos pos) {
        return PartPreview.materials(mc.theWorld, pos);
    }

    /** Whether the mask accepts the loaded client block at a position. */
    public boolean maskAllows(BlockMask mask, BlockPos pos) {
        return mc.theWorld != null && WorldMask.allows(mc.theWorld, mask, pos);
    }

    /** Reads the client world, which holds the same loaded blocks the editor displays. */
    Set<BlockPos> connectedMatches(Set<BlockPos> seeds, int range, int gap) {
        World world = mc.theWorld;
        Predicate<BlockPos> loaded = pos -> pos.y >= 0 && pos.y < world.getHeight()
            && world.blockExists(pos.x, pos.y, pos.z);
        Map<Block, Set<Integer>> samples = new HashMap<>();
        for (BlockPos seed : seeds) {
            if (loaded.test(seed)) samples.computeIfAbsent(world.getBlock(seed.x, seed.y, seed.z), b -> new HashSet<>())
                .add(world.getBlockMetadata(seed.x, seed.y, seed.z));
        }
        return SelectionShapes.connected(seeds, range, pos -> {
            if (!loaded.test(pos)) return false;
            Block other = world.getBlock(pos.x, pos.y, pos.z);
            return state.wandMatch.matches(
                samples,
                other,
                world.getBlockMetadata(pos.x, pos.y, pos.z),
                other.isAir(world, pos.x, pos.y, pos.z),
                other.getMaterial()
                    .isSolid());
        },
            pos -> loaded.test(pos) && world.isAirBlock(pos.x, pos.y, pos.z),
            gap,
            SelectionShapes.steps(state.wandUp, state.wandDown, state.wandHorizontal, state.wandDiagonal),
            state.wandLimit);
    }

    private record PaintHover(BlockPos point, int size, Footprint footprint, long selection, long worldTick,
        Symmetry symmetry, boolean buried, Terrain.Profile profile, boolean volume) {}

    record RingPreview(Vec3 center, int axis, int degrees) {}

    RingPreview ringPreview;

    boolean canRotateModel(boolean placing) {
        if (placing) return paste != null && paste.ghosts != null && !paste.ghosts.cells.isEmpty();
        return moving != null && !moving.cells.isEmpty()
            && moving.cells.size() <= MAX_MODELED_CLIPBOARD_CELLS
            && state.selection.count() <= MAX_MOVE_PREVIEW_VOLUME;
    }

    /** Spin the existing display lists around the grabbed world pivot, relative to this pane's camera. */
    private void drawRotating(Runnable draw) {
        if (ringPreview == null) {
            draw.run();
            return;
        }
        Vec3 center = ringPreview.center;
        double x = center.xCoord - frame.originX, y = center.yCoord - frame.originY, z = center.zCoord - frame.originZ;
        int axis = ringPreview.axis;
        GL11.glPushMatrix();
        try {
            GL11.glTranslated(x, y, z);
            GL11.glRotated(ringPreview.degrees, axis == 0 ? 1 : 0, axis == 1 ? 1 : 0, axis == 2 ? 1 : 0);
            GL11.glTranslated(-x, -y, -z);
            draw.run();
        } finally {
            GL11.glPopMatrix();
        }
    }

    // Secondary passes run before the focused pass. Replay its last world-space preview without
    // running input, picking or tool updates for a second time.
    private Runnable preview;
    private Tool previewTool;
    private long previewRevision;
    private boolean hasGhost;

    public boolean canCompare() {
        return hasGhost && previewTool == state.tool && previewRevision == state.selection.revision();
    }

    public boolean canShowDifferences() {
        return canCompare() && targetExact && targetChanges.size() > 0 && !browsingOutput;
    }

    /** Only the rendered result participates in comparison. Keep picking, pins and guides live. */
    private boolean showGhost() {
        hasGhost = true;
        return !state.original;
    }

    public void drawSecondary() {
        if (preview != null && previewTool == state.tool && previewRevision == state.selection.revision()) {
            preview.run();
        } else renderOverlays(null, null, null, null, null, null, null, null, false, null, Collections.emptyList());
    }

    void drawOverlays(BlockClipboard clipboard, BlockPos anchor, Cuboid invalidStamp, Cuboid resized,
        BoundsEdit.Copies copies, BlockPos moveOffset, BlockPos stack, BlockPos stackPivot, boolean editing,
        AxisGuide guide, Collection<FaceBlock> paintPreview) {
        previewTool = state.tool;
        previewRevision = state.selection.revision();
        preview = () -> renderOverlays(
            clipboard,
            anchor,
            invalidStamp,
            resized,
            copies,
            moveOffset,
            stack,
            stackPivot,
            editing,
            guide,
            paintPreview);
        preview.run();
    }

    private void renderOverlays(BlockClipboard clipboard, BlockPos anchor, Cuboid invalidStamp, Cuboid resized,
        BoundsEdit.Copies copies, BlockPos moveOffset, BlockPos stack, BlockPos stackPivot, boolean editing,
        AxisGuide guide, Collection<FaceBlock> paintPreview) {
        state.previewTooLarge = targetLimited;
        hasGhost = false;
        if (!frame.live) return;
        GL11.glPushAttrib(
            GL11.GL_ENABLE_BIT | GL11.GL_COLOR_BUFFER_BIT
                | GL11.GL_DEPTH_BUFFER_BIT
                | GL11.GL_LINE_BIT
                | GL11.GL_LIGHTING_BIT
                | GL11.GL_POLYGON_BIT
                | GL11.GL_CURRENT_BIT
                | GL11.GL_TEXTURE_BIT);
        try {
            GL11.glEnable(GL11.GL_DEPTH_TEST);
            GL11.glDepthFunc(GL11.GL_LEQUAL);
            GL11.glDepthMask(false);
            GL11.glDisable(GL11.GL_LIGHTING);
            GL11.glDisable(GL11.GL_FOG);
            GL11.glDisable(GL11.GL_ALPHA_TEST);
            GL11.glEnable(GL11.GL_BLEND);
            OpenGlHelper.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA, GL11.GL_ONE, GL11.GL_ZERO);

            drawIsolation();
            if (shapePreview != null && shapePreview.count() > 0 && shapeGhost == null && showGhost())
                drawRotating(this::drawShape);
            GL11.glDisable(GL11.GL_TEXTURE_2D);
            GL11.glShadeModel(GL11.GL_SMOOTH);
            if (state.guides.chunkBorders) {
                GL11.glDepthFunc(GL11.GL_GREATER);
                drawChunkBorders(resized, 0.28f);
                GL11.glDepthFunc(GL11.GL_LEQUAL);
                drawChunkBorders(resized, 1);
            }
            if (!paintPreview.isEmpty()) drawPaint(paintPreview);
            // Moved blocks go first so the selection tint and hidden edges layer over them like real blocks.
            boolean displaced = moveOffset != null && (ringPreview != null || moveOffset.x != 0
                || moveOffset.y != 0
                || moveOffset.z != 0
                || !state.moveTransform.identity());
            // Extrusion reads just the face, without resizing the actual selection until release.
            Cuboid source = copies == null ? null : copies.source();
            if (source != dragSource && (source == null || dragSource == null
                || !source.min.equals(dragSource.min)
                || !source.max.equals(dragSource.max))) {
                clearMove();
                dragSource = source;
            }
            boolean modeledMove = false;
            if (moveOffset != null) {
                refreshMoving(editing);
                boolean preview = displaced && state.selection.count() <= MAX_MOVE_PREVIEW_VOLUME
                    && moving.cells.size() <= MAX_MODELED_CLIPBOARD_CELLS;
                if (displaced && !preview) state.previewTooLarge = true;
                modeledMove = preview && !moving.cells.isEmpty();
                if (preview) {
                    if (showGhost()) drawMove(moveOffset);
                } else {
                    state.moveOverwritten = state.moveCleared = 0;
                    deleteShadow();
                }
            } else if (stack != null || copies != null) refreshMoving(editing);
            else if (moving != null) clearMove();
            GL11.glDisable(GL11.GL_TEXTURE_2D);
            Selection selection = state.visibleSelection();
            List<Cuboid> boxes = selection.outlines();
            int active = selection.activeIndex();
            double phase = 2 * Math.PI * (System.nanoTime() % BREATH_PERIOD_NANOS) / BREATH_PERIOD_NANOS;
            float wave = 0.5f + 0.5f * (float) Math.sin(phase);
            float breath = state.reducedMotion ? 0.45f : wave * wave * (3 - 2 * wave);
            // Keep terrain visible at rest and when only the destination bounds can be drawn.
            MoveHiding
                .set(modeledMove && !state.original ? boxes : Collections.emptyList(), state.selection.revision());
            if (displaced) {
                if (sourceHull == null || sourceRevision != state.selection.revision()) {
                    sourceHull = new SelectionHull(boxes, OFFSET * 2);
                    sourceRevision = state.selection.revision();
                }
                hullOutline(sourceHull, SELECTION_EDGE, 0.35f, SELECTION_EDGE_RADIUS);
            } else if (state.recolor.limiting()) {
                if (sourceHull == null || sourceBuilding != state.recolor.building()) {
                    sourceBuilding = state.recolor.building();
                    sourceHull = new SelectionHull(sourceBuilding, OFFSET * 2);
                }
                hullOutline(sourceHull, 0x89b7ff, 0.55f, SELECTION_EDGE_RADIUS);
            } else {
                sourceHull = null;
                sourceBuilding = null;
            }
            Cuboid span = boxes.isEmpty() ? null : Cuboid.span(boxes);
            UnaryOperator<Cuboid> landed = moveOffset == null ? box -> box
                : box -> state.moveTransform.apply(box, span)
                    .translated(moveOffset);
            List<SelectionHull> hulls = selectionHulls(selection, landed, moveOffset);
            boolean rotatingMove = modeledMove && ringPreview != null;
            for (int i = 0; !rotatingMove && i < hulls.size(); i++) {
                if (eraseWholeRegion) selectionVolume(hulls.get(i), REMOVED, REMOVED, breath);
                else if (i != active) hullOutline(hulls.get(i), SELECTION_EDGE, 0.42f, SELECTION_EDGE_RADIUS);
            }
            if (!rotatingMove && active >= 0 && !eraseWholeRegion) {
                if (resized != null) selectionVolume(resized, PENDING_TINT, PENDING_EDGE, breath);
                // Moved blocks fill their landed selection themselves, so it shows only its edges and holds still.
                else if (modeledMove || state.tool == Tool.RECOLOR) selectionEdges(hulls.get(active), SELECTION_EDGE);
                else selectionVolume(hulls.get(active), SELECTION_TINT, SELECTION_EDGE, breath);
            }
            if (copies != null) drawStack(copies.source(), Stack.offsets(copies.step(), copies.count(), false), true);
            else if (stack != null && span != null) drawStack(span, state.stackOffsets(stack), false);
            drawStackAround(stackPivot, breath, editing);
            Cuboid pending = state.pending();
            if (pending != null) selectionVolume(pending, PENDING_TINT, PENDING_EDGE, breath);
            if (state.first != null) {
                selectionVolume(new Cuboid(state.first, state.first), PENDING_TINT, PENDING_EDGE, breath);
            }
            if (state.tool == Tool.SHAPE_SELECT) drawSolid(breath);
            else if (state.tool == Tool.POLYGON && !state.polygon.isEmpty()) drawPolygon(breath);
            if (clipboard == null) clearPaste();
            if (clipboard != null) drawPaste(clipboard, anchor);
            if (state.releasedBay != null) keyedOutline(bounds(state.releasedBay), SELECTION_EDGE);
            if (state.globalMask.inspecting) {
                for (BlockMask.Reserved box : state.globalMask.reservations())
                    keyedOutline(bounds(new Cuboid(box.min(), box.max())), PENDING_EDGE);
            }
            if (invalidStamp != null) keyedOutline(bounds(invalidStamp), INVALID);
            drawEditPreview();
            if (targetChanges.size() > 0 && state.previewingRecolor() && showGhost()) drawTarget();
            var role = state.recolor.limiting() ? state.recolor.areaHighlight() : state.recolor.highlight;
            if (state.previewingRecolor() && !state.original && role != null) {
                if (role != highlighted || role.count() != highlightedCount) {
                    highlightedCount = role.count();
                    Map<BlockPos, BlockVariant> cells = new HashMap<>();
                    for (var band : role.bands) for (BlockPos pos : band.cells) cells.put(pos, band.source);
                    roleHighlight.invalidate();
                    roleHighlight.prepare(new TargetPreview.Changes(cells, Set.of(), cells.keySet()), null, false);
                    highlighted = role;
                }
                drawGhost(roleHighlight.origin(), 0.55f, false, roleHighlight::draw);
            }
            if (state.tool == Tool.SHAPE && !state.original
                && shapeGhost != null
                && previewSection != null
                && state.sectionHighlight != null
                && previewSection.counts()
                    .containsKey(state.sectionHighlight))
                drawSectionHighlight();
            if (regionErase.ready() && showGhost()) {
                beginRemovalShell();
                regionErase.draw(frame.originX, frame.originY, frame.originZ);
                GL11.glDisable(GL11.GL_POLYGON_OFFSET_FILL);
            }
            if (!state.previewingRecolor() && targetChanges.size() > 0) {
                if (showGhost()) drawTarget();
                if (state.editPin != null)
                    selectionVolume(new Cuboid(state.editPin, state.editPin), PENDING_TINT, PENDING_EDGE, 0.8f);
            }
            if (state.editPin != null) {
                int color = state.tool == Tool.ERASE ? REMOVED : PENDING_EDGE;
                Cuboid pin = new Cuboid(state.editPin, state.editPin);
                if (state.tool == Tool.SURFACE && state.surfaceMode == EditorState.SurfaceMode.WATERFALL) {
                    List<BlockPos> cells = LiquidColumn.cells(
                        state.editPin,
                        state.waterfallLength,
                        point -> mc.theWorld.blockExists(point.x, point.y, point.z)
                            && mc.theWorld.isAirBlock(point.x, point.y, point.z));
                    if (cells.isEmpty()) color = INVALID;
                    else pin = new Cuboid(state.editPin, cells.get(cells.size() - 1));
                }
                if (state.tool == Tool.INSPECT) {
                    Cuboid plan = state.machinePlan();
                    if (plan != null) keyedOutline(bounds(plan), PENDING_EDGE);
                }
                keyedOutline(bounds(pin), color);
            }
            if (clipboard == null && state.gradientPins()) {
                for (BlockPos pin : new BlockPos[] { state.gradientFrom, state.gradientTo }) {
                    if (pin != null) keyedOutline(bounds(new Cuboid(pin, pin)), PENDING_EDGE);
                }
            }
            if (!measurePins.isEmpty()) drawMeasure(breath);
            if (state.guides.hover != null) drawConstructionAim(state.guides.hover);
            else if (hoverBounds != null) {
                GL11.glDisable(GL11.GL_CULL_FACE);
                if (hoverSide >= 0 && hoverSide < FACES.length) {
                    faces(hoverBounds, hoverSide, hoverSide + 1, TARGET_EDGE, 0.15f);
                }
                keyedOutline(hoverBounds, TARGET_EDGE);
            }
            if (state.tool == Tool.SHAPE && state.revisingShape
                && state.shapeConflict == null
                && (!state.detaching() || state.detachProblem()
                    .isEmpty())) {
                Cuboid bay = state.detachedBounds();
                boolean opening = bay == null && showGhost();
                if (opening) bay = state.openingBounds();
                if (bay != null) {
                    AxisAlignedBB box = bounds(bay);
                    int color = opening ? REMOVED : SELECTION_EDGE;
                    if (opening || state.detaching()) {
                        GL11.glDisable(GL11.GL_CULL_FACE);
                        faces(box, 0, FACES.length, color, 0.22f);
                    }
                    keyedOutline(box, color);
                }
            }
            if (state.tool == Tool.SHAPE && state.shapeConflict != null)
                keyedOutline(bounds(new Cuboid(state.shapeConflict, state.shapeConflict)), INVALID);
            if (guide != null) drawAxisGuide(guide);
            sweepReplaced();
            denseHulls.values()
                .removeIf(mesh -> {
                    if (!mesh.used) mesh.close();
                    boolean expired = !mesh.used;
                    mesh.used = false;
                    return expired;
                });
        } finally {
            GL11.glPopAttrib();
        }
    }

    private void drawStack(Cuboid source, List<BlockPos> offsets, boolean dragging) {
        int height = mc.theWorld.getHeight();
        boolean scanned = moving != null && movingIds != null && movingIds.length > 0 && !movingUnloaded;
        boolean tooLarge = !scanned || (long) moving.cells.size() * offsets.size() > MAX_MODELED_CLIPBOARD_CELLS
            || !state.stackSkipAir && source.volume() > MAX_REPLACED_SPAN;
        if (tooLarge && scanned) state.previewTooLarge = true;
        String reason = movingIds == null ? "Refreshing source"
            : movingUnloaded ? "Load the full source" : tooLarge ? "Too many blocks to preview" : "";
        if (!dragging) {
            state.stackPreviewProblem = reason.isEmpty() ? "" : "Bounds only · " + reason;
            state.stackPreviewUpperBound = state.stackSkipAir && !scanned;
            long sourceCount = state.stackSkipAir && scanned ? moving.cells.size() : state.selection.count();
            state.stackPreviewCount = scanned ? sourceCount * offsets.size() : -1;
        } else if (!reason.isEmpty()) state.copyDragHint = "Bounds only · " + reason;
        boolean models = !tooLarge && showGhost();
        for (BlockPos offset : offsets) {
            if (models && Stack.inWorld(source.translated(offset), height)) {
                drawReplaced(moving, movingFrom.add(offset), !state.stackSkipAir, false);
            }
        }
        for (BlockPos offset : offsets) {
            Cuboid copy = source.translated(offset);
            if (!Stack.inWorld(copy, height)) {
                keyedOutline(bounds(copy), INVALID);
                continue;
            }
            if (models) drawPlacement(moving, movingFrom.add(offset), opacity(), false);
            addBounds(copy);
        }
    }

    private void drawMeasure(float breath) {
        BlockPos focused = state.measureFocus < 0 || state.measureFocus >= measurePins.size() ? null
            : measurePins.get(state.measureFocus);
        if (focused != null) selectionVolume(new Cuboid(focused, focused), PENDING_TINT, PENDING_EDGE, breath);
        for (BlockPos pin : measurePins) {
            if (!pin.equals(focused)) keyedOutline(bounds(new Cuboid(pin, pin)), PENDING_EDGE);
        }
        if (measurePins.size() > 1) {
            GL11.glDisable(GL11.GL_CULL_FACE);
            GL11.glPushMatrix();
            try {
                GL11.glLoadIdentity();
                GL11.glDepthFunc(GL11.GL_GREATER);
                pinSegments(0.30f);
                GL11.glDepthFunc(GL11.GL_LEQUAL);
                pinSegments(0.90f);
            } finally {
                GL11.glPopMatrix();
            }
        }
    }

    private void pinSegments(float alpha) {
        Tessellator mesh = Tessellator.instance;
        mesh.startDrawingQuads();
        for (int i = 1; i < measurePins.size(); i++) {
            BlockPos a = measurePins.get(i - 1);
            BlockPos b = measurePins.get(i);
            smoothEdge(
                mesh,
                viewPoint(a.x + 0.5 - frame.originX, a.y + 0.5 - frame.originY, a.z + 0.5 - frame.originZ),
                viewPoint(b.x + 0.5 - frame.originX, b.y + 0.5 - frame.originY, b.z + 0.5 - frame.originZ),
                PENDING_EDGE,
                alpha,
                SELECTION_EDGE_RADIUS);
        }
        mesh.draw();
    }

    /** The destinations and variants shown by the angular Stack preview, including cells cleared to air. */
    public Map<BlockPos, BlockVariant> stackPreview() {
        return stackChanges;
    }

    private record StackPreviewKey(BlockPos pivot, StackMode mode, int axis, long revision, int copies, int rise,
        int degrees, boolean skipAir, BlockEntities blockEntities, BlockMask mask, long tick) {}

    private void drawStackAround(BlockPos pivot, float breath, boolean editing) {
        if (pivot == null) {
            if (stackKey != null) clearStackAround();
            return;
        }
        BlockMask mask = state.mask();
        long tick = editing && stackKey != null ? stackKey.tick : mc.theWorld.getTotalWorldTime() / 10;
        StackPreviewKey key = new StackPreviewKey(
            pivot,
            state.stackMode,
            state.stackAxis.ordinal(),
            state.selection.revision(),
            state.stackCopies,
            state.stackRise,
            state.revolveDegrees,
            state.stackSkipAir,
            state.blockEntities,
            mask,
            tick);
        if (!key.equals(stackKey)) {
            stackKey = key;
            StackPreview preview = StackPreview.read(mc.theWorld, state.stackAroundRequest(pivot), mask);
            state.stackPreviewProblem = preview.problem();
            state.stackPreviewUpperBound = false;
            state.stackPreviewCount = preview.changes()
                .size();
            if (!preview.changes()
                .equals(stackChanges)) {
                stackChanges = preview.changes();
                Map<BlockPos, BlockVariant> added = new HashMap<>();
                Set<BlockPos> cleared = new HashSet<>();
                stackChanges.forEach((pos, block) -> {
                    if ("minecraft:air".equals(block.registry())) cleared.add(pos);
                    else added.put(pos, block);
                });
                stackClears = cleared;
                stackGhost = stackChanges.isEmpty() ? null
                    : added.isEmpty() ? new Ghost(new BlockClipboard(new BlockPos(0, 0, 0), List.of()), pivot)
                        : ghostClipboard(added);
            }
        }
        if (stackGhost != null && showGhost()) {
            drawReplaced(stackGhost.clipboard, stackGhost.from, false, false, stackClears);
            if (!stackGhost.clipboard.cells.isEmpty()) {
                drawPlacement(stackGhost.clipboard, stackGhost.from, opacity(), false);
            }
        }
        selectionVolume(new Cuboid(pivot, pivot), PENDING_TINT, PENDING_EDGE, breath);
        drawAxisGuide(
            new AxisGuide(
                Vec3.createVectorHelper(pivot.x + 0.5, pivot.y + 0.5, pivot.z + 0.5),
                state.stackAxis.ordinal(),
                PENDING_EDGE,
                0.68f));
    }

    private void clearStackAround() {
        stackKey = null;
        stackChanges = Map.of();
        stackGhost = null;
        stackClears = Set.of();
        state.stackPreviewProblem = "";
        if (state.stackAround()) state.stackPreviewCount = -1;
    }

    /** Tints the shape Shape Select would select now, and marks its center or hull points. */
    private void drawSolid(float breath) {
        List<Cuboid> boxes = state.solidBoxes(mc.theWorld.getHeight());
        if (boxes != solidBoxes) {
            solidBoxes = boxes;
            solidHull = boxes.isEmpty() ? null : new SelectionHull(boxes, OFFSET * 2);
        }
        if (solidHull != null) selectionVolume(solidHull, PENDING_TINT, PENDING_EDGE, breath);
        if (state.solidCenter != null)
            keyedOutline(bounds(new Cuboid(state.solidCenter, state.solidCenter)), PENDING_EDGE);
        for (BlockPos point : state.polygon) keyedOutline(bounds(new Cuboid(point, point)), PENDING_EDGE);
    }

    private void drawPolygon(float breath) {
        List<Cuboid> boxes = state.polygonBoxes(mc.theWorld.getHeight());
        if (boxes != polygonBoxes) {
            polygonBoxes = boxes;
            polygonHull = boxes.isEmpty() ? null : new SelectionHull(boxes, OFFSET * 2);
        }
        if (polygonHull != null) selectionVolume(polygonHull, PENDING_TINT, PENDING_EDGE, breath);
        List<BlockPos> points = state.polygon;
        for (BlockPos point : points) keyedOutline(bounds(new Cuboid(point, point)), PENDING_EDGE);
        if (points.size() < 2) return;
        GL11.glDisable(GL11.GL_CULL_FACE);
        GL11.glPushMatrix();
        try {
            GL11.glLoadIdentity();
            GL11.glDepthFunc(GL11.GL_GREATER);
            polygonEdges(points, 0.30f);
            GL11.glDepthFunc(GL11.GL_LEQUAL);
            polygonEdges(points, 0.90f);
        } finally {
            GL11.glPopMatrix();
        }
    }

    private void polygonEdges(List<BlockPos> points, float alpha) {
        Tessellator mesh = Tessellator.instance;
        mesh.startDrawingQuads();
        int edges = points.size() == 2 ? 1 : points.size();
        for (int i = 0; i < edges; i++) {
            BlockPos a = points.get(i), b = points.get((i + 1) % points.size());
            smoothEdge(
                mesh,
                viewPoint(a.x + 0.5 - frame.originX, a.y + 0.5 - frame.originY, a.z + 0.5 - frame.originZ),
                viewPoint(b.x + 0.5 - frame.originX, b.y + 0.5 - frame.originY, b.z + 0.5 - frame.originZ),
                PENDING_EDGE,
                alpha,
                SELECTION_EDGE_RADIUS);
        }
        mesh.draw();
    }

    /** Paint's faces take the block the output pattern places in each cell, so the preview matches Apply. */
    private void drawPaint(Collection<FaceBlock> preview) {
        GL11.glEnable(GL11.GL_POLYGON_OFFSET_FILL);
        GL11.glPolygonOffset(-1f, -1f);
        OutputPattern pattern = state.tool == Tool.PAINT ? state.outputPattern() : null;
        if (pattern == null || !showGhost()) {
            // Terrain brushes, and Paint without a complete output, outline their footprint without a material.
            drawPaintFaces(preview, null);
        } else {
            List<Material> materials = state.usesFillMix() ? state.fillMix.stream()
                .map(entry -> entry.material)
                .toList() : List.of(state.material);
            List<List<FaceBlock>> cells = new ArrayList<>();
            for (int i = 0; i < materials.size(); i++) cells.add(new ArrayList<>());
            PaintSurface surface = new PaintSurface(mc.theWorld);
            for (FaceBlock block : preview) cells.get(pattern.index(block.position, surface))
                .add(block);
            for (int i = 0; i < cells.size(); i++) drawPaintFaces(cells.get(i), materials.get(i));
        }
        GL11.glDisable(GL11.GL_TEXTURE_2D);
        GL11.glDisable(GL11.GL_POLYGON_OFFSET_FILL);
    }

    private void drawPaintFaces(Collection<FaceBlock> preview, Material material) {
        if (preview.isEmpty()) return;
        updateMaterial(material, true);
        bindPreviewTexture();
        Tessellator mesh = Tessellator.instance;
        mesh.startDrawingQuads();
        for (FaceBlock block : preview) {
            for (int side = 0; side < FACES.length; side++) {
                if (!block.exposes(side)) continue;
                if (sprites == null) {
                    color(mesh, TARGET_EDGE, 0.15f);
                } else {
                    float light = SHADE[side] / 255f;
                    mesh.setColorRGBA_F(
                        (paintColor >> 16 & 255) * light,
                        (paintColor >> 8 & 255) * light,
                        (paintColor & 255) * light,
                        opacity());
                }
                drawPreviewFace(mesh, block.position, side, frame.originX, frame.originY, frame.originZ, sprites);
            }
        }
        mesh.draw();
    }

    private void drawChunkBorders(Cuboid resized, float opacity) {
        Cuboid region = resized != null ? resized : state.selection.activeBox();
        if (state.isolated && region != null) region = state.guides.cutaway.clip(region);
        BlockPos focus = state.target == null ? state.viewer : state.target.position;
        if (region == null && focus == null) return;
        int x = region == null ? focus.x : (region.min.x + region.max.x) >> 1;
        int z = region == null ? focus.z : (region.min.z + region.max.z) >> 1;
        int floor = region == null ? focus.y + (state.target == null ? 0 : 1) : region.min.y;
        int top = region == null ? floor : region.max.y + 1;
        // Bound the cost even when the selection stretches beyond render distance.
        int cx = (x >> 4) << 4, cz = (z >> 4) << 4;
        int radius = region == null ? 3 : Math.min(16, 2 + Math.max(region.max.x - x, region.max.z - z) / 16);
        int start = -16 * radius, end = 16 * (radius + 1);
        double y = floor + 0.015 - frame.originY;
        double ox = cx - frame.originX, oz = cz - frame.originZ;
        GL11.glLineWidth(1);
        Tessellator mesh = Tessellator.instance;
        mesh.startDrawing(GL11.GL_LINES);
        for (int i = start; i <= end; i += 16) {
            color(mesh, PENDING_EDGE, opacity * (i == 0 || i == 16 ? 0.95f : 0.5f));
            mesh.addVertex(ox + i, y, oz + start);
            mesh.addVertex(ox + i, y, oz + end);
            mesh.addVertex(ox + start, y, oz + i);
            mesh.addVertex(ox + end, y, oz + i);
        }
        if (region != null) {
            color(mesh, PENDING_EDGE, opacity * 0.8f);
            for (int i = start; i <= end; i += 16) {
                if (cx + i < region.min.x || cx + i > region.max.x + 1) continue;
                for (int j = start; j <= end; j += 16) {
                    if (cz + j < region.min.z || cz + j > region.max.z + 1) continue;
                    mesh.addVertex(ox + i, y, oz + j);
                    mesh.addVertex(ox + i, top - frame.originY, oz + j);
                }
            }
        }
        mesh.draw();
    }

    private void drawConstructionAim(ConstructionGuides.Aim aim) {
        BlockPos point = aim.contact();
        keyedOutline(bounds(new Cuboid(point, point)), PENDING_EDGE);
        Vec3 origin = Vec3.createVectorHelper(point.x + 0.5, point.y + 0.5, point.z + 0.5);
        for (int axis = 0; axis < 3; axis++) {
            if (axis != aim.normal()) drawAxisGuide(new AxisGuide(origin, axis, PENDING_EDGE, 0.55f));
        }
    }

    private void drawAxisGuide(AxisGuide guide) {
        Vec3 origin = guide.origin();
        double x = origin.xCoord - frame.originX;
        double y = origin.yCoord - frame.originY;
        double z = origin.zCoord - frame.originZ;
        double dx = guide.axis() == 0 ? AXIS_GUIDE_REACH : 0;
        double dy = guide.axis() == 1 ? AXIS_GUIDE_REACH : 0;
        double dz = guide.axis() == 2 ? AXIS_GUIDE_REACH : 0;
        Vec3 a = viewPoint(x - dx, y - dy, z - dz);
        Vec3 b = viewPoint(x + dx, y + dy, z + dz);
        double aw = transform(frame.projection, 3, a.xCoord, a.yCoord, a.zCoord);
        double bw = transform(frame.projection, 3, b.xCoord, b.yCoord, b.zCoord);
        // Clip before expanding the line so its sides cannot cross at the eye plane.
        double minW = 0.01;
        if (aw <= minW && bw <= minW) return;
        if (aw < minW) {
            a = a.addVector(
                (b.xCoord - a.xCoord) * (minW - aw) / (bw - aw),
                (b.yCoord - a.yCoord) * (minW - aw) / (bw - aw),
                (b.zCoord - a.zCoord) * (minW - aw) / (bw - aw));
        } else if (bw < minW) {
            b = b.addVector(
                (a.xCoord - b.xCoord) * (minW - bw) / (aw - bw),
                (a.yCoord - b.yCoord) * (minW - bw) / (aw - bw),
                (a.zCoord - b.zCoord) * (minW - bw) / (aw - bw));
        }
        GL11.glDisable(GL11.GL_CULL_FACE);
        GL11.glPushMatrix();
        try {
            GL11.glLoadIdentity();
            GL11.glDepthFunc(GL11.GL_GREATER);
            drawAxisGuideEdge(a, b, guide.color(), 0.55f * guide.opacity());
            GL11.glDepthFunc(GL11.GL_LEQUAL);
            drawAxisGuideEdge(a, b, guide.color(), guide.opacity());
        } finally {
            GL11.glPopMatrix();
        }
    }

    private void drawAxisGuideEdge(Vec3 a, Vec3 b, int color, float alpha) {
        Tessellator mesh = Tessellator.instance;
        mesh.startDrawingQuads();
        smoothEdge(mesh, a, b, color, alpha, 2);
        mesh.draw();
    }

    /** One hull per selection part where it is drawn, rebuilt only when the parts or the Move preview change. */
    private List<Cuboid> solidBoxes = List.of();
    private SelectionHull solidHull;
    private SelectionHull sourceHull;
    private List<Cuboid> sourceBuilding;
    private long sourceRevision;

    private List<SelectionHull> selectionHulls(Selection selection, UnaryOperator<Cuboid> landed, BlockPos offset) {
        long revision = selection.revision();
        if (hulls == null || hullSelection != selection
            || hullRevision != revision
            || !Objects.equals(hullOffset, offset)
            || offset != null && !state.moveTransform.equals(hullTurn)) {
            hulls = new ArrayList<>();
            for (List<Cuboid> part : selection.parts()) {
                List<Cuboid> placed = new ArrayList<>(part.size());
                for (Cuboid box : part) placed.add(landed.apply(box));
                // A just-committed polygon normally retains the same immutable cuboids.
                hulls.add(
                    polygonHull != null && placed.equals(polygonBoxes) ? polygonHull
                        : new SelectionHull(placed, OFFSET * 2));
            }
            hullSelection = selection;
            hullRevision = revision;
            hullOffset = offset;
            hullTurn = state.moveTransform;
        }
        return hulls;
    }

    private void selectionVolume(Cuboid box, int tint, int edge, float breath) {
        selectionVolume(new SelectionHull(Collections.singletonList(box), OFFSET * 2), tint, edge, breath);
    }

    private void selectionVolume(SelectionHull hull, int tint, int edge, float breath) {
        GL11.glEnable(GL11.GL_CULL_FACE);
        GL11.glCullFace(GL11.GL_BACK);
        GL11.glFrontFace(GL11.GL_CCW);
        // Use complementary depth tests so the visible and hidden tints never stack.
        GL11.glDepthFunc(GL11.GL_GREATER);
        hullFaces(hull, tint, 0.007f + 0.056f * breath);
        GL11.glDepthFunc(GL11.GL_LEQUAL);
        hullFaces(hull, tint, 0.02f + 0.20f * breath);
        selectionEdges(hull, edge);
    }

    private void selectionEdges(SelectionHull hull, int edge) {
        GL11.glDepthFunc(GL11.GL_GREATER);
        hullOutline(hull, edge, 0.23f, SELECTION_EDGE_RADIUS);
        GL11.glDepthFunc(GL11.GL_LEQUAL);
        // A dark key under the edge keeps thin lines readable on bright terrain such as sand.
        hullOutline(hull, EDGE_SHADOW, VOLUME_KEY_ALPHA, 1.85);
        hullOutline(hull, edge, 0.68f, SELECTION_EDGE_RADIUS);
    }

    private final Map<SelectionHull, HullMesh> denseHulls = new HashMap<>();

    private boolean denseHull(SelectionHull hull, boolean edges, int color, float alpha, double radius) {
        if (hull.edges.size() <= 1024 && hull.faces.size() <= 4096) return false;
        HullMesh mesh = denseHulls.computeIfAbsent(hull, HullMesh::new);
        mesh.used = true;
        mesh.draw(frame, edges, color, alpha, radius);
        return true;
    }

    private void hullFaces(SelectionHull hull, int color, float alpha) {
        if (denseHull(hull, false, color, alpha, 0)) return;
        Tessellator mesh = Tessellator.instance;
        mesh.startDrawingQuads();
        color(mesh, color, alpha);
        for (double[] quad : hull.faces) {
            for (int c = 0; c < 12; c += 3)
                mesh.addVertex(quad[c] - frame.originX, quad[c + 1] - frame.originY, quad[c + 2] - frame.originZ);
        }
        mesh.draw();
    }

    private void hullOutline(SelectionHull hull, int edge, float alpha, double radius) {
        GL11.glDisable(GL11.GL_CULL_FACE);
        if (denseHull(hull, true, edge, alpha, radius)) return;
        GL11.glPushMatrix();
        try {
            GL11.glLoadIdentity();
            Tessellator mesh = Tessellator.instance;
            mesh.startDrawingQuads();
            for (double[] s : hull.edges) {
                Vec3 a = viewPoint(s[0] - frame.originX, s[1] - frame.originY, s[2] - frame.originZ);
                Vec3 b = viewPoint(s[3] - frame.originX, s[4] - frame.originY, s[5] - frame.originZ);
                smoothEdge(mesh, a, b, edge, alpha, radius);
            }
            mesh.draw();
        } finally {
            GL11.glPopMatrix();
        }
    }

    private void smoothOutline(AxisAlignedBB box, int edge, float alpha, double radius) {
        GL11.glDisable(GL11.GL_CULL_FACE);
        GL11.glPushMatrix();
        try {
            GL11.glLoadIdentity();
            Tessellator mesh = Tessellator.instance;
            mesh.startDrawingQuads();
            for (int i = 0; i < EDGES.length; i += 2) {
                Vec3 a = selectionCorner(box, EDGES[i]);
                Vec3 b = selectionCorner(box, EDGES[i + 1]);
                smoothEdge(mesh, a, b, edge, alpha, radius);
            }
            mesh.draw();
        } finally {
            GL11.glPopMatrix();
        }
    }

    private void smoothEdge(Tessellator mesh, Vec3 a, Vec3 b, int edge, float alpha, double radius) {
        double aw = transform(frame.projection, 3, a.xCoord, a.yCoord, a.zCoord);
        double bw = transform(frame.projection, 3, b.xCoord, b.yCoord, b.zCoord);
        if (aw <= 0 && bw <= 0) return;

        // Form the projected tangent before dividing by W so near-plane crossings stay continuous.
        double dx = (b.xCoord * aw - a.xCoord * bw) * frame.projection.get(0) * frame.panel.width;
        double dy = (b.yCoord * aw - a.yCoord * bw) * frame.projection.get(5) * frame.panel.height;
        double length = Math.hypot(dx, dy);
        if (length < 1e-8) return;
        double pixelX = -dy / length * 2 / (frame.panel.width * frame.projection.get(0));
        double pixelY = dx / length * 2 / (frame.panel.height * frame.projection.get(5));
        double core = radius - 1;
        addEdgeStrip(mesh, a, b, aw, bw, pixelX, pixelY, -radius, -core, edge, 0, alpha);
        addEdgeStrip(mesh, a, b, aw, bw, pixelX, pixelY, -core, core, edge, alpha, alpha);
        addEdgeStrip(mesh, a, b, aw, bw, pixelX, pixelY, core, radius, edge, alpha, 0);
    }

    private Vec3 selectionCorner(AxisAlignedBB box, int corner) {
        double pad = OFFSET * 2;
        double x = ((corner & 1) == 0 ? box.minX - pad : box.maxX + pad) - frame.originX;
        double y = ((corner & 2) == 0 ? box.minY - pad : box.maxY + pad) - frame.originY;
        double z = ((corner & 4) == 0 ? box.minZ - pad : box.maxZ + pad) - frame.originZ;
        return viewPoint(x, y, z);
    }

    private Vec3 viewPoint(double x, double y, double z) {
        return Vec3.createVectorHelper(
            transform(frame.view, 0, x, y, z),
            transform(frame.view, 1, x, y, z),
            transform(frame.view, 2, x, y, z));
    }

    private static void addEdgeStrip(Tessellator mesh, Vec3 a, Vec3 b, double aw, double bw, double pixelX,
        double pixelY, double from, double to, int edge, float fromAlpha, float toAlpha) {
        color(mesh, edge, fromAlpha);
        mesh.addVertex(a.xCoord + pixelX * from * aw, a.yCoord + pixelY * from * aw, a.zCoord);
        mesh.addVertex(b.xCoord + pixelX * from * bw, b.yCoord + pixelY * from * bw, b.zCoord);
        color(mesh, edge, toAlpha);
        mesh.addVertex(b.xCoord + pixelX * to * bw, b.yCoord + pixelY * to * bw, b.zCoord);
        mesh.addVertex(a.xCoord + pixelX * to * aw, a.yCoord + pixelY * to * aw, a.zCoord);
    }

    /** The extent of blocks a placement adds: faint where terrain covers it, clear where visible. */
    private void addBounds(Cuboid box) {
        GL11.glDepthFunc(GL11.GL_GREATER);
        smoothOutline(bounds(box), ADD_BOUNDS, 0.25f, SELECTION_EDGE_RADIUS);
        GL11.glDepthFunc(GL11.GL_LEQUAL);
        smoothOutline(bounds(box), ADD_BOUNDS, 0.80f, SELECTION_EDGE_RADIUS);
    }

    private void keyedOutline(AxisAlignedBB box, int color) {
        smoothOutline(box, EDGE_SHADOW, 0.72f, 1.85);
        smoothOutline(box, color, 0.98f, 1.15);
    }

    private void faces(AxisAlignedBB box, int start, int end, int color, float alpha) {
        Tessellator mesh = Tessellator.instance;
        mesh.startDrawingQuads();
        color(mesh, color, alpha);
        for (int side = start; side < end; side++) {
            for (int corner : FACES[side])
                vertex(mesh, corner, box.minX, box.minY, box.minZ, box.maxX, box.maxY, box.maxZ);
        }
        mesh.draw();
    }

    /**
     * Shows the dragged blocks at their destination and shades the cells they would leave behind. The snapshot is
     * frozen while an edit runs, so applying a move does not rebuild it for every batch of block updates.
     */
    private void drawMove(BlockPos offset) {
        BlockTransform turn = state.moveTransform;
        if (!turn.identity() && (turned == null || !turn.equals(turnedBy))) turnMove(turn);
        BlockClipboard model = turn.identity() ? moving : turned;
        BlockPos anchor = (turn.identity() ? movingFrom : turnedFrom).add(offset);
        if (ringPreview != null) {
            state.moveOverwritten = state.moveCleared = 0;
            drawRotating(() -> drawPlacement(model, anchor, opacity(), false));
            return;
        }
        state.moveOverwritten = drawReplaced(model, anchor, false, true);
        drawPlacement(model, anchor, opacity(), false);
        // After the opaque blocks, so a shadow in front of them still shades them.
        drawShadow(offset);
    }

    /** Keeps the snapshot of the selected blocks that Move and Stack preview up to date. */
    private void refreshMoving(boolean editing) {
        watchWorld();
        if (moving != null && movingRevision != state.selection.revision()) followTranslation();
        if (moving == null || movingRevision != state.selection.revision()) {
            rebuildMove(scanMove());
        } else if (movingStale && !editing && System.nanoTime() - movingChanged > MOVE_SETTLE_NANOS) {
            movingStale = false;
            int[] ids = scanMove();
            // Chunk resends and updates outside the selection's height leave the blocks as they were.
            if (!Arrays.equals(ids, movingIds)) rebuildMove(ids);
        }
    }

    /**
     * A landed move translates the selection. Keep showing the same blocks there instead of rescanning a world that
     * is still receiving the move's last updates, and refresh once it settles.
     */
    private void followTranslation() {
        List<Cuboid> boxes = state.selection.outlines();
        if (boxes.size() != movingBoxes.size()) return;
        BlockPos shift = null;
        for (int i = 0; i < boxes.size(); i++) {
            Cuboid now = boxes.get(i);
            Cuboid was = movingBoxes.get(i);
            BlockPos step = new BlockPos(now.min.x - was.min.x, now.min.y - was.min.y, now.min.z - was.min.z);
            if (shift == null) shift = step;
            if (!step.equals(shift) || !now.max.equals(was.max.add(step))) return;
        }
        movingRevision = state.selection.revision();
        movingBoxes = new ArrayList<>(boxes);
        movingSpan = movingSpan.translated(shift);
        movingFrom = movingSpan.min;
        turned = null;
        // The refresh relights the blocks at their new place and picks up cells the move skipped as air.
        movingIds = null;
        movingStale = true;
        movingChanged = System.nanoTime();
        deleteShadow();
    }

    private void turnMove(BlockTransform turn) {
        turned = turn(moving, turn);
        turnedBy = turn;
        turnedFrom = movingFrom.add(turnedMin(moving, turn));
    }

    private void clearPaste() {
        if (paste != null && placement != null && placement.clipboard == paste.ghosts) closePlacement();
        paste = null;
        state.pastePreviewProblem = "";
        state.pasteTotals = "";
        pasteSource = pasteTurned = null;
        pasteTurnedBy = null;
    }

    private void closePlacement() {
        if (placement != null) placement.close();
        placement = null;
    }

    /** Shows the clipboard turned and mirrored like the paste will be, with its unturned minimum corner at anchor. */
    private void drawPaste(BlockClipboard clipboard, BlockPos anchor) {
        BlockTransform turn = state.pasteTransform;
        if (ringPreview != null && paste != null && paste.ghosts != null && pasteSource == clipboard) {
            state.pasteTotals = "";
            if (showGhost()) drawRotating(() -> drawPlacement(paste.ghosts, paste.from, opacity(), false));
            return;
        }
        if (state.pasteEntities() == Entities.INCLUDE) {
            // Outlines the cell each included entity lands in, turned like the server will.
            Cuboid span = clipboard.span(anchor);
            for (BlockClipboard.Entity entity : clipboard.entities
                .subList(0, Math.min(MAX_ENTITY_MARKS, clipboard.entities.size()))) {
                double[] at = turn
                    .apply(new double[] { anchor.x + entity.x(), anchor.y + entity.y(), anchor.z + entity.z() }, span);
                BlockPos cell = new BlockPos((int) Math.floor(at[0]), (int) Math.floor(at[1]), (int) Math.floor(at[2]));
                addBounds(new Cuboid(cell, cell));
            }
        }
        if (clipboard.cells.size() > MAX_MODELED_CLIPBOARD_CELLS) {
            state.previewTooLarge = true;
            clearPaste();
            if (state.pasteAir) state.pastePreviewProblem = "Too large to preview removals · Turn off Paste air";
            // Too many blocks to model, so show only where the turned clipboard lands, without turning each cell.
            Cuboid span = clipboard.span(anchor);
            addBounds(turn.apply(span, span));
            return;
        }
        BlockMask mask = state.pasteMask();
        // Resample stationary destinations (including mask neighbors and chunk changes) twice a second.
        long worldTick = mc.theWorld.getTotalWorldTime();
        boolean skipTiles = state.pasteBlockEntities() == BlockEntities.SKIP;
        PastePreview.Key key = new PastePreview.Key(
            clipboard,
            anchor,
            turn,
            state.pasteAir,
            mask,
            skipTiles,
            paste != null && (paste.scanning() || worldTick < pasteRefresh) ? paste.key.tick() : worldTick);
        if (pasteSource != clipboard || !turn.equals(pasteTurnedBy)) {
            pasteSource = clipboard;
            pasteTurnedBy = turn;
            pasteTurned = turn.identity() ? clipboard : turn(clipboard, turn);
        }
        if (paste == null || !key.equals(paste.key)) paste = new PastePreview(key, pasteTurned, paste);
        if (paste.scanning()) {
            Predicate<BlockPos> allowed = WorldMask.batch(mc.theWorld, mask, paste::unloaded);
            paste.advance(pos -> {
                boolean accepted = allowed.test(pos);
                if (!paste.scanning()) return false;
                if (skipTiles || !accepted && mask != null && mask.skipDevices()) {
                    Block target = mc.theWorld.getBlock(pos.x, pos.y, pos.z);
                    if (target.hasTileEntity(mc.theWorld.getBlockMetadata(pos.x, pos.y, pos.z))
                        || mask != null && mask.skipDevices()
                            && "gregtech:gt.blockmachines".equals(Block.blockRegistry.getNameForObject(target)))
                        return paste.denied(true, pos);
                }
                return accepted || paste.denied(false, pos);
            }, pos -> {
                if (!loadedColumn(mc.theWorld, pos.x, pos.z)) {
                    paste.unloaded();
                    return false;
                }
                return removable(mc.theWorld, pos, false);
            }, cell -> hasTile(cell.block), cell -> {
                if (cell.data != null) return false;
                BlockPos pos = paste.from.add(cell.offset);
                Block current = mc.theWorld.getBlock(pos.x, pos.y, pos.z);
                return cell.block.registry()
                    .equals(Block.blockRegistry.getNameForObject(current))
                    && mc.theWorld.getBlockMetadata(pos.x, pos.y, pos.z) == cell.block.metadata()
                    && !current.hasTileEntity(cell.block.metadata());
            },
                pos -> new BlockVariant(
                    Block.blockRegistry.getNameForObject(mc.theWorld.getBlock(pos.x, pos.y, pos.z)),
                    mc.theWorld.getBlockMetadata(pos.x, pos.y, pos.z)),
                System.nanoTime() + 3_000_000L);
            if (!paste.scanning()) pasteRefresh = worldTick + 10;
        }
        state.pastePreviewProblem = paste.problem();
        state.pasteTotals = paste.totals();
        if (!state.pastePreviewProblem.isEmpty()) {
            Cuboid span = clipboard.span(anchor);
            keyedOutline(bounds(turn.apply(span, span)), paste.scanning() ? PENDING_EDGE : INVALID);
            return;
        }
        if (showGhost()) {
            drawReplaced(paste.ghosts, paste.from, false, false, paste.clears, paste);
            drawPlacement(paste.ghosts, paste.from, opacity(), true);
            if (state.pasteReview != null)
                keyedOutline(bounds(new Cuboid(state.pasteReview, state.pasteReview)), INVALID);
        } else addBounds(new Cuboid(paste.from, paste.from.add(paste.ghosts.extent)));
    }

    Map<BlockPos, BlockVariant> reviewedAir(BlockClipboard source, BlockPos anchor) {
        return paste != null && paste.ghosts != null
            && paste.key.equals(
                new PastePreview.Key(
                    source,
                    anchor,
                    state.pasteTransform,
                    true,
                    state.pasteMask(),
                    state.pasteBlockEntities() == BlockEntities.SKIP,
                    paste.key.tick())) ? paste.reviewedClears : null;
    }

    private static boolean hasTile(BlockVariant variant) {
        Block block = Block.getBlockFromName(variant.registry());
        return block != null && block.hasTileEntity(variant.metadata());
    }

    private static boolean loadedColumn(World world, int x, int z) {
        return world.blockExists(x, 0, z) && !world.getChunkFromBlockCoords(x, z)
            .isEmpty();
    }

    GroundStamp terrain() {
        World world = mc.theWorld;
        return new GroundStamp(
            state,
            world.getHeight(),
            (x, y, z) -> world.blockExists(x, y, z) && world.getBlock(x, y, z)
                .getMaterial()
                .blocksMovement(),
            WorldViewport::hasTile,
            pos -> loadedColumn(world, pos.x, pos.z),
            pos -> world.getBlock(pos.x, pos.y, pos.z) == Blocks.air,
            this::maskAllows);
    }

    /** The modeled paste cells, including occupied destinations shown with a removal shell. */
    public Map<BlockPos, BlockVariant> pastePreview() {
        if (paste == null || paste.ghosts == null) return Map.of();
        Map<BlockPos, BlockVariant> cells = new HashMap<>();
        for (BlockClipboard.Cell cell : paste.ghosts.cells) cells.put(paste.from.add(cell.offset), cell.block);
        for (BlockPos pos : paste.clears) cells.put(pos, new BlockVariant("minecraft:air", 0));
        return cells;
    }

    /**
     * Marks the existing blocks a placement removes. Blocks it overwrites with a different block are hidden, so its
     * ghost shows in their place and the ghost alone says they go; blocks its air clears ({@code airClears}) get a red
     * shell, as nothing replaces them. Move passes {@code skipSelected}, as its own source cells are hidden. Returns
     * how many blocks it overwrites.
     * Paste supplies a fresh placement key when it resamples the world, even if its ghost mesh is unchanged.
     */
    private int drawReplaced(BlockClipboard clipboard, BlockPos anchor, boolean airClears, boolean skipSelected) {
        return drawReplaced(clipboard, anchor, airClears, skipSelected, Set.of());
    }

    private int drawReplaced(BlockClipboard clipboard, BlockPos anchor, boolean airClears, boolean skipSelected,
        Set<BlockPos> explicitClears) {
        return drawReplaced(clipboard, anchor, airClears, skipSelected, explicitClears, clipboard);
    }

    private int drawReplaced(BlockClipboard clipboard, BlockPos anchor, boolean airClears, boolean skipSelected,
        Set<BlockPos> explicitClears, Object placementKey) {
        if (clipboard.cells.size() > MAX_MODELED_CLIPBOARD_CELLS) return 0;
        float alpha = state.hoveringTarget() ? REMOVED_ALPHA * 0.5f : REMOVED_ALPHA;
        Object key = Arrays.asList(placementKey, anchor, airClears, skipSelected, alpha);
        replacedUsed.add(key);
        Replaced replaced = replacedLists.get(key);
        if (replaced == null) {
            Set<BlockPos> overwritten;
            Set<BlockPos> cleared;
            if (targetGhost != null && clipboard == targetGhost.clipboard) {
                // TargetPreview already sampled these destinations. Switching views needs no second world scan.
                overwritten = targetChanges.replacements();
                if (state.previewingRecolor() && placement != null && placement.clipboard == clipboard) {
                    // A translucent or partial block must not hide an entire wall during a palette change.
                    overwritten = new HashSet<>(overwritten);
                    overwritten.removeIf(p -> placement.coversTerrain(p.x - anchor.x, p.y - anchor.y, p.z - anchor.z));
                }
                cleared = explicitClears;
            } else {
                overwritten = new HashSet<>();
                cleared = new HashSet<>(explicitClears);
                replacedCells(clipboard, anchor, airClears, skipSelected, overwritten, cleared);
            }
            int list = GL11.glGenLists(1);
            GL11.glNewList(list, GL11.GL_COMPILE);
            try {
                Tessellator mesh = Tessellator.instance;
                // Keep vertices local so float rounding cannot move the shell into the terrain.
                mesh.setTranslation(-anchor.x, -anchor.y, -anchor.z);
                mesh.startDrawingQuads();
                shadeCells(mesh, cleared, REMOVED, alpha);
                mesh.draw();
            } finally {
                Tessellator.instance.setTranslation(0, 0, 0);
                GL11.glEndList();
            }
            replaced = new Replaced(list, overwritten);
            replacedLists.put(key, replaced);
            revisionAirSeen = null;
        }
        beginRemovalShell();
        GL11.glPushMatrix();
        GL11.glTranslated(anchor.x - frame.originX, anchor.y - frame.originY, anchor.z - frame.originZ);
        GL11.glCallList(replaced.list);
        GL11.glPopMatrix();
        GL11.glDisable(GL11.GL_POLYGON_OFFSET_FILL);
        return replaced.overwritten.size();
    }

    private static void beginRemovalShell() {
        GL11.glDisable(GL11.GL_TEXTURE_2D);
        GL11.glEnable(GL11.GL_CULL_FACE);
        GL11.glEnable(GL11.GL_POLYGON_OFFSET_FILL);
        GL11.glPolygonOffset(-2f, -4f);
        GL11.glCullFace(GL11.GL_BACK);
        GL11.glFrontFace(GL11.GL_CCW);
        // A shell on the old blocks' outer faces, under the ghosts and without depth, so the real blocks hide its
        // far side.
        GL11.glDepthMask(false);
        GL11.glDepthFunc(GL11.GL_LEQUAL);
    }

    private record Replaced(int list, Set<BlockPos> overwritten) {}

    private void replacedCells(BlockClipboard clipboard, BlockPos anchor, boolean airClears, boolean skipSelected,
        Set<BlockPos> overwritten, Set<BlockPos> cleared) {
        World world = mc.theWorld;
        Set<BlockPos> filled = new HashSet<>();
        for (BlockClipboard.Cell cell : clipboard.cells) {
            BlockPos pos = anchor.add(cell.offset);
            if (airClears) filled.add(pos);
            if (!removable(world, pos, skipSelected)) continue;
            Block placed = Block.getBlockFromName(cell.block.registry());
            if (world.getBlock(pos.x, pos.y, pos.z) != placed
                || world.getBlockMetadata(pos.x, pos.y, pos.z) != cell.block.metadata()) overwritten.add(pos);
        }
        Cuboid span = new Cuboid(anchor, anchor.add(clipboard.extent));
        if (airClears && span.volume() <= MAX_REPLACED_SPAN) {
            for (BlockPos pos : span)
                if (!filled.contains(pos) && removable(world, pos, skipSelected)) cleared.add(pos);
        }
    }

    private boolean removable(World world, BlockPos pos, boolean skipSelected) {
        return world.blockExists(pos.x, pos.y, pos.z) && !world.getBlock(pos.x, pos.y, pos.z)
            .isAir(world, pos.x, pos.y, pos.z) && !(skipSelected && state.selection.allows(pos.x, pos.y, pos.z));
    }

    /**
     * Frees the removed-block marks no placement drew this frame, and hides the blocks this frame's placements
     * overwrite once they hold still briefly, so a preview following the cursor does not rebuild chunks every frame.
     */
    private void sweepReplaced() {
        // project() already restored the terrain. Retain the compiled shells for release.
        if (state.original) return;
        Iterator<Map.Entry<Object, Replaced>> lists = replacedLists.entrySet()
            .iterator();
        while (lists.hasNext()) {
            Map.Entry<Object, Replaced> entry = lists.next();
            if (replacedUsed.contains(entry.getKey())) continue;
            GL11.glDeleteLists(entry.getValue().list, 1);
            lists.remove();
            revisionAirSeen = null;
        }
        replacedUsed.clear();
        Set<BlockPos> air = state.revisingShape && state.tool == Tool.SHAPE
            && shapePreview != null
            && shapePreview.count() > 0
            && showGhost() ? state.revisionAir : Collections.emptySet();
        long now = System.nanoTime();
        if (air != revisionAirSeen) {
            Set<BlockPos> next = overwritten(air);
            revisionAirSeen = air;
            // A periodic rescan may have produced a new shell for exactly the same destinations.
            if (!next.equals(overwrittenSeen)) {
                overwrittenSeen = next;
                overwrittenSince = now;
            }
        }
        // Restore the old terrain immediately on movement. Hide new destinations only once the preview settles.
        MoveHiding.setReplaced(now - overwrittenSince > HIDE_SETTLE_NANOS ? overwrittenSeen : Collections.emptySet());
    }

    /** Single placements can share their finished set. Only overlapping previews need a union. */
    private Set<BlockPos> overwritten(Set<BlockPos> air) {
        Set<BlockPos> cells = air;
        Set<BlockPos> union = null;
        for (Replaced replaced : replacedLists.values()) {
            if (replaced.overwritten.isEmpty()) continue;
            if (cells.isEmpty()) cells = replaced.overwritten;
            else {
                if (union == null) union = new HashSet<>(cells);
                union.addAll(replaced.overwritten);
            }
        }
        return union == null ? cells : union;
    }

    /** Where the turned clipboard's minimum corner lands, relative to its unturned minimum corner. */
    private static BlockPos turnedMin(BlockClipboard clipboard, BlockTransform turn) {
        Cuboid span = clipboard.span(new BlockPos(0, 0, 0));
        return turn.apply(span, span).min;
    }

    /**
     * Turns and mirrors a clipboard's positions and facings the same way the server will, relative to the turned
     * minimum corner.
     */
    private static BlockClipboard turn(BlockClipboard clipboard, BlockTransform turn) {
        Cuboid span = clipboard.span(new BlockPos(0, 0, 0));
        Cuboid landed = turn.apply(span, span);
        List<BlockClipboard.Cell> cells = new ArrayList<>(clipboard.cells.size());
        for (BlockClipboard.Cell cell : clipboard.cells) {
            BlockPos pos = turn.apply(cell.offset, span);
            Block block = Block.getBlockFromName(cell.block.registry());
            int metadata = block == null ? cell.block.metadata()
                : BlockOrientation.transform(block, cell.block.metadata(), turn);
            cells.add(
                new BlockClipboard.Cell(
                    new BlockPos(pos.x - landed.min.x, pos.y - landed.min.y, pos.z - landed.min.z),
                    new BlockVariant(cell.block.registry(), metadata)));
        }
        return new BlockClipboard(
            new BlockPos(landed.max.x - landed.min.x, landed.max.y - landed.min.y, landed.max.z - landed.min.z),
            cells);
    }

    private void rebuildMove(int[] ids) {
        clearMove();
        movingRevision = state.selection.revision();
        movingBoxes = dragSource == null ? new ArrayList<>(state.selection.outlines()) : List.of(dragSource);
        movingSpan = Cuboid.span(movingBoxes);
        movingFrom = movingSpan.min;
        movingIds = ids;
        movingUnloaded = Arrays.stream(ids)
            .anyMatch(id -> id < 0);
        moving = snapshot(ids);
    }

    /** Rebuilds the preview when blocks under the selection change, such as when a confirmed move lands. */
    private void watchWorld() {
        if (watchedWorld == mc.theWorld) return;
        if (watchedWorld != null) watchedWorld.removeWorldAccess(sourceWatch);
        watchedWorld = mc.theWorld;
        if (watchedWorld != null) watchedWorld.addWorldAccess(sourceWatch);
    }

    private void sourceChanged(int x0, int y0, int z0, int x1, int y1, int z1) {
        isolation.changed(x0, y0, z0, x1, y1, z1);
        regionErase.changed(x0, y0, z0, x1, y1, z1);
        if (vegetationTerrain != null && vegetationTerrain.intersects(x0, y0, z0, x1, y1, z1))
            vegetationTerrain.dirty = true;
        if (sculptTerrain != null && sculptTerrain.intersects(x0, z0, x1, z1)) {
            sculptTerrain = null;
            targetKey = null;
        }
        Cuboid span = movingSpan;
        if (moving != null && span != null
            && x1 >= span.min.x
            && x0 <= span.max.x
            && y1 >= span.min.y
            && y0 <= span.max.y
            && z1 >= span.min.z
            && z0 <= span.max.z) {
            movingStale = true;
            movingChanged = System.nanoTime();
        }
    }

    /** Releases the world listener, the compiled previews, and the hidden source blocks. */
    public void close() {
        if (watchedWorld != null) watchedWorld.removeWorldAccess(sourceWatch);
        watchedWorld = null;
        denseHulls.values()
            .forEach(HullMesh::close);
        denseHulls.clear();
        isolation.close();
        closeShape();
        regionErase.close();
        targetScan = null;
        targetKey = null;
        sculptTerrain = null;
        state.previewMaterials = null;
        roleHighlight.close();
        highlighted = null;
        difference.close();
        clearMove();
        closePlacement();
        clearPaste();
        ghostKey = null;
        vegetationTerrain = null;
        ghostCells = Collections.emptyMap();
        ghost = null;
        clearStackAround();
        for (Replaced replaced : replacedLists.values()) GL11.glDeleteLists(replaced.list, 1);
        replacedLists.clear();
        replacedUsed.clear();
        revisionAirSeen = null;
        overwrittenSeen = Collections.emptySet();
        MoveHiding.clear();
    }

    private void clearMove() {
        moving = null;
        state.moveBlockEntities = false;
        turned = null;
        turnedBy = null;
        movingSpan = null;
        movingBoxes = null;
        movingIds = null;
        movingStale = false;
        deleteShadow();
    }

    private void deleteShadow() {
        shadowKey = null;
        if (shadowList >= 0) GL11.glDeleteLists(shadowList, 1);
        shadowList = -1;
    }

    /** Larger selections are not scanned for a move preview; their moved bounds still show. */
    private List<Cuboid> movePreviewBoxes() {
        if (dragSource != null) return dragSource.volume() <= MAX_MOVE_PREVIEW_VOLUME ? List.of(dragSource) : List.of();
        return state.selection.count() <= MAX_MOVE_PREVIEW_VOLUME ? state.selection.disjointSnapshot()
            : Collections.emptyList();
    }

    /** Block ID and metadata per selected cell: 0 for air, -1 for unloaded. Cheap enough to compare every refresh. */
    private int[] scanMove() {
        World world = mc.theWorld;
        List<Cuboid> boxes = movePreviewBoxes();
        long volume = 0;
        for (Cuboid box : boxes) volume += box.volume();
        int[] ids = new int[(int) volume];
        int i = 0;
        for (Cuboid box : boxes) {
            for (BlockPos pos : box) {
                if (!loadedColumn(world, pos.x, pos.z)) {
                    ids[i++] = -1;
                    continue;
                }
                Block block = world.getBlock(pos.x, pos.y, pos.z);
                ids[i++] = block.isAir(world, pos.x, pos.y, pos.z) ? 0
                    : Block.getIdFromBlock(block) << 4 | world.getBlockMetadata(pos.x, pos.y, pos.z);
            }
        }
        return ids;
    }

    private BlockClipboard snapshot(int[] ids) {
        List<BlockClipboard.Cell> cells = new ArrayList<>();
        boolean blockEntities = false;
        int i = 0;
        for (Cuboid box : movePreviewBoxes()) {
            for (BlockPos pos : box) {
                int id = ids[i++];
                if (id <= 0) continue;
                Block block = Block.getBlockById(id >> 4);
                blockEntities |= block.hasTileEntity(id & 15);
                cells.add(
                    new BlockClipboard.Cell(
                        new BlockPos(pos.x - movingFrom.x, pos.y - movingFrom.y, pos.z - movingFrom.z),
                        new BlockVariant(String.valueOf(Block.blockRegistry.getNameForObject(block)), id & 15)));
            }
        }
        state.moveBlockEntities = blockEntities;
        BlockPos max = movingSpan.max;
        return new BlockClipboard(
            new BlockPos(max.x - movingFrom.x, max.y - movingFrom.y, max.z - movingFrom.z),
            cells);
    }

    private void drawShadow(BlockPos offset) {
        GL11.glDisable(GL11.GL_TEXTURE_2D);
        GL11.glEnable(GL11.GL_CULL_FACE);
        GL11.glCullFace(GL11.GL_BACK);
        GL11.glFrontFace(GL11.GL_CCW);
        GL11.glEnable(GL11.GL_POLYGON_OFFSET_FILL);
        GL11.glPolygonOffset(-1f, -1f);
        // Clear of the source, no left cell is refilled, so every such offset shares one compiled shadow.
        BlockTransform turn = state.moveTransform;
        Cuboid to = turn.apply(movingSpan, movingSpan)
            .translated(offset);
        boolean overlaps = to.max.x >= movingSpan.min.x && to.min.x <= movingSpan.max.x
            && to.max.y >= movingSpan.min.y
            && to.min.y <= movingSpan.max.y
            && to.max.z >= movingSpan.min.z
            && to.min.z <= movingSpan.max.z;
        // Moved air clears the blocks it lands on, so that tint depends on the exact offset.
        Object key = overlaps || !state.moveSkipAir ? Arrays.asList(offset, turn, state.moveSkipAir) : null;
        if (shadowList < 0 || !Objects.equals(key, shadowKey)) {
            if (shadowList < 0) shadowList = GL11.glGenLists(1);
            shadowKey = key;
            GL11.glNewList(shadowList, GL11.GL_COMPILE);
            try {
                compileShadow(offset);
            } finally {
                GL11.glEndList();
            }
        }
        // Vertices are relative to the block grid so the list stays valid while the camera moves.
        GL11.glPushMatrix();
        GL11.glTranslated(-frame.originX, -frame.originY, -frame.originZ);
        // Lay down the nearest shadow surface first, then tint only it, so stacked faces read as one thin layer.
        GL11.glColorMask(false, false, false, false);
        GL11.glDepthMask(true);
        GL11.glCallList(shadowList);
        GL11.glColorMask(true, true, true, true);
        GL11.glDepthMask(false);
        GL11.glDepthFunc(GL11.GL_EQUAL);
        GL11.glCallList(shadowList);
        GL11.glDepthFunc(GL11.GL_LEQUAL);
        GL11.glPopMatrix();
        GL11.glDisable(GL11.GL_POLYGON_OFFSET_FILL);
    }

    private void compileShadow(BlockPos offset) {
        Set<BlockPos> shadow = new HashSet<>();
        for (BlockClipboard.Cell cell : moving.cells) {
            BlockPos pos = movingFrom.add(cell.offset);
            // Moved blocks overwrite the destination, so only cells outside it are left empty.
            BlockPos from = state.moveTransform
                .source(new BlockPos(pos.x - offset.x, pos.y - offset.y, pos.z - offset.z), movingSpan);
            if (!state.selection.allows(from.x, from.y, from.z)) shadow.add(pos);
        }
        Tessellator mesh = Tessellator.instance;
        mesh.startDrawingQuads();
        shadeCells(mesh, shadow, MOVE_SHADOW, 0.62f);
        Set<BlockPos> cleared = clearedByMove(offset);
        state.moveCleared = cleared.size();
        shadeCells(mesh, cleared, REMOVED, REMOVED_ALPHA);
        mesh.draw();
    }

    /**
     * Blocks outside the selection that moved air would replace. Skip Air leaves them, so the preview tints nothing.
     */
    private Set<BlockPos> clearedByMove(BlockPos offset) {
        Set<BlockPos> cleared = new HashSet<>();
        if (state.moveSkipAir || movePreviewBoxes().isEmpty()) return cleared;
        Set<BlockPos> filled = new HashSet<>();
        for (BlockClipboard.Cell cell : moving.cells) filled.add(movingFrom.add(cell.offset));
        World world = mc.theWorld;
        BlockTransform turn = state.moveTransform;
        for (Cuboid box : movingBoxes) {
            for (BlockPos from : box) {
                if (filled.contains(from)) continue;
                BlockPos pos = turn.apply(from, movingSpan)
                    .add(offset);
                // Selected cells are hidden already; the vacated shadow covers them.
                if (state.selection.allows(pos.x, pos.y, pos.z) || !world.blockExists(pos.x, pos.y, pos.z)
                    || world.getBlock(pos.x, pos.y, pos.z)
                        .isAir(world, pos.x, pos.y, pos.z))
                    continue;
                cleared.add(pos);
            }
        }
        return cleared;
    }

    static void shadeCells(Tessellator mesh, Set<BlockPos> cells, int color, float alpha) {
        for (BlockPos pos : cells) {
            for (int side = 0; side < FACES.length; side++) {
                ForgeDirection face = ForgeDirection.getOrientation(side);
                if (cells.contains(new BlockPos(pos.x + face.offsetX, pos.y + face.offsetY, pos.z + face.offsetZ)))
                    continue;
                shadeFace(mesh, pos.x, pos.y, pos.z, side, color, alpha);
            }
        }
    }

    static void eraseFace(Tessellator mesh, int x, int y, int z, int side) {
        shadeFace(mesh, x, y, z, side, REMOVED, REMOVED_ALPHA);
    }

    private static void shadeFace(Tessellator mesh, int x, int y, int z, int side, int color, float alpha) {
        float light = SHADE[side] / 255f;
        mesh.setColorRGBA_F((color >> 16 & 255) * light, (color >> 8 & 255) * light, (color & 255) * light, alpha);
        for (int corner : FACES[side]) mesh.addVertex(x + (corner & 1), y + (corner >> 1 & 1), z + (corner >> 2 & 1));
    }

    void inspectTarget(BuildRequest request, boolean browsing, int resultSerial) {
        if (state.previewingRecolor() || request instanceof BuildRequest.Sculpt) watchWorld();
        if (!(request instanceof BuildRequest.Sculpt)) sculptTerrain = null;
        browsingOutput = browsing;
        state.previewMaterials = null;
        BlockMask mask = state.mask();
        boolean region = request instanceof BuildRequest.Erase erase && erase.mode() == BuildRequest.Erase.Mode.REGION;
        if (!region) regionErase.close();
        eraseWholeRegion = false;
        if (region || request == null) {
            state.impact = null;
            targetKey = null;
            targetScan = null;
            clearTarget();
            state.targetPreviewStatus = "";
            state.invalidRecolor = false;
            state.targetPreviewIncomplete = false;
            if (region) {
                watchWorld();
                BuildRequest.Erase edit = (BuildRequest.Erase) request;
                state.targetPreviewStatus = regionErase
                    .update(mc.theWorld, state.selection.revision(), edit.selection(), edit.filter(), mask);
                eraseWholeRegion = !regionErase.ready() && mask == null && edit.filter() == null;
            }
            return;
        }
        long tick = mc.theWorld.getTotalWorldTime() / 20;
        // Erase's Replace Nearby can issue the same request as Fill with different preview rules.
        boolean fill = state.tool == Tool.FILL;
        Object key = Arrays.asList(request, mask, fill, resultSerial, mc.theWorld);
        boolean changed = !key.equals(targetKey);
        // A periodic refresh can span several frames. Keep the last complete view until its replacement is ready.
        if (changed || targetScan == null && tick != targetTick) {
            targetScan = new TargetPreview(mc.theWorld, mask, fill, tick == targetTick ? sculptTerrain : null);
            targetKey = key;
        }
        if (targetScan != null) {
            TargetPreview.Changes changes = targetScan.read(request);
            if (!targetScan.scanning()) {
                sculptTerrain = targetScan.sculptTerrain;
                setTarget(changes);
                refreshTarget(request, mask, fill, targetScan);
                targetMaterials = null;
                targetTick = tick;
                targetScan = null;
            } else if (changed) clearTarget();
        }
        // The shape preview clears the affected count each frame, including while reusing a stationary ghost.
        if (request instanceof BuildRequest.Sculpt || request instanceof PaintStroke)
            state.affected = targetChanges.size();
        // Keep Apply tied to the committed edit. Choosing the displayed block can reuse this exact result.
        if (!browsing) {
            if (targetMaterials == null && !state.hoveringTarget()
                && !(state.tool == Tool.DEFORM && state.formulaBrush)) {
                BlockCounts counts = targetChanges.incomingCounts(targetExact);
                if (counts != null)
                    targetMaterials = new EditorState.PreviewMaterials(request, mask, resultSerial, counts);
            }
            state.previewMaterials = targetMaterials;
            state.impact = targetImpact;
            state.targetPreviewStatus = targetStatus == null ? targetScan.progress() : targetStatus;
            state.invalidRecolor = invalidPart;
            state.targetPreviewIncomplete = !fill && !targetExact;
        }
    }

    private void clearTarget() {
        setTarget(TargetPreview.Changes.EMPTY);
        targetMaterials = null;
        targetImpact = null;
        targetLimited = false;
        targetStatus = null;
        targetExact = false;
        invalidPart = false;
    }

    /** A model-budget failure still permits a cheap check of the actual selected chunk columns. */
    private boolean missingFillChunk(BuildRequest request) {
        List<Cuboid> boxes = request instanceof BuildRequest.Fill fill ? fill.selection()
            : ((BuildRequest.Replace) request).selection();
        for (Cuboid part : boxes) {
            for (int x = part.min.x >> 4; x <= part.max.x >> 4; x++) {
                for (int z = part.min.z >> 4; z <= part.max.z >> 4; z++) {
                    if (!mc.theWorld.blockExists(x << 4, 0, z << 4)
                        || mc.theWorld.getChunkFromBlockCoords(x << 4, z << 4)
                            .isEmpty())
                        return true;
                }
            }
        }
        return false;
    }

    private void refreshTarget(BuildRequest request, BlockMask mask, boolean fill, TargetPreview preview) {
        invalidPart = preview.invalidPart != null;
        targetLimited = preview.limited && preview.formulaProblem() == null;
        targetExact = preview.exact();
        int count = targetChanges.size();
        targetImpact = fill
            ? new EditorState.Impact(
                request,
                mask,
                preview.matched,
                preview.masked,
                count,
                preview.limited,
                preview.unloaded || preview.limited && missingFillChunk(request))
            : null;
        String blocks = count == 1 ? "1 block" : count + " blocks";
        if (request instanceof BuildRequest.Sculpt || request instanceof PaintStroke) {
            if (targetExact && !targetChanges.removals()
                .isEmpty()) {
                int removed = targetChanges.removals()
                    .size();
                targetStatus = (count == removed ? "" : (count - removed) + " place · ") + removed + " remove";
                return;
            }
        }
        targetStatus = preview.invalidPart != null
            ? "Unsupported part at " + preview.invalidPart + " · choose a registered cube"
            : preview.formulaProblem() != null ? preview.formulaProblem()
                : preview.unloaded ? "Preview incomplete · unloaded chunks"
                    : preview.limited ? "Partial preview · block limit reached" : blocks + " in preview";
    }

    private void setTarget(TargetPreview.Changes changes) {
        if (changes.equals(targetChanges)) return;
        targetChanges = changes;
        targetGhost = null;
        difference.invalidate();
    }

    private void drawTarget() {
        // A replacement marker looks the same for every material. Show the candidate until the picker lets go.
        if (!state.previewingRecolor() && state.fillDifferences && canShowDifferences()) {
            // Draw directly over the original terrain. No block models or hidden world cells are needed.
            difference.prepare(targetChanges, state.editPin);
            drawGhost(difference.origin(), opacity() * 0.8f, false, () -> {
                GL11.glPolygonOffset(-2f, -4f);
                difference.draw();
            });
            return;
        }
        if (targetChanges.solid() != null) {
            if (placement == null || placement.fill != targetChanges.solid()) {
                closePlacement();
                placement = new PlacementPreview(targetChanges.solid());
            }
            drawModels(placement, targetChanges.first(), state.hoveringTarget() ? opacity() * 0.5f : opacity());
            return;
        }
        boolean additionsOnly = targetChanges.removals()
            .isEmpty()
            && targetChanges.replacements()
                .isEmpty();
        if (targetGhost == null) {
            targetGhost = ghostClipboard(
                targetChanges.incoming(),
                additionsOnly && state.heightBrush() ? placement : null);
            if (targetGhost == null)
                targetGhost = new Ghost(new BlockClipboard(new BlockPos(0, 0, 0), List.of()), targetChanges.first());
        }
        if (state.previewingRecolor()) {
            // Solid cubes cover the source completely. Leave its mesh intact for instantaneous comparison.
            drawPlacement(targetGhost.clipboard, targetGhost.from, 1f, false);
            if (placement != null && !placement.coversTerrain())
                drawReplaced(targetGhost.clipboard, targetGhost.from, false, false, targetChanges.removals());
            return;
        }
        if (!additionsOnly)
            drawReplaced(targetGhost.clipboard, targetGhost.from, false, false, targetChanges.removals());
        if (!targetGhost.clipboard.cells.isEmpty()) drawPlacement(
            targetGhost.clipboard,
            targetGhost.from,
            state.hoveringTarget() ? opacity() * 0.5f : opacity(),
            false);
    }

    private void drawEditPreview() {
        if (state.tool == Tool.VEGETATION && state.selection.count() > 0) {
            updateVegetation();
        } else {
            vegetationTerrain = null;
            state.scatterScanning = state.scatterTooLarge = false;
            Map<BlockPos, BlockVariant> cells = shapePreview != null && state.tool == Tool.SHAPE ? shapeGhost : null;
            if (!Objects.equals(ghostKey, cells)) {
                ghostKey = cells;
                publishGhost(cells == null ? Collections.emptyMap() : cells, 0);
            }
        }
        if (ghost != null && showGhost())
            drawRotating(() -> drawPlacement(ghost.clipboard, ghost.from, opacity(), false));
    }

    private void publishGhost(Map<BlockPos, BlockVariant> cells, int copies) {
        state.scatterCopies = copies;
        // Keep the compiled preview when a periodic rescan finds the same blocks.
        if (!cells.equals(ghostCells)) {
            ghostCells = cells;
            ghost = ghostClipboard(cells);
        }
    }

    /** Keep the previous complete result during a world refresh, but never across a change of inputs. */
    private void updateVegetation() {
        BlockMask mask = state.mask();
        Scatter.Settings settings = state.scatter
            ? new Scatter.Settings(
                state.vegetationDensity,
                state.scatterSpacing,
                state.scatterTurn,
                state.scatterMirror,
                state.vegetationSeed)
            : null;
        VegetationArea area = new VegetationArea(mc.theWorld, state.selection.revision(), state.scatter);
        if (vegetationTerrain != null && !vegetationTerrain.area.equals(area)) vegetationTerrain = null;
        Object key = state.scatter ? Arrays.asList(area, mask, scatterSources, settings, state.scatterFoundation)
            : Arrays.asList(area, mask, state.vegetation, state.vegetationDensity, state.vegetationSeed);
        long tick = mc.theWorld.getTotalWorldTime();
        VegetationScan scan = ghostKey instanceof VegetationScan current ? current : null;
        if (scan == null || !key.equals(scan.key)) {
            publishGhost(Collections.emptyMap(), 0);
            state.scatterScanning = state.scatter;
            state.scatterTooLarge = false;
            scan = null;
        }
        boolean hasSources = !state.scatter || !scatterSources.isEmpty();
        boolean terrainChanged = hasSources && vegetationTerrain != null && vegetationTerrain.dirty;
        boolean refresh = scan != null && scan.refreshDue(tick);
        if (scan == null || refresh || terrainChanged) {
            scan = new VegetationScan(key);
            ghostKey = scan;
            if (vegetationTerrain != null || SelectionShapes.columns(state.selection.outlines()) <= MAX_GHOST_COLUMNS) {
                if (hasSources) {
                    if (terrainChanged) state.scatterScanning = state.scatter;
                    if (refresh || terrainChanged || vegetationTerrain == null) {
                        watchWorld();
                        vegetationTerrain = new VegetationTerrain(area, state.selection.disjointSnapshot());
                    }
                    // Changing settings can resume any unfinished terrain work.
                    scan.steps.until(vegetationTerrain.steps::step);
                    if (state.scatter) scatterPreview(scan, vegetationTerrain, settings, mask);
                    else plantPreview(scan, vegetationTerrain, mask);
                }
            } else state.scatterTooLarge = state.scatter;
        }
        if (scan.advance(tick)) {
            state.scatterScanning = false;
            publishGhost(scan.cells, scan.copies);
        }
    }

    private record VegetationArea(World world, long revision, boolean scatter) {}

    private static final class VegetationTerrain {

        private final VegetationArea area;
        private final List<Cuboid> selection;
        private final PlanSteps steps = new PlanSteps();
        private final Scatter.Ground ground;
        private final List<BlockPos> plantBases = new ArrayList<>();
        private boolean dirty;

        VegetationTerrain(VegetationArea area, List<Cuboid> selection) {
            this.area = area;
            this.selection = selection;
            ground = area.scatter() ? ScatterPlan.sampleGround(steps, area.world(), selection) : null;
            if (!area.scatter()) samplePlantBases();
        }

        private void samplePlantBases() {
            World world = area.world();
            Set<BlockPos> visited = new HashSet<>();
            for (Cuboid box : selection) {
                steps.each(box.withHeight(0, 0)::chunkOrder, column -> {
                    if (!visited.add(column) || !world.blockExists(column.x, 0, column.z)) return;
                    BlockPos base = new BlockPos(column.x, world.getHeightValue(column.x, column.z), column.z);
                    if (base.y < 1 || base.y >= world.getHeight()
                        || selection.stream()
                            .noneMatch(bounds -> bounds.contains(base.x, base.y, base.z)))
                        return;
                    Block soil = world.getBlock(base.x, base.y - 1, base.z);
                    if (soil == Blocks.grass || soil == Blocks.dirt) plantBases.add(base);
                });
            }
        }

        boolean intersects(int x0, int y0, int z0, int x1, int y1, int z1) {
            for (Cuboid box : selection) {
                // Plants use the column's top surface. Scatter also reads support just below the selection.
                if (x1 >= box.min.x && x0 <= box.max.x
                    && (!area.scatter() || y1 >= box.min.y - 1 && y0 <= box.max.y)
                    && z1 >= box.min.z
                    && z0 <= box.max.z) return true;
            }
            return false;
        }
    }

    static final class VegetationScan {

        private final Object key;
        final PlanSteps steps = new PlanSteps();
        final Map<BlockPos, BlockVariant> cells = new LinkedHashMap<>();
        private int copies;
        private boolean complete;
        private long finished;

        VegetationScan(Object key) {
            this.key = key;
        }

        void plant(Map<BlockPos, BlockVariant> plant, Predicate<BlockPos> allowed) {
            for (BlockPos pos : plant.keySet()) {
                if (cells.containsKey(pos) || !allowed.test(pos)) return;
            }
            cells.putAll(plant);
        }

        boolean refreshDue(long tick) {
            return complete && (tick < finished || tick - finished >= 10);
        }

        /** World reads stay on the render thread. Yield after two milliseconds or 4096 steps, whichever comes first. */
        boolean advance(long tick) {
            if (complete) return false;
            long start = System.nanoTime();
            for (int i = 0; i < 4096; i++) {
                if (steps.step()) {
                    complete = true;
                    finished = tick;
                    return true;
                }
                if (System.nanoTime() - start >= 2_000_000L) break;
            }
            return false;
        }
    }

    private record Ghost(BlockClipboard clipboard, BlockPos from) {}

    private static Ghost ghostClipboard(Map<BlockPos, BlockVariant> cells) {
        return ghostClipboard(cells, null);
    }

    private static Ghost ghostClipboard(Map<BlockPos, BlockVariant> cells, PlacementPreview previous) {
        if (cells.isEmpty()) return null;
        int minX = Integer.MAX_VALUE, minY = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE;
        int maxX = Integer.MIN_VALUE, maxY = Integer.MIN_VALUE, maxZ = Integer.MIN_VALUE;
        for (BlockPos pos : cells.keySet()) {
            minX = Math.min(minX, pos.x);
            minY = Math.min(minY, pos.y);
            minZ = Math.min(minZ, pos.z);
            maxX = Math.max(maxX, pos.x);
            maxY = Math.max(maxY, pos.y);
            maxZ = Math.max(maxZ, pos.z);
        }
        BlockPos from = new BlockPos(minX, minY, minZ);
        if (previous != null) {
            BlockClipboard reused = previous.matchingBrush(cells, from);
            if (reused != null) return new Ghost(reused, from);
        }
        List<BlockClipboard.Cell> list = new ArrayList<>(cells.size());
        cells.forEach(
            (pos, block) -> list
                .add(new BlockClipboard.Cell(new BlockPos(pos.x - from.x, pos.y - from.y, pos.z - from.z), block)));
        return new Ghost(new BlockClipboard(new BlockPos(maxX - minX, maxY - minY, maxZ - minZ), list), from);
    }

    public Map<BlockPos, BlockVariant> vegetationPreview() {
        return Map.copyOf(ghostCells);
    }

    /** Reject masked copies before they reserve space, just as the server does. */
    private void scatterPreview(VegetationScan scan, VegetationTerrain terrain, Scatter.Settings settings,
        BlockMask mask) {
        List<ScatterPlan.Copy> copies = ScatterPlan.plan(
            scan.steps,
            terrain.area.world(),
            terrain.selection,
            terrain.ground,
            scatterSources,
            settings,
            state.scatterFoundation,
            pos -> mask == null || maskAllows(mask, pos));
        scan.steps.sequence(
            copies,
            (copy, candidate) -> candidate.each(
                copy.blocks(),
                block -> {
                    if (scan.cells.size() <= MAX_MODELED_CLIPBOARD_CELLS) scan.cells.put(block.pos(), block.block());
                }));
        scan.steps.then(() -> {
            if (scan.cells.size() > MAX_MODELED_CLIPBOARD_CELLS) scan.cells.clear();
            else scan.copies = copies.size();
        });
    }

    /** Mirrors the server's planting: one plant per selected grass or dirt column, whole or not at all. */
    private void plantPreview(VegetationScan scan, VegetationTerrain terrain, BlockMask mask) {
        World world = terrain.area.world();
        Vegetation request = new Vegetation(
            terrain.selection,
            state.vegetation,
            state.vegetationDensity,
            state.vegetationSeed);
        Predicate<BlockPos> allowed = pos -> pos.y >= 0 && pos.y < world.getHeight()
            && state.selection.allows(pos.x, pos.y, pos.z)
            && world.blockExists(pos.x, pos.y, pos.z)
            && world.getBlock(pos.x, pos.y, pos.z) == Blocks.air
            && (mask == null || maskAllows(mask, pos));
        scan.steps.each(terrain.plantBases, base -> scan.plant(request.plantAt(base), allowed));
    }

    private void drawPlacement(BlockClipboard clipboard, BlockPos anchor, float opacity, boolean showBounds) {
        if (clipboard.cells.size() > MAX_MODELED_CLIPBOARD_CELLS) {
            closePlacement();
            if (showBounds) addBounds(new Cuboid(anchor, anchor.add(clipboard.extent)));
            return;
        }
        if (placement == null || placement.clipboard != clipboard) {
            PlacementPreview previous = placement;
            // Moved blocks keep the light of where they stand now, so entering the tool looks seamless.
            placement = clipboard == moving ? new PlacementPreview(clipboard, mc.theWorld, movingFrom)
                : clipboard == turned ? new PlacementPreview(clipboard, mc.theWorld, turnedFrom)
                    : state.previewingRecolor()
                        ? new PlacementPreview(clipboard, mc.theWorld, anchor, null, targetChanges.parts())
                        : new PlacementPreview(clipboard, null, null, previous);
            if (previous != null) previous.close();
        }
        drawModels(placement, anchor, opacity);
        if (showBounds) addBounds(new Cuboid(anchor, anchor.add(clipboard.extent)));
    }

    private void drawModels(PlacementPreview model, BlockPos anchor, float opacity) {
        mc.getTextureManager()
            .bindTexture(TextureMap.locationBlocksTexture);
        drawGhost(anchor, opacity, model.lit(), model::draw);

        if (!model.outlines.isEmpty()) {
            // Blocks that render only in a live world show as cubes in their map color; unknown blocks as invalid.
            Map<Integer, Set<BlockPos>> cubes = new HashMap<>();
            for (BlockPos offset : model.outlines) {
                int color = model.mapColor(offset);
                if (color < 0) keyedOutline(bounds(new Cuboid(anchor.add(offset), anchor.add(offset))), INVALID);
                else cubes.computeIfAbsent(color, c -> new HashSet<>())
                    .add(anchor.add(offset));
            }
            GL11.glDisable(GL11.GL_TEXTURE_2D);
            GL11.glEnable(GL11.GL_CULL_FACE);
            GL11.glPushMatrix();
            try {
                GL11.glTranslated(-frame.originX, -frame.originY, -frame.originZ);
                Tessellator mesh = Tessellator.instance;
                mesh.startDrawingQuads();
                cubes.forEach((color, cells) -> shadeCells(mesh, cells, color, opacity));
                mesh.draw();
            } finally {
                GL11.glPopMatrix();
            }
        }
    }

    private void drawGhost(BlockPos anchor, float opacity, boolean lit, Runnable draw) {
        GL11.glPushAttrib(
            GL11.GL_ENABLE_BIT | GL11.GL_COLOR_BUFFER_BIT | GL11.GL_POLYGON_BIT | GL11.GL_DEPTH_BUFFER_BIT);
        GL11.glPushMatrix();
        try {
            GL11.glTranslated(anchor.x - frame.originX, anchor.y - frame.originY, anchor.z - frame.originZ);
            GL11.glEnable(GL11.GL_TEXTURE_2D);
            GL11.glEnable(GL11.GL_ALPHA_TEST);
            GL11.glEnable(GL11.GL_CULL_FACE);
            GL11.glEnable(GL11.GL_POLYGON_OFFSET_FILL);
            GL11.glPolygonOffset(-1f, -1f);
            GL11.glAlphaFunc(GL11.GL_GREATER, 0.1f);
            if (opacity == 1f && state.previewingRecolor()) {
                // Full strength means the atlas controls alpha. Stained glass keeps its transparency.
                GL11.glEnable(GL11.GL_BLEND);
                OpenGlHelper.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA, GL11.GL_ONE, GL11.GL_ZERO);
                GL11.glAlphaFunc(GL11.GL_GREATER, 0f);
                GL11.glDepthMask(true);
                GL11.glDepthFunc(GL11.GL_LEQUAL);
                if (lit) mc.entityRenderer.enableLightmap(0);
                try {
                    draw.run();
                } finally {
                    if (lit) mc.entityRenderer.disableLightmap(0);
                }
                return;
            }
            // Depth first, so the blend below keeps only the nearest surface: one even layer of glass instead of
            // every hidden face, crossed plant quad and inner leaf stacking up into visible seams. The depth stays
            // written, so later overlays layer over the ghost as over real blocks.
            GL11.glColorMask(false, false, false, false);
            GL11.glDepthMask(true);
            GL11.glDepthFunc(GL11.GL_LEQUAL);
            draw.run();
            GL11.glColorMask(true, true, true, true);
            GL11.glDepthMask(false);
            GL11.glDepthFunc(GL11.GL_EQUAL);
            // The block renderer emits opaque vertex colors. Blend the rendered faces at a fixed opacity.
            GL14.glBlendColor(0f, 0f, 0f, opacity);
            OpenGlHelper.glBlendFunc(
                EXTBlendColor.GL_CONSTANT_ALPHA_EXT,
                EXTBlendColor.GL_ONE_MINUS_CONSTANT_ALPHA_EXT,
                GL11.GL_ONE,
                GL11.GL_ZERO);
            if (lit) mc.entityRenderer.enableLightmap(0);
            draw.run();
            if (lit) mc.entityRenderer.disableLightmap(0);
        } finally {
            GL11.glPopMatrix();
            GL11.glPopAttrib();
        }
    }

    private void drawSectionHighlight() {
        if (highlighted != shapeGhost || !state.sectionHighlight.equals(highlightedSource)) {
            Map<BlockPos, BlockVariant> cells = new HashMap<>();
            previewSection.visit(
                shapePoint,
                previewRepeat,
                (pos, original) -> {
                    if (original.equals(state.sectionHighlight)) cells.put(pos, shapeGhost.get(pos));
                });
            roleHighlight.invalidate();
            roleHighlight.prepare(new TargetPreview.Changes(cells, Set.of(), cells.keySet()), null, false);
            highlighted = shapeGhost;
            highlightedSource = state.sectionHighlight;
        }
        drawGhost(roleHighlight.origin(), 0.55f, false, () -> {
            // The highlight sits on top of the already depth-written preview.
            GL11.glPolygonOffset(-2f, -4f);
            roleHighlight.draw();
        });
    }

    private void drawShape() {
        GL11.glEnable(GL11.GL_CULL_FACE);
        GL11.glCullFace(GL11.GL_BACK);
        GL11.glFrontFace(GL11.GL_CCW);
        GL11.glEnable(GL11.GL_POLYGON_OFFSET_FILL);
        GL11.glPolygonOffset(-1f, -1f);
        bindPreviewTexture();
        GL11.glPushAttrib(GL11.GL_COLOR_BUFFER_BIT | GL11.GL_DEPTH_BUFFER_BIT | GL11.GL_ENABLE_BIT);
        GL11.glPushMatrix();
        try {
            // Use local coordinates so camera motion and other panes can share both depth and color passes.
            BlockPos origin = shapePreview.surface()
                .get(0)
                .position();
            int dx = surfacePin == null ? 0 : shapePoint.x - surfacePin.x;
            int dy = surfacePin == null ? 0 : shapePoint.y - surfacePin.y;
            int dz = surfacePin == null ? 0 : shapePoint.z - surfacePin.z;
            GL11.glTranslated(
                origin.x + dx - frame.originX,
                origin.y + dy - frame.originY,
                origin.z + dz - frame.originZ);
            if (sprites != null) {
                GL11.glEnable(GL11.GL_ALPHA_TEST);
                GL11.glAlphaFunc(GL11.GL_GREATER, 0.1f);
            }
            if (compiledShape != shapePreview || compiledSprites != sprites || compiledOpacity != state.previewOpacity)
                compileShape(origin);
            GL11.glDepthMask(true);
            GL11.glColorMask(false, false, false, false);
            GL11.glCallList(shapeList);
            GL11.glColorMask(true, true, true, true);
            GL11.glDepthMask(false);
            GL11.glDepthFunc(GL11.GL_EQUAL);
            GL11.glCallList(shapeList);
        } finally {
            GL11.glPopMatrix();
            GL11.glPopAttrib();
        }
        GL11.glDisable(GL11.GL_TEXTURE_2D);
        GL11.glDisable(GL11.GL_POLYGON_OFFSET_FILL);
    }

    private void closeShape() {
        if (shapeList != 0) GL11.glDeleteLists(shapeList, 1);
        shapeList = 0;
        compiledShape = null;
        compiledSprites = null;
    }

    private void compileShape(BlockPos origin) {
        if (shapeList == 0) shapeList = GL11.glGenLists(1);
        GL11.glNewList(shapeList, GL11.GL_COMPILE);
        try {
            shapeFaces(origin);
        } finally {
            GL11.glEndList();
        }
        compiledShape = shapePreview;
        compiledSprites = sprites;
        compiledOpacity = state.previewOpacity;
    }

    private void shapeFaces(BlockPos origin) {
        Tessellator mesh = Tessellator.instance;
        mesh.startDrawingQuads();
        for (Surface block : shapePreview.surface()) {
            IIcon[] faces = sprites != null && trimSprites != null && trimCells.contains(block.position()) ? trimSprites
                : sprites;
            for (int side = 0; side < FACES.length; side++) {
                if (!block.exposes(side)) continue;
                float light = SHADE[side];
                if (sprites != null) mesh.setColorRGBA_F(light, light, light, opacity());
                else mesh.setColorRGBA_F(
                    (ADD_BOUNDS >> 16 & 255) / 255f * light,
                    (ADD_BOUNDS >> 8 & 255) / 255f * light,
                    (ADD_BOUNDS & 255) / 255f * light,
                    0.16f);
                drawPreviewFace(mesh, block.position(), side, origin.x, origin.y, origin.z, faces);
            }
        }
        mesh.draw();
    }

    private void bindPreviewTexture() {
        if (sprites != null) {
            GL11.glEnable(GL11.GL_TEXTURE_2D);
            mc.getTextureManager()
                .bindTexture(TextureMap.locationBlocksTexture);
        } else {
            GL11.glDisable(GL11.GL_TEXTURE_2D);
        }
    }

    private void drawPreviewFace(Tessellator mesh, BlockPos pos, int side, double originX, double originY,
        double originZ, IIcon[] sprites) {
        for (int corner : FACES[side]) {
            double x = pos.x - originX + (corner & 1);
            double y = pos.y - originY + ((corner >> 1) & 1);
            double z = pos.z - originZ + ((corner >> 2) & 1);
            if (sprites == null) {
                mesh.addVertex(x, y, z);
            } else {
                IIcon icon = sprites[side];
                boolean uMax = switch (side) {
                    case 2 -> (corner & 1) == 0;
                    case 4 -> (corner & 4) != 0;
                    case 5 -> (corner & 4) == 0;
                    default -> (corner & 1) != 0;
                };
                boolean vMax = side < 2 ? (corner & 4) != 0 : (corner & 2) == 0;
                double u = uMax ? icon.getMaxU() : icon.getMinU();
                double v = vMax ? icon.getMaxV() : icon.getMinV();
                mesh.addVertexWithUV(x, y, z, u, v);
            }
        }
    }

    private static AxisAlignedBB bounds(Cuboid box) {
        return AxisAlignedBB
            .getBoundingBox(box.min.x, box.min.y, box.min.z, box.max.x + 1, box.max.y + 1, box.max.z + 1);
    }

    private static void color(Tessellator mesh, int color, float alpha) {
        mesh.setColorRGBA(color >> 16 & 255, color >> 8 & 255, color & 255, Math.round(alpha * 255));
    }

    private void vertex(Tessellator mesh, int corner, double x0, double y0, double z0, double x1, double y1,
        double z1) {
        double pad = OFFSET * 2;
        mesh.addVertex(
            ((corner & 1) == 0 ? x0 - pad : x1 + pad) - frame.originX,
            ((corner & 2) == 0 ? y0 - pad : y1 + pad) - frame.originY,
            ((corner & 4) == 0 ? z0 - pad : z1 + pad) - frame.originZ);
    }

    private final class SourceWatch implements IWorldAccess {

        @Override
        public void markBlockForUpdate(int x, int y, int z) {
            sourceChanged(x, y, z, x, y, z);
        }

        @Override
        public void markBlockForRenderUpdate(int x, int y, int z) {}

        @Override
        public void markBlockRangeForRenderUpdate(int x0, int y0, int z0, int x1, int y1, int z1) {
            // Chunk data packets arrive as range updates rather than per-block ones.
            if (state.previewingRecolor() && x1 - x0 >= 15 && z1 - z0 >= 15) state.recolor.chunkUpdated();
            sourceChanged(x0, y0, z0, x1, y1, z1);
        }

        @Override
        public void playSound(String sound, double x, double y, double z, float volume, float pitch) {}

        @Override
        public void playSoundToNearExcept(EntityPlayer player, String sound, double x, double y, double z, float volume,
            float pitch) {}

        @Override
        public void spawnParticle(String particle, double x, double y, double z, double vx, double vy, double vz) {}

        @Override
        public void onEntityCreate(Entity entity) {}

        @Override
        public void onEntityDestroy(Entity entity) {}

        @Override
        public void playRecord(String record, int x, int y, int z) {}

        @Override
        public void broadcastSound(int sound, int x, int y, int z, int data) {}

        @Override
        public void playAuxSFX(EntityPlayer player, int sound, int x, int y, int z, int data) {}

        @Override
        public void destroyBlockPartially(int breaker, int x, int y, int z, int progress) {}

        @Override
        public void onStaticEntitiesChanged() {}
    }
}
