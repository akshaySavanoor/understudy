package dev.understudy.dues;

import static org.junit.jupiter.api.Assertions.*;

import java.util.*;
import org.junit.jupiter.api.Test;

class BrewLedgerTest {
    private static final String STAND = BrewLedger.key("minecraft:overworld", 99L);
    private static final String SWIFT = "minecraft:swiftness";
    private final UUID alex = UUID.randomUUID(), sam = UUID.randomUUID();

    @Test void aPotionBrewedWithThePlayerAtTheStandCounts() {
        BrewLedger b = new BrewLedger();
        b.brewed(STAND, 500, List.of(alex), List.of(SWIFT, SWIFT, SWIFT));
        assertEquals(500, b.take(STAND, alex, SWIFT));
        assertEquals(500, b.take(STAND, alex, SWIFT));
        assertEquals(500, b.take(STAND, alex, SWIFT));
        assertEquals(-1, b.take(STAND, alex, SWIFT), "only three were brewed");
    }

    @Test void aGiftedPotionPutInAndTakenOutDoesNotCount() {
        BrewLedger b = new BrewLedger();
        // Sam brews alone and takes the potion out: it leaves the stand.
        b.brewed(STAND, 500, List.of(sam), List.of(SWIFT));
        assertEquals(500, b.take(STAND, sam, SWIFT));
        // Sam hands it to Alex; Alex puts it in the stand and takes it out.
        assertEquals(-1, b.take(STAND, alex, SWIFT));
    }

    @Test void takingSomeoneElsesBrewDoesNotCountButUsesItUp() {
        BrewLedger b = new BrewLedger();
        b.brewed(STAND, 500, List.of(sam), List.of(SWIFT));
        assertEquals(-1, b.take(STAND, alex, SWIFT), "Alex wasn't there when it brewed");
        assertEquals(-1, b.take(STAND, sam, SWIFT), "and it's gone now");
    }

    @Test void aDifferentStandOrPotionDoesNotCount() {
        BrewLedger b = new BrewLedger();
        b.brewed(STAND, 500, List.of(alex), List.of(SWIFT));
        assertEquals(-1, b.take(BrewLedger.key("minecraft:overworld", 100L), alex, SWIFT));
        assertEquals(-1, b.take(STAND, alex, "minecraft:healing"));
    }

    @Test void brewingAgainReplacesTheOldOutputs() {
        BrewLedger b = new BrewLedger();
        b.brewed(STAND, 100, List.of(sam), List.of("minecraft:awkward", "minecraft:awkward"));
        // Alex brews the same bottles on into swiftness: they're now Alex's brew.
        b.brewed(STAND, 300, List.of(alex), List.of(SWIFT, SWIFT));
        assertEquals(-1, b.take(STAND, alex, "minecraft:awkward"));
        assertEquals(300, b.take(STAND, alex, SWIFT));
    }

    @Test void theTickLetsDuesRejectBrewsFromBeforeTheTask() {
        BrewLedger b = new BrewLedger();
        b.brewed(STAND, 100, List.of(alex), List.of(SWIFT));
        long taskStartedAt = 200;
        assertTrue(b.take(STAND, alex, SWIFT) < taskStartedAt, "brewed before the task: Dues won't count it");
    }
}
