package com.worive.forma.client.viewport;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.Path2D;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraftforge.common.util.ForgeDirection;

import org.lwjgl.opengl.GL11;

import com.worive.forma.client.viewport.TargetPreview.Changes;
import com.worive.forma.common.core.BlockPos;

/** One cached outer shell for all three kinds of change, shared by every viewport. */
final class FillDifference {

    enum Mark {
        ADD,
        REPLACE,
        REMOVE
    }

    interface Face {

        void draw(BlockPos pos, int side, Mark mark, int rim, int symbol);
    }

    private static final int TILE = 48;
    // One blank tile, nine normal anchors, and one inset symbol clear of a target pin.
    private static final int INSET = 10;
    private static final int SYMBOLS = INSET + 1;
    private static final int WIDTH = TILE * 16;
    private static final int HEIGHT = TILE * SYMBOLS * Mark.values().length;
    private DynamicTexture texture;
    private int list;
    private BlockPos origin;
    private BlockPos pin;

    /** Only edge-connected, coplanar faces of the same kind share an outline and symbol. */
    static void surface(Changes changes, Face face) {
        surface(changes, null, face);
    }

    static void surface(Changes changes, BlockPos pin, Face face) {
        Map<BlockPos, Mark> exposed = new HashMap<>();
        Set<BlockPos> seen = new HashSet<>();
        List<BlockPos> patch = new ArrayList<>();
        List<Integer> rims = new ArrayList<>();
        for (int side = 0; side < WorldViewport.FACES.length; side++) {
            ForgeDirection normal = ForgeDirection.getOrientation(side);
            exposed.clear();
            seen.clear();
            for (BlockPos pos : changes.incoming()
                .keySet()) {
                if (!changes.contains(offset(pos, normal))) exposed.put(
                    pos,
                    changes.replacements()
                        .contains(pos) ? Mark.REPLACE : Mark.ADD);
            }
            for (BlockPos pos : changes.removals()) {
                if (!changes.contains(offset(pos, normal))) exposed.put(pos, Mark.REMOVE);
            }

            ForgeDirection right = switch (normal) {
                case NORTH -> ForgeDirection.WEST;
                case WEST -> ForgeDirection.SOUTH;
                case EAST -> ForgeDirection.NORTH;
                default -> ForgeDirection.EAST;
            };
            ForgeDirection down = side < 2 ? ForgeDirection.SOUTH : ForgeDirection.DOWN;
            ForgeDirection[] edges = { right.getOpposite(), right, down.getOpposite(), down };
            for (Map.Entry<BlockPos, Mark> start : exposed.entrySet()) {
                if (!seen.add(start.getKey())) continue;
                Mark mark = start.getValue();
                patch.clear();
                rims.clear();
                patch.add(start.getKey());
                for (int i = 0; i < patch.size(); i++) {
                    BlockPos pos = patch.get(i);
                    int rim = 0;
                    for (int edge = 0; edge < edges.length; edge++) {
                        BlockPos next = offset(pos, edges[edge]);
                        if (exposed.get(next) != mark) rim |= 1 << edge;
                        else if (seen.add(next)) patch.add(next);
                    }
                    rims.add(rim);
                }
                Center center = center(patch, right, down);
                for (int i = 0; i < patch.size(); i++) {
                    BlockPos pos = patch.get(i);
                    int symbol = center.symbol(pos, right, down);
                    if (symbol == 5 && pos.equals(pin)) symbol = INSET;
                    face.draw(pos, side, mark, rims.get(i), symbol);
                }
            }
        }
    }

    private static BlockPos offset(BlockPos pos, ForgeDirection dir) {
        return new BlockPos(pos.x + dir.offsetX, pos.y + dir.offsetY, pos.z + dir.offsetZ);
    }

    private static int along(BlockPos pos, ForgeDirection axis) {
        return pos.x * axis.offsetX + pos.y * axis.offsetY + pos.z * axis.offsetZ;
    }

    /** Half-block coordinates allow a single symbol to straddle two or four faces. */
    private record Center(int u, int v) {

        int symbol(BlockPos pos, ForgeDirection right, ForgeDirection down) {
            int x = u - 2 * along(pos, right);
            int y = v - 2 * along(pos, down);
            return Math.abs(x) > 1 || Math.abs(y) > 1 ? 0 : 5 + x + 3 * y;
        }
    }

    private static Center center(List<BlockPos> patch, ForgeDirection right, ForgeDirection down) {
        long u = 0, v = 0;
        for (BlockPos pos : patch) {
            u += along(pos, right);
            v += along(pos, down);
        }
        Center center = new Center((int) Math.round(2.0 * u / patch.size()), (int) Math.round(2.0 * v / patch.size()));
        int covered = 0;
        long nearest = Long.MAX_VALUE;
        BlockPos fallback = patch.get(0);
        for (BlockPos pos : patch) {
            if (center.symbol(pos, right, down) != 0) covered++;
            long x = center.u - 2 * along(pos, right);
            long y = center.v - 2 * along(pos, down);
            long distance = x * x + y * y;
            if (distance < nearest) {
                nearest = distance;
                fallback = pos;
            }
        }
        // A hole or concave edge can cut through the symbol. Keep it on a real face.
        int required = (1 + (center.u & 1)) * (1 + (center.v & 1));
        return covered == required ? center : new Center(2 * along(fallback, right), 2 * along(fallback, down));
    }

