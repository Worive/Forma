package com.worive.forma.client.viewport;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.IntPredicate;

import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.EntityOtherPlayerMP;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.util.AxisAlignedBB;
import net.minecraft.util.MathHelper;
import net.minecraft.util.MovingObjectPosition;
import net.minecraft.util.Vec3;
import net.minecraft.world.World;
import net.minecraft.world.chunk.EmptyChunk;

import org.lwjgl.input.Mouse;
import org.lwjgl.opengl.Display;

import com.worive.forma.client.editor.EditorState.CameraView;
import com.worive.forma.common.core.BlockPos;
import com.worive.forma.common.core.Cuboid;
import com.worive.forma.common.core.Navigation;

/** Owns the detached view, camera gestures, and pointer capture for one open workspace. */
public final class EditorCamera {

    private static final double EYE_HEIGHT = 1.62;
    private static final String[] FACINGS = { "South", "West", "North", "East" };

    public String facing() {
        if (game.renderViewEntity == null) return "";
        float yaw = game.renderViewEntity.rotationYaw;
        return FACINGS[MathHelper.floor_double(yaw / 90.0 + 0.5) & 3];
    }

    public float yaw() {
        return game.renderViewEntity == null ? 0 : game.renderViewEntity.rotationYaw;
    }

    public float pitch() {
        return game.renderViewEntity == null ? 0 : game.renderViewEntity.rotationPitch;
    }

    /** The block at the camera, or at the player before the camera detaches. */
    public BlockPos block() {
        Entity eye = camera != null ? camera : game.thePlayer;
        return eye == null ? null
            : new BlockPos(
                MathHelper.floor_double(eye.posX),
                MathHelper.floor_double(eye.posY),
                MathHelper.floor_double(eye.posZ));
    }

    /**
     * Moves the camera like WorldEdit's navigation commands. The player follows the camera, so this moves both. The
     * camera counts as a standing viewer whose eyes are {@link #EYE_HEIGHT} above its feet. Returns why it could not
     * move, or an empty string.
     */
    public String navigate(Navigation.Move move, BlockPos aim) {
        flight = null;
        World world = game.theWorld;
        if (world == null) return "No world is loaded";
        if (camera == null) detachCamera();
        int height = world.getHeight();
        Navigation.Space space = (x, y,
            z) -> y < 0 || y < height && (!world.blockExists(x, y, z) || world.getBlock(x, y, z)
                .getMaterial()
                .blocksMovement());
        double feetY = camera.posY - EYE_HEIGHT;
        BlockPos from = new BlockPos(
            MathHelper.floor_double(camera.posX),
            MathHelper.floor_double(feetY),
            MathHelper.floor_double(camera.posZ));
        double yaw = Math.toRadians(camera.rotationYaw);
        double pitch = Math.toRadians(camera.rotationPitch);
        BlockPos to = switch (move) {
            case JUMP -> aim == null ? null : aim.add(new BlockPos(0, 1, 0));
            case THRU -> Navigation.through(
                space,
                camera.posX,
                feetY,
                camera.posZ,
                -Math.sin(yaw) * Math.cos(pitch),
                -Math.sin(pitch),
                Math.cos(yaw) * Math.cos(pitch),
                height);
            case ASCEND -> Navigation.ascend(space, from, height);
            case DESCEND -> Navigation.descend(space, from, height);
            case CEIL -> Navigation.ceiling(space, from, height);
            case UNSTUCK -> Navigation.unstuck(space, from, height);
        };
        if (to == null) return move == Navigation.Move.JUMP ? "Aim at a block to jump to" : "No standing spot found";
        pivot = null;
        return place(camera, to.x + 0.5, to.y + EYE_HEIGHT, to.z + 0.5) ? ""
            : "Camera destination is outside loaded chunks";
    }

    public CameraView saveView(int dimension) {
        if (camera == null) detachCamera();
        return new CameraView(camera.posX, camera.posY, camera.posZ, yaw(), pitch(), centered, dimension);
    }

    public void saveTabs(Map<Integer, CameraView> views, java.util.function.IntPredicate open) {
        if (camera == null) return;
        int dimension = camera.dimension;
        if (open.test(current)) views.put(current, saveView(dimension));
        tabs.forEach((id, tab) -> {
            if (!open.test(id)) return;
            EntityOtherPlayerMP eye = tab.eye();
            views.put(
                id,
                new CameraView(
                    eye.posX,
                    eye.posY,
                    eye.posZ,
                    eye.rotationYaw,
                    eye.rotationPitch,
                    tab.centered(),
                    dimension));
        });
    }

