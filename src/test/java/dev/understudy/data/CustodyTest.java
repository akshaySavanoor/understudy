package dev.understudy.data;

import static org.junit.jupiter.api.Assertions.*;

import java.util.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import org.junit.jupiter.api.Test;

class CustodyTest {
    private static Tag item(String id, int count) {
        CompoundTag t = new CompoundTag();
        t.putString("id", id);
        t.putInt("count", count);
        return t;
    }

    @Test void aRecordSurvivesASaveAndComesBackForReconciling() {
        UUID alex = UUID.randomUUID();
        Custody c = new Custody();
        c.open(alex, "lost-property", "minecraft:overworld", 42L, Custody.NO_POS,
                List.of(item("minecraft:diamond_pickaxe", 1)), 100);
        assertTrue(c.restoredFor(alex).isEmpty(), "a record from this run is not reconciled");

        Custody loaded = Custody.load(c.save());
        List<Custody.Record> back = loaded.restoredFor(alex);
        assertEquals(1, back.size());
        Custody.Record r = back.get(0);
        assertEquals("lost-property", r.kind);
        assertEquals(42L, r.dest);
        assertEquals(Custody.NO_POS, r.source);
        assertEquals(item("minecraft:diamond_pickaxe", 1), r.items.get(0));
    }

    @Test void thisRunsRecordsExpireAfterTheAutosavesButRestoredOnesWait() {
        UUID alex = UUID.randomUUID(), sam = UUID.randomUUID();
        Custody c = new Custody();
        c.open(sam, "blackout", "minecraft:overworld", 1L, Custody.NO_POS, List.of(item("minecraft:stick", 64)), 0);
        Custody loaded = Custody.load(c.save());
        loaded.open(alex, "relocation", "minecraft:overworld", 2L, 1L, List.of(item("minecraft:stick", 1)), 0);

        assertFalse(loaded.expire(Custody.KEEP_TICKS - 1));
        assertEquals(2, loaded.size());
        assertTrue(loaded.expire(Custody.KEEP_TICKS));
        assertEquals(1, loaded.size(), "the restored record waits for Sam to rejoin");
        assertEquals(1, loaded.restoredFor(sam).size());
    }

    @Test void aRewoundClockCannotKeepARecordForever() {
        Custody c = new Custody();
        c.open(UUID.randomUUID(), "return", "minecraft:overworld", Custody.NO_POS, 5L, List.of(item("a", 1)), 10_000);
        assertTrue(c.expire(50), "time set backwards: the record is settled, not kept forever");
    }

    @Test void aCleanStopSettlesThisRunOnly() {
        UUID sam = UUID.randomUUID();
        Custody before = new Custody();
        before.open(sam, "blackout", "minecraft:overworld", 1L, Custody.NO_POS, List.of(item("a", 1)), 0);
        Custody c = Custody.load(before.save());
        c.open(UUID.randomUUID(), "blackout", "minecraft:overworld", 1L, Custody.NO_POS, List.of(item("b", 1)), 0);
        c.settleRun();
        assertEquals(1, c.size());
        assertEquals(1, c.restoredFor(sam).size());
    }

    @Test void onlyItemsFoundNowhereAreGivenBackAndEachMatchIsUsedOnce() {
        // Two identical swords went in; the chest only has one after the crash, the player has none.
        List<String> items = List.of("sword", "sword", "bread");
        List<String> pool = new ArrayList<>(List.of("sword", "bread"));
        List<String> missing = Custody.missing(items, pool::remove);
        assertEquals(List.of("sword"), missing, "a duplicate is fine, a loss is not");

        assertEquals(List.of(), Custody.missing(items, i -> true), "everything is in the chest: nothing to give");
        assertEquals(items, Custody.missing(items, i -> false), "found nowhere: give everything back");
    }

    @Test void theListIsBounded() {
        Custody c = new Custody();
        for (int i = 0; i < Custody.MAX_RECORDS + 10; i++)
            c.open(UUID.randomUUID(), "blackout", "minecraft:overworld", i, Custody.NO_POS, List.of(item("a", 1)), 0);
        assertEquals(Custody.MAX_RECORDS, c.size());
    }

    @Test void moveRecordsKeepTheirSourceChest() {
        UUID alex = UUID.randomUUID();
        Custody c = new Custody();
        c.open(alex, "relocation", "minecraft:the_nether", 7L, 3L, List.of(item("a", 1)), 0);
        Custody.Record r = Custody.load(c.save()).restoredFor(alex).get(0);
        assertEquals("minecraft:the_nether", r.dim);
        assertEquals(3L, r.source);
        assertEquals(7L, r.dest);
    }
}
