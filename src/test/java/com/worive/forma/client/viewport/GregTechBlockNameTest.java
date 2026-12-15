package com.worive.forma.client.viewport;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

import com.worive.forma.client.editor.EditorState.Target;
import com.worive.forma.common.core.BlockPos;

public class GregTechBlockNameTest {

    private static final String GT = "gregtech:gt.blockmachines";

    @Test
    public void inspectUsesTheSyncedMachineNameWithoutChangingBlockMetadata() {
        Target target = new Target(new BlockPos(2, 4, 6), ".name", GT, 2);
        Machine tile = new Machine();
        Target named = GregTechBlockName.identify(target, tile);
        assertEquals("Volcanus", named.name);
        assertEquals(2, named.metadata);
        assertEquals(target.position, named.position);
        assertEquals("GregTech machine", GregTechBlockName.identify(named, null).name);
        Target other = new Target(named.position, "Stone", "minecraft:stone", 0);
        assertEquals(other, GregTechBlockName.identify(other, tile));
    }

    public static final class Controller {

        public String getLocalName() {
            return "§6Volcanus";
        }
    }

    public static final class Machine {

        public Object getMetaTileEntity() {
            return new Controller();
        }
    }
}