    public void restoreView(CameraView view) {
        if (camera == null) detachCamera();
        pivot = null;
        centered = view.centered();
        place(camera, view.x(), view.y(), view.z());
        lookAlong(view.yaw(), view.pitch());
    }

    /** Turns to the given look direction, keeping the orbit distance when a pivot is set. */
    public void lookAlong(float yaw, float pitch) {
        flight = null;
        if (camera == null) detachCamera();
        double distance = pivot == null ? 0
            : new Basis(camera).eye(camera)
                .distanceTo(pivot);
        camera.rotationYaw = camera.prevRotationYaw = MathHelper.wrapAngleTo180_float(yaw);
        camera.rotationPitch = camera.prevRotationPitch = pitch;
        if (pivot != null) {
            Basis basis = new Basis(camera);
            basis.placeEye(camera, translate(pivot, basis.forward, -distance));
        }
    }

    public enum Gesture {

        LOOK,
        ORBIT,
        PAN
    }

    private final Minecraft game;
    private final WorldViewport scene;
    private EntityLivingBase previousCamera;
    private EntityOtherPlayerMP camera;
    private int priorPerspective;
    private Gesture gesture;
    private int dragButton;
    private MovingObjectPosition dragHit;
    private boolean centered;
    private int savedMouseX;
    private int savedMouseY;
    private long lastFrame;
    private double elapsed;
    private float lastPartialTicks;
    private Vec3 pivot;
    private Flight flight;

    private record Flight(Vec3 start, Vec3 end, long started, double duration) {

        double fraction(long now) {
            double t = Math.max(0, Math.min(1, (now - started) / duration));
            return t * t * (3 - 2 * t);
        }
    }

    private void updateFlight(long now) {
        if (flight == null) return;
        Vec3 a = flight.start, b = flight.end;
        double t = flight.fraction(now);
        new Basis(camera).placeEye(
            camera,
            Vec3.createVectorHelper(
                a.xCoord + (b.xCoord - a.xCoord) * t,
                a.yCoord + (b.yCoord - a.yCoord) * t,
                a.zCoord + (b.zCoord - a.zCoord) * t));
        if (t >= 1) flight = null;
    }

    public EditorCamera(Minecraft game, WorldViewport scene) {
        this.game = game;
        this.scene = scene;
    }

    private record Tab(EntityOtherPlayerMP eye, Vec3 pivot, boolean centered, WorldViewport.Frame frame,
        Flight flight) {}

    private final Map<Integer, Tab> tabs = new HashMap<>();
    private int current;

    /** Only the focused camera carries the player. Other tabs borrow the renderer for one pass. */
    public void select(int id) {
        select(id, 0);
    }

    /** New tabs duplicate the current view. New split panes start at complementary angles. */
    public void select(int id, int pane) {
        if (id == current) return;
        if (camera == null) detachCamera();
        tabs.put(current, new Tab(camera, pivot, centered, scene.frame, flight));
        flight = null;
        Tab next = tabs.remove(id);
        if (next == null) {
            EntityOtherPlayerMP source = camera;
            camera = new EntityOtherPlayerMP(game.theWorld, game.thePlayer.getGameProfile());
            camera.yOffset = source.yOffset;
            camera.setPositionAndRotation(
                source.posX,
                source.posY,
                source.posZ,
                source.rotationYaw,
                source.rotationPitch);
            camera.lastTickPosX = camera.prevPosX = camera.posX;
            camera.lastTickPosY = camera.prevPosY = camera.posY;
            camera.lastTickPosZ = camera.prevPosZ = camera.posZ;
            camera.prevRotationYaw = camera.rotationYaw;
            camera.prevRotationPitch = camera.rotationPitch;
            if (pane != 0) {
                if (pivot == null) setPivot(scene.centerHit());
                centered = true;
                if (pane == 2) lookAlong(source.rotationYaw, 90);
                else lookAlong(source.rotationYaw + (pane == 3 ? 180 : 90), 15);
            }
            scene.frame = new WorldViewport.Frame();
        } else {
            camera = next.eye();
            pivot = next.pivot();
            centered = next.centered();
            scene.frame = next.frame();
            flight = next.flight();
        }
        current = id;
        game.renderViewEntity = camera;
    }

    public void retain(IntPredicate open) {
        tabs.keySet()
            .removeIf(id -> !open.test(id));
    }

