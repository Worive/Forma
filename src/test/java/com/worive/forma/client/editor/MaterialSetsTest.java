package com.worive.forma.client.editor;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.List;

import org.junit.Test;

import com.worive.forma.client.editor.EditorState.PatternMode;
import com.worive.forma.client.editor.MaterialSets.Entry;
import com.worive.forma.client.editor.MaterialSets.Pattern;
import com.worive.forma.client.editor.MaterialSets.Set;
import com.worive.forma.common.core.BlockVariant;

public class MaterialSetsTest {

    private static final Entry STONE = new Entry(new BlockVariant("minecraft:stone", 0), 1);

    @Test
    public void sharesPlainAndPatternedSetsWithoutSaving() {
        MaterialSets library = MaterialSets.inMemory();
        Set plain = library.save("Stone", List.of(STONE));
        Set mix = new Set(
            "Façade: 灰",
            List.of(new Entry(new BlockVariant("chisel:andesite", 3), 999), STONE),
            new Pattern(PatternMode.GRADIENT, Long.MIN_VALUE, 64, true, 32));
        assertEquals(plain, MaterialSets.shared(MaterialSets.share(plain)));
        assertEquals(mix, MaterialSets.shared(MaterialSets.share(mix)));
        assertEquals(List.of(plain), library.sets());
        assertEquals(List.of(), library.recent());
    }

    @Test
    public void rejectsUnknownMalformedAndOversizedClipboardText() {
        assertNull(MaterialSets.shared(null));
        assertNull(MaterialSets.shared("M1:" + payload("1\tminecraft:stone\t0\t2\tminecraft:stone\t0\tRepeat")));
        assertNull(MaterialSets.shared("M2:" + payload("1\tminecraft:stone\t0\tStone")));
        assertNull(MaterialSets.shared("M1:!"));
        assertNull(MaterialSets.shared("M1:" + payload("0\tminecraft:stone\t0\tStone")));
        assertNull(MaterialSets.shared("M1:" + payload("1\tbad\nblock\t0\tStone")));
        assertNull(MaterialSets.shared("M1:" + payload("1\tminecraft:stone\t0\tp2:RANDOM:7:2:0:2\tStone")));
        assertNull(MaterialSets.shared("M1:" + payload("1\t" + "a".repeat(16384) + "\t0\tStone")));
    }

    private static String payload(String line) {
        return Base64.getEncoder()
            .encodeToString(line.getBytes(StandardCharsets.UTF_8));
    }
}
