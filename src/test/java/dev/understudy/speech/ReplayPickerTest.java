package dev.understudy.speech;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class ReplayPickerTest {
    private static final UUID A = UUID.randomUUID(), B = UUID.randomUUID();

    private static HeardRecord rec(LineRole role, UUID... heard) {
        HeardRecord r = new HeardRecord(role);
        r.heard.addAll(List.of(heard));
        return r;
    }

    @Test
    void prefersWantedRoleNobodyHeard() {
        HeardRecord heardDanger = rec(LineRole.DANGER, A);
        HeardRecord freshDanger = rec(LineRole.DANGER);
        HeardRecord general = rec(LineRole.GENERAL);
        List<HeardRecord> all = List.of(heardDanger, freshDanger, general);
        for (int i = 0; i < 50; i++) {
            assertSame(freshDanger, ReplayPicker.pick(all, List.of(A), LineRole.DANGER, true, new Random(i)));
        }
    }

    @Test
    void fallsBackToUnheardGeneral_neverToAnotherRole() {
        HeardRecord greeting = rec(LineRole.GREETING);
        HeardRecord heardDanger = rec(LineRole.DANGER, A);
        HeardRecord general = rec(LineRole.GENERAL);
        assertSame(general, ReplayPicker.pick(List.of(greeting, heardDanger, general), List.of(A), LineRole.DANGER, true, new Random(1)));
        assertNull(ReplayPicker.pick(List.of(greeting), List.of(A), LineRole.DANGER, true, new Random(1)));
    }

    @Test
    void neverRepeats_andReturnsNullWhenExhausted() {
        List<HeardRecord> all = new ArrayList<>();
        for (int i = 0; i < 5; i++) all.add(rec(LineRole.GENERAL));
        Set<HeardRecord> seen = new HashSet<>();
        Random random = new Random(3);
        for (int i = 0; i < 5; i++) {
            HeardRecord r = ReplayPicker.pick(all, List.of(A), LineRole.GENERAL, true, random);
            assertNotNull(r);
            assertTrue(seen.add(r), "repeated a line");
            r.played.add(A);
        }
        assertNull(ReplayPicker.pick(all, List.of(A), LineRole.GENERAL, true, random), "silence beats a repeat");
        assertNotNull(ReplayPicker.pick(all, List.of(B), LineRole.GENERAL, true, random), "B never got these");
    }

    @Test
    void toEveryone_unheardByAllIfPossible_elseLeastHeard() {
        HeardRecord heardByA = rec(LineRole.GENERAL, A);
        HeardRecord heardByB = rec(LineRole.GENERAL, B);
        HeardRecord heardByBoth = rec(LineRole.GENERAL, A, B);
        HeardRecord heardByNone = rec(LineRole.GENERAL);
        assertSame(heardByNone, ReplayPicker.pick(List.of(heardByA, heardByB, heardByNone), List.of(A, B), LineRole.GENERAL, true, new Random(4)));
        for (int i = 0; i < 30; i++) {
            HeardRecord r = ReplayPicker.pick(List.of(heardByA, heardByB, heardByBoth), List.of(A, B), LineRole.GENERAL, true, new Random(i));
            assertNotSame(heardByBoth, r);
        }
        assertNull(ReplayPicker.pick(List.of(heardByA, heardByB), List.of(A, B), LineRole.GENERAL, false, new Random(5)),
                "strict mode never uses a line someone heard");
        heardByA.played.add(B);
        heardByB.played.add(A);
        assertNull(ReplayPicker.pick(List.of(heardByA, heardByB), List.of(A, B), LineRole.GENERAL, true, new Random(5)),
                "one listener already got each: nobody gets a repeat");
    }

    @Test
    void nobodyListening_nothingPicked() {
        assertNull(ReplayPicker.pick(List.of(rec(LineRole.GENERAL)), List.of(), LineRole.GENERAL, true, new Random(0)));
    }
}