    public BlockPos block(int id) {
        if (id == current) return block();
        Tab tab = tabs.get(id);
        if (tab == null) return null;
        Entity eye = tab.eye();
        return new BlockPos(
            MathHelper.floor_double(eye.posX),
            MathHelper.floor_double(eye.posY),
            MathHelper.floor_double(eye.posZ));
    }

    public boolean dragging() {
        return gesture != null;
    }

    public boolean looking() {
        return gesture == Gesture.LOOK;
    }

    public boolean centered() {
        return centered;
    }

    public MovingObjectPosition dragHit() {
        return dragHit;
    }

    public void prepareFrame(float partialTicks) {
        lastPartialTicks = partialTicks;
        long now = System.nanoTime();
        elapsed = Math.max(0, Math.min(0.1, (now - lastFrame) / 1e9));
        lastFrame = now;
        updateFlight(now);
        moveDrag();
        carryPlayer();
    }

    /**
     * Keeps a flying player at the camera, so the server loads chunks around the view and closing the editor leaves
     * the player where the camera was. The integrated server lets the player pass through blocks meanwhile.
     */
    private void carryPlayer() {
        EntityPlayer player = game.thePlayer;
        if (!privateWorld() || camera == null
            || player == null
            || player.worldObj != camera.worldObj
            || !player.capabilities.allowFlying) return;
        player.noClip = true;
        player.capabilities.isFlying = true;
        player.motionX = player.motionY = player.motionZ = 0;
        player.setPositionAndRotation(camera.posX, camera.posY, camera.posZ, camera.rotationYaw, camera.rotationPitch);
        player.rotationYawHead = camera.rotationYaw;
    }

    private boolean privateWorld() {
        return game.isSingleplayer() && game.getIntegratedServer() != null
            && !game.getIntegratedServer()
                .getPublic();
    }

    public boolean handleMouseButton(int button, boolean pressed) {
        if (gesture == null) return false;
        if (button == dragButton && !pressed) {
            moveDrag();
            endDrag();
        }
        return true;
    }

    public void fly(double forwards, double sideways, double up, double multiplier) {
        double length = Math.sqrt(forwards * forwards + sideways * sideways + up * up);
        if (length == 0) return;
        flight = null;
        if (camera == null) detachCamera();
        pivot = null;
        double speed = elapsed * 9 * multiplier / length;
        double yaw = Math.toRadians(camera.rotationYaw);
        double pitch = Math.toRadians(camera.rotationPitch);
        double dx = -Math.sin(yaw) * Math.cos(pitch) * forwards - Math.cos(yaw) * sideways;
        double dy = up - Math.sin(pitch) * forwards;
        double dz = Math.cos(yaw) * Math.cos(pitch) * forwards - Math.sin(yaw) * sideways;
        place(camera, camera.posX + dx * speed, camera.posY + dy * speed, camera.posZ + dz * speed);
    }

    private void moveDrag() {
        if (gesture == null) return;
        int dx = Mouse.getDX();
        int dy = Mouse.getDY();
        if (dx == 0 && dy == 0) return;
        if (gesture == Gesture.PAN) {
            pan(dx, dy);
        } else if (gesture == Gesture.ORBIT) {
            centered = true;
            orbit(-dx * 0.25f, dy * 0.25f);
        } else {
            float sensitivity = game.gameSettings.mouseSensitivity * 0.6f + 0.2f;
            float scale = sensitivity * sensitivity * sensitivity * 1.2f;
            int invert = game.gameSettings.invertMouse ? -1 : 1;
            camera.rotationYaw = camera.prevRotationYaw = MathHelper
                .wrapAngleTo180_float(camera.rotationYaw + dx * scale);
            camera.rotationPitch = camera.prevRotationPitch = MathHelper
                .clamp_float(camera.rotationPitch - dy * scale * invert, -90, 90);
        }
    }

    public void beginDrag(Gesture next, int button, int x, int y) {
        flight = null;
        if (camera == null) detachCamera();
        dragHit = scene.traceBlock(x, y);
        if (next == Gesture.LOOK) pivot = null;
        else setPivot(dragHit == null ? null : dragHit.hitVec);
        gesture = next;
        dragButton = button;
        grabPointer();
    }

    private void grabPointer() {
        savedMouseX = Mouse.getX();
        savedMouseY = Mouse.getY();
        Mouse.getDX();
        Mouse.getDY();
        Mouse.setGrabbed(true);
    }

