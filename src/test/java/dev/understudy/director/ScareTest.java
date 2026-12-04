package dev.understudy.director;

import dev.understudy.data.Danger;
import dev.understudy.data.Season;
import org.junit.jupiter.api.Test;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

class ScareTest {
    /** Alone in a dark tunnel with torches, late in the story, everything allowed. */
    private static Situation everything() {
        Situation s = new Situation();
        s.stage = Season.Stage.DANGEROUS;
        s.danger = Danger.LETHAL;
        s.alone = true;
        s.underground = true;
        s.dark = true;
        s.onGround = true;
        s.torches = true;
        s.friendFar = true;
        s.friendWithLines = true;
        s.isCast = true;
        s.notesDue = true;
        s.mirrorLeft = true;
        s.jumpscareLeft = true;
        s.trailLong = true;
        s.canHaunt = true;
        s.trapBudget = true;
        return s;
    }

    private static List<Scare> rank(Scare.Tier tier, Situation s) {
        return Scare.rank(tier, s, new EnumMap<>(Scare.class), null, 0, new Random(7));
    }

    @Test
    void onlySmallSignsDuringRehearsal() {
        Situation s = everything();
        s.stage = Season.Stage.REHEARSAL;
        java.util.List<Scare> signs = rank(Scare.Tier.BUILD, s);
        assertFalse(signs.isEmpty());
        assertTrue(java.util.Set.of(Scare.STEPS, Scare.KNOCK, Scare.CHEST, Scare.TORCH).containsAll(signs), signs.toString());
        assertTrue(rank(Scare.Tier.PEAK, s).isEmpty());
    }

    @Test
    void earlyStoryIsSuspicionNotDanger() {
        Situation s = everything();
        s.stage = Season.Stage.PERFORMING;
        for (Scare scare : rank(Scare.Tier.PEAK, s)) {
            assertEquals(Season.Stage.PERFORMING, scare.from, scare + " is too much this early");
        }
        assertTrue(rank(Scare.Tier.PEAK, s).contains(Scare.LIGHTS_OUT));
        assertFalse(rank(Scare.Tier.PEAK, s).contains(Scare.COLLAPSE));
    }

    @Test
    void dangerOffMeansNothingThatHurtsOrTakes() {
        Situation s = everything();
        s.danger = Danger.OFF;
        for (Scare.Tier tier : Scare.Tier.values()) {
            for (Scare scare : rank(tier, s)) assertFalse(scare.needsDanger, scare + " needs danger");
        }
        assertTrue(rank(Scare.Tier.PEAK, s).contains(Scare.BEHIND_YOU), "jumpscares never hurt, so they stay");
    }

    @Test
    void scaresFitThePlace() {
        Situation home = new Situation();
        home.stage = Season.Stage.DANGEROUS;
        home.danger = Danger.LETHAL;
        home.atBase = true;
        home.night = true;
        home.door = true;
        home.friendClose = true;
        List<Scare> build = rank(Scare.Tier.BUILD, home);
        assertTrue(build.contains(Scare.KNOCK), "home at night with a door: knocking");
        assertFalse(build.contains(Scare.ECHO), "no echo above ground");
        assertFalse(build.contains(Scare.STEPS), "no footsteps when a friend could hear there are none");
        assertFalse(rank(Scare.Tier.PEAK, home).contains(Scare.COLLAPSE), "no traps with friends around (canHaunt is false)");
    }

    @Test
    void neverWhileHurtOrFighting() {
        Situation s = everything();
        s.lowHealth = true;
        List<Scare> peaks = rank(Scare.Tier.PEAK, s);
        assertFalse(peaks.contains(Scare.COLLAPSE));
        assertFalse(peaks.contains(Scare.ORE));
        assertFalse(peaks.contains(Scare.BEHIND_YOU));
        s.lowHealth = false;
        s.hostileNear = true;
        assertFalse(rank(Scare.Tier.BUILD, s).contains(Scare.HISS), "a fake creeper hiss in a real fight is just unfair");
    }

    @Test
    void neverTheSameScareTwiceInARow() {
        Situation s = everything();
        Map<Scare, Long> used = new EnumMap<>(Scare.class);
        for (int seed = 0; seed < 50; seed++) {
            List<Scare> order = Scare.rank(Scare.Tier.PEAK, s, used, Scare.ORE, 0, new Random(seed));
            assertFalse(order.contains(Scare.ORE));
        }
    }

    @Test
    void recentScaresComeFirstLessOften() {
        Situation s = everything();
        Map<Scare, Long> used = new EnumMap<>(Scare.class);
        used.put(Scare.LURE, 0L);
        int lureFirstRecent = 0;
        int lureFirstFresh = 0;
        for (int seed = 0; seed < 2000; seed++) {
            if (Scare.rank(Scare.Tier.PEAK, s, used, null, 100, new Random(seed)).get(0) == Scare.LURE) lureFirstRecent++;
            if (Scare.rank(Scare.Tier.PEAK, s, used, null, Scare.FRESH_TICKS + 1, new Random(seed)).get(0) == Scare.LURE) lureFirstFresh++;
        }
        assertTrue(lureFirstRecent * 2 < lureFirstFresh, lureFirstRecent + " vs " + lureFirstFresh);
    }

    @Test
    void theOrderIsAShuffleOfEverythingThatFits() {
        Situation s = everything();
        List<Scare> order = rank(Scare.Tier.PEAK, s);
        assertEquals(order.size(), order.stream().distinct().count());
        for (Scare scare : order) assertTrue(scare.weight(s) > 0);
        for (Scare scare : Scare.values()) {
            if (scare.tier == Scare.Tier.PEAK && scare.weight(s) > 0) assertTrue(order.contains(scare), scare + " missing");
        }
    }

    @Test
    void idsRoundTrip() {
        for (Scare scare : Scare.values()) assertEquals(scare, Scare.parse(scare.id()));
        assertEquals(Scare.BEHIND_YOU, Scare.parse("behind-you"));
    }
}
