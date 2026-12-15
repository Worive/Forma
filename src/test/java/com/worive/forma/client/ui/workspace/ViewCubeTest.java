package com.worive.forma.client.ui.workspace;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class ViewCubeTest {

    @Test
    public void sidesLookAlongTheirMinecraftAxis() {
        for (ViewCube.Side side : ViewCube.Side.values()) {
            if (Float.isNaN(side.yaw)) continue;
            double yaw = Math.toRadians(side.yaw);
            assertEquals(side.label, -Math.sin(yaw), side.nx, 1e-6);
            assertEquals(side.label, Math.cos(yaw), side.nz, 1e-6);
        }
    }
}