    private void releasePointer() {
        Mouse.setGrabbed(false);
        if (Display.isActive()) {
            // LWJGL3ify 3.1.0 forwards cursor warps to SDL with a top-left origin.
            Mouse.setCursorPosition(savedMouseX, Display.getHeight() - savedMouseY);
        }
    }

    public void endDrag() {
        if (gesture == null) return;
        gesture = null;
        dragHit = null;
        releasePointer();
    }

    public void zoom(int x, int y, int steps) {
        flight = null;
        if (scene.zoomOrtho(steps)) return;
        if (camera == null) detachCamera();
        if (pivot == null) setPivot(scene.pickPoint(x, y));
        zoomTowardPivot(steps);
    }

    public void frame(List<Cuboid> boxes, BlockPos hovered) {
        frame(boxes, hovered, false);
    }

    /** Nearby framing eases into place. Distant jumps must not request every intervening chunk. */
    public void focus(List<Cuboid> boxes, BlockPos hovered) {
        frame(boxes, hovered, true);
    }

    private void frame(List<Cuboid> boxes, BlockPos hovered, boolean animate) {
        flight = null;
        if (boxes.isEmpty() && hovered == null) return;
        if (camera == null) detachCamera();
        centered = true;
        AxisAlignedBB bounds = hovered == null ? null : bounds(hovered, hovered);
        for (Cuboid box : boxes) {
            AxisAlignedBB part = bounds(box.min, box.max);
            bounds = bounds == null ? part : bounds.func_111270_a(part);
        }
        double x = (bounds.maxX - bounds.minX) / 2;
        double y = (bounds.maxY - bounds.minY) / 2;
        double z = (bounds.maxZ - bounds.minZ) / 2;
        pivot = Vec3.createVectorHelper(bounds.minX + x, bounds.minY + y, bounds.minZ + z);
        double distance = scene.frameDistance(Math.sqrt(x * x + y * y + z * z));
        Basis basis = new Basis(camera);
        Vec3 from = basis.eye(camera);
        Vec3 to = translate(pivot, basis.forward, -distance);
        double span = from.distanceTo(to);
        if (animate && span > 0.5 && span <= 64 && !dragging()) {
            flight = new Flight(from, to, System.nanoTime(), (140 + Math.min(110, span * 6)) * 1e6);
        } else basis.placeEye(camera, to);
    }

    public void close() {
        flight = null;
        endDrag();
        if (camera == null) return;
        carryPlayer();
        if (privateWorld() && game.thePlayer != null) {
            game.thePlayer.noClip = false;
            game.thePlayer.sendPlayerAbilities();
        }
        game.gameSettings.thirdPersonView = priorPerspective;
        if (game.renderViewEntity == camera) {
            game.renderViewEntity = game.theWorld == camera.worldObj ? previousCamera : game.thePlayer;
        }
    }

    private void detachCamera() {
        previousCamera = game.renderViewEntity;
        priorPerspective = game.gameSettings.thirdPersonView;
        game.gameSettings.thirdPersonView = 0;
        camera = new EntityOtherPlayerMP(game.theWorld, game.thePlayer.getGameProfile());
        camera.yOffset = previousCamera.yOffset;
        place(
            camera,
            interpolate(previousCamera.lastTickPosX, previousCamera.posX),
            interpolate(previousCamera.lastTickPosY, previousCamera.posY),
            interpolate(previousCamera.lastTickPosZ, previousCamera.posZ));
        camera.rotationYaw = camera.prevRotationYaw = previousCamera.prevRotationYaw
            + MathHelper.wrapAngleTo180_float(previousCamera.rotationYaw - previousCamera.prevRotationYaw)
                * lastPartialTicks;
        camera.rotationPitch = camera.prevRotationPitch = (float) interpolate(
            previousCamera.prevRotationPitch,
            previousCamera.rotationPitch);
        game.renderViewEntity = camera;
    }

    private double interpolate(double previous, double current) {
        return previous + (current - previous) * lastPartialTicks;
    }

    private void setPivot(Vec3 hit) {
        if (hit != null) {
            pivot = hit;
        } else {
            Basis basis = new Basis(camera);
            pivot = translate(basis.eye(camera), basis.forward, 8);
        }
    }