    void prepare(Changes changes, BlockPos targetPin) {
        prepare(changes, targetPin, true);
    }

    void prepare(Changes changes, BlockPos targetPin, boolean symbols) {
        if (texture == null) texture = marks();
        if (!Objects.equals(pin, targetPin)) invalidate();
        if (list != 0) return;
        pin = targetPin;
        origin = changes.first();
        list = GL11.glGenLists(1);
        GL11.glNewList(list, GL11.GL_COMPILE);
        try {
            Tessellator mesh = Tessellator.instance;
            mesh.startDrawingQuads();
            surface(changes, pin, (pos, side, mark, rim, symbol) -> {
                float shade = WorldViewport.SHADE[side];
                mesh.setColorOpaque_F(shade, shade, shade);
                int row = mark.ordinal() * SYMBOLS + (symbols ? symbol : 0);
                for (int corner : WorldViewport.FACES[side]) {
                    int x = corner & 1, y = corner >> 1 & 1, z = corner >> 2 & 1;
                    int u = switch (side) {
                        case 2 -> 1 - x;
                        case 4 -> z;
                        case 5 -> 1 - z;
                        default -> x;
                    };
                    int v = side < 2 ? z : 1 - y;
                    mesh.addVertexWithUV(
                        pos.x - origin.x + x,
                        pos.y - origin.y + y,
                        pos.z - origin.z + z,
                        (rim * TILE + 0.5 + u * (TILE - 1)) / WIDTH,
                        (row * TILE + 0.5 + v * (TILE - 1)) / HEIGHT);
                }
            });
            mesh.draw();
        } finally {
            GL11.glEndList();
        }
    }

    /** Bake edge combinations into the atlas to keep a single quad per face and one opacity pass. */
    private static DynamicTexture marks() {
        BufferedImage image = new BufferedImage(WIDTH, HEIGHT, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = image.createGraphics();
        try {
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
            for (Mark mark : Mark.values()) {
                Color color = new Color(switch (mark) {
                    case ADD -> WorldViewport.ADD_BOUNDS;
                    case REPLACE -> 0x599BFA;
                    case REMOVE -> WorldViewport.REMOVED;
                });
                Path2D symbol = symbol(mark);
                for (int row = 0; row < SYMBOLS; row++) {
                    int y = (mark.ordinal() * SYMBOLS + row) * TILE;
                    g.setColor(color);
                    g.fillRect(0, y, TILE, TILE);
                    if (row > 0) drawSymbol(g, y, row, symbol);
                    // Each column reuses the same artwork with only the exposed edges lit.
                    g.setColor(new Color(255, 255, 255, 155));
                    for (int rim = 1; rim < 16; rim++) {
                        int x = rim * TILE;
                        g.copyArea(0, y, TILE, TILE, x, 0);
                        if ((rim & 1) != 0) g.fillRect(x, y, 2, TILE);
                        if ((rim & 2) != 0) g.fillRect(x + TILE - 2, y, 2, TILE);
                        if ((rim & 4) != 0) g.fillRect(x, y, TILE, 2);
                        if ((rim & 8) != 0) g.fillRect(x, y + TILE - 2, TILE, 2);
                    }
                }
            }
        } finally {
            g.dispose();
        }
        DynamicTexture result = new DynamicTexture(image);
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, result.getGlTextureId());
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_LINEAR);
        return result;
    }

    private static void drawSymbol(Graphics2D g, int y, int row, Path2D symbol) {
        Graphics2D tile = (Graphics2D) g.create(0, y, TILE, TILE);
        try {
            if (row == INSET) tile.translate(TILE / 4, TILE / 4);
            else tile.translate((row - 1) % 3 * TILE / 2, (row - 1) / 3 * TILE / 2);
            tile.setStroke(new BasicStroke(4f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            tile.setColor(new Color(WorldViewport.EDGE_SHADOW));
            tile.draw(symbol);
            tile.setStroke(new BasicStroke(2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            tile.setColor(Color.WHITE);
            tile.draw(symbol);
        } finally {
            tile.dispose();
        }
    }

    private static Path2D symbol(Mark mark) {
        Path2D path = new Path2D.Float();
        if (mark == Mark.REPLACE) {
            path.moveTo(-7, -3);
            path.lineTo(7, -3);
            path.lineTo(3, -7);
            path.moveTo(7, 3);
            path.lineTo(-7, 3);
            path.lineTo(-3, 7);
        } else {
            path.moveTo(-6, 0);
            path.lineTo(6, 0);
            if (mark == Mark.ADD) {
                path.moveTo(0, -6);
                path.lineTo(0, 6);
            }
        }
        return path;
    }

    BlockPos origin() {
        return origin;
    }

    void draw() {
        // Terrain and palette draws rebind the atlas between frames, even when this list is reused.
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, texture.getGlTextureId());
        GL11.glCallList(list);
    }

    void invalidate() {
        if (list != 0) GL11.glDeleteLists(list, 1);
        list = 0;
    }

    void close() {
        invalidate();
        if (texture != null) texture.deleteGlTexture();
        texture = null;
    }
}
