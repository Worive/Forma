package com.worive.forma.client.viewport;

import java.util.List;

import net.minecraft.client.renderer.Tessellator;

import org.lwjgl.opengl.GL11;

import com.worive.forma.common.core.SelectionHull;

/** Compile dense stepped surfaces once, keeping the camera transform and pulsing tint outside the lists. */
final class HullMesh {

    private final int lists = GL11.glGenLists(2);
    private final double[] origin;
    boolean used;

    HullMesh(SelectionHull hull) {
        origin = hull.faces.get(0);
        compile(lists, GL11.GL_QUADS, hull.faces);
        compile(lists + 1, GL11.GL_LINES, hull.edges);
    }

    private void compile(int list, int mode, List<double[]> primitives) {
        GL11.glNewList(list, GL11.GL_COMPILE);
        try {
            Tessellator mesh = Tessellator.instance;
            mesh.startDrawing(mode);
            for (double[] p : primitives) {
                for (int i = 0; i < p.length; i += 3)
                    mesh.addVertex(p[i] - origin[0], p[i + 1] - origin[1], p[i + 2] - origin[2]);
            }
            mesh.draw();
        } finally {
            GL11.glEndList();
        }
    }

    void draw(WorldViewport.Frame frame, boolean edges, int color, float alpha, double radius) {
        GL11.glPushAttrib(GL11.GL_LINE_BIT | GL11.GL_CURRENT_BIT);
        GL11.glPushMatrix();
        try {
            GL11.glTranslated(origin[0] - frame.originX, origin[1] - frame.originY, origin[2] - frame.originZ);
            GL11.glColor4f((color >> 16 & 255) / 255f, (color >> 8 & 255) / 255f, (color & 255) / 255f, alpha);
            if (edges) GL11.glLineWidth(radius > 1.5 ? 2 : 1);
            GL11.glCallList(edges ? lists + 1 : lists);
        } finally {
            GL11.glPopMatrix();
            GL11.glPopAttrib();
        }
    }

    void close() {
        GL11.glDeleteLists(lists, 2);
    }
}