    private void orbit(float yawDelta, float pitchDelta) {
        Vec3 eye = new Basis(camera).eye(camera);
        double x = pivot.xCoord - eye.xCoord;
        double y = pivot.yCoord - eye.yCoord;
        double z = pivot.zCoord - eye.zCoord;
        double horizontal = Math.hypot(x, z);
        double distance = Math.hypot(horizontal, y);
        if (distance < 1e-6) return;

        float yaw = horizontal < 1e-6 ? camera.rotationYaw : (float) Math.toDegrees(Math.atan2(-x, z));
        float pitch = (float) Math.toDegrees(Math.atan2(-y, horizontal));
        camera.rotationYaw = camera.prevRotationYaw = MathHelper.wrapAngleTo180_float(yaw + yawDelta);
        camera.rotationPitch = camera.prevRotationPitch = MathHelper.clamp_float(pitch + pitchDelta, -90, 90);
        Basis basis = new Basis(camera);
        basis.placeEye(camera, translate(pivot, basis.forward, -distance));
    }

    private void pan(int dx, int dy) {
        Basis basis = new Basis(camera);
        Vec3 eye = basis.eye(camera);
        double depth = Vec3
            .createVectorHelper(pivot.xCoord - eye.xCoord, pivot.yCoord - eye.yCoord, pivot.zCoord - eye.zCoord)
            .dotProduct(basis.forward);
        double scale = scene.panScale(depth);
        Vec3 shift = translate(
            translate(Vec3.createVectorHelper(0, 0, 0), basis.right, -dx * scale),
            basis.up,
            -dy * scale);
        pivot = pivot.addVector(shift.xCoord, shift.yCoord, shift.zCoord);
        basis.placeEye(camera, eye.addVector(shift.xCoord, shift.yCoord, shift.zCoord));
    }

    private void zoomTowardPivot(int steps) {
        Basis basis = new Basis(camera);
        Vec3 eye = basis.eye(camera);
        double distance = eye.distanceTo(pivot);
        if (distance < 1e-6) return;
        double desired = distance * Math.pow(1.18, -steps);
        double ratio = Math.max(Math.min(0.65, distance), Math.min(Math.max(512, distance), desired)) / distance;
        basis.placeEye(
            camera,
            pivot.addVector(
                (eye.xCoord - pivot.xCoord) * ratio,
                (eye.yCoord - pivot.yCoord) * ratio,
                (eye.zCoord - pivot.zCoord) * ratio));
    }

    private static AxisAlignedBB bounds(BlockPos min, BlockPos max) {
        return AxisAlignedBB.getBoundingBox(min.x, min.y, min.z, max.x + 1.0, max.y + 1.0, max.z + 1.0);
    }

    private boolean place(EntityLivingBase camera, double x, double y, double z) {
        if (!privateWorld() && camera.worldObj
            .getChunkFromBlockCoords(MathHelper.floor_double(x), MathHelper.floor_double(z)) instanceof EmptyChunk)
            return false;
        camera.setPosition(x, y, z);
        camera.lastTickPosX = camera.prevPosX = camera.posX;
        camera.lastTickPosY = camera.prevPosY = camera.posY;
        camera.lastTickPosZ = camera.prevPosZ = camera.posZ;
        return true;
    }

    private static Vec3 translate(Vec3 point, Vec3 direction, double distance) {
        return point.addVector(direction.xCoord * distance, direction.yCoord * distance, direction.zCoord * distance);
    }

    private final class Basis {

        private final Vec3 forward;
        private final Vec3 right;
        private final Vec3 up;

        private Basis(EntityLivingBase camera) {
            double yaw = Math.toRadians(camera.rotationYaw);
            double pitch = Math.toRadians(camera.rotationPitch);
            forward = Vec3.createVectorHelper(
                -Math.sin(yaw) * Math.cos(pitch),
                -Math.sin(pitch),
                Math.cos(yaw) * Math.cos(pitch));
            right = Vec3.createVectorHelper(-Math.cos(yaw), 0, -Math.sin(yaw));
            up = right.crossProduct(forward);
        }

        private Vec3 eye(EntityLivingBase camera) {
            // Match EntityRenderer's first-person view transform.
            return translate(
                Vec3.createVectorHelper(camera.posX, camera.posY - eyeOffset(camera), camera.posZ),
                forward,
                -0.1);
        }

        private void placeEye(EntityLivingBase camera, Vec3 eye) {
            Vec3 position = translate(eye, forward, 0.1);
            place(camera, position.xCoord, position.yCoord + eyeOffset(camera), position.zCoord);
        }

        private static float eyeOffset(EntityLivingBase camera) {
            return camera.yOffset - 1.62F;
        }
    }
}
