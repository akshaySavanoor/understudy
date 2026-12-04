package dev.understudy.dues;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

class PlacedBlocksTest {
    @Test void placedLavaAndMagmaAreRememberedAcrossASave() {
        DuesData d = new DuesData();
        d.place("minecraft:overworld", 123L, "lava");
        d.place("minecraft:overworld", 456L, "magma");
        DuesData back = DuesData.load(d.save());
        assertEquals(2, back.placed.size());
        assertEquals("minecraft:overworld|123|lava", back.placed.peekFirst());
        assertEquals("minecraft:overworld|456|magma", back.placed.peekLast());
    }

    @Test void theListIsBoundedOldestFirst() {
        DuesData d = new DuesData();
        for (int i = 0; i < DuesData.MAX_PLACED + 5; i++) d.place("minecraft:overworld", i, "lava");
        assertEquals(DuesData.MAX_PLACED, d.placed.size());
        assertEquals("minecraft:overworld|5|lava", d.placed.peekFirst());
    }
}
