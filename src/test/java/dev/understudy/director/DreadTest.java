package dev.understudy.director;

import org.junit.jupiter.api.Test;

import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

class DreadTest {
    private static final Dread.Pacing PACE = new Dread.Pacing(400, 100, 1000, 1.0);

    private static Situation aloneInACave() {
        Situation s = new Situation();
        s.alone = true;
        s.underground = true;
        s.dark = true;
        return s;
    }

    private static Situation withFriends() {
        Situation s = new Situation();
        s.friendClose = true;
        s.atBase = true;
        return s;
    }

    @Test
    void beingAloneInTheDarkRaisesDreadAndFriendsLowerIt() {
        Dread d = new Dread(0);
        for (int i = 0; i < 60; i++) d.feel(aloneInACave(), 1.0);
        double scared = d.level;
        assertTrue(scared > 40, "a minute alone in a dark cave: " + scared);
        for (int i = 0; i < 60; i++) d.feel(withFriends(), 1.0);
        assertTrue(d.level < scared - 30, "a minute with friends at home calms them down");
        for (int i = 0; i < 1000; i++) d.feel(aloneInACave(), 5.0);
        assertEquals(100, d.level, 1e-9, "capped");
    }

    @Test
    void nothingHappensDuringTheQuietStretch() {
        Dread d = new Dread(0);
        d.level = 90;
        assertEquals(Dread.Want.NOTHING, d.want(100, aloneInACave(), PACE));
        assertEquals(Dread.Phase.QUIET, d.phase);
        d.want(400, aloneInACave(), PACE);
        assertEquals(Dread.Phase.BUILD, d.phase, "quiet is over and they're scared enough");
    }

    @Test
    void aCalmGroupStillGetsItsTurnJustLater() {
        Dread d = new Dread(0);
        d.want(400, withFriends(), PACE);
        assertEquals(Dread.Phase.QUIET, d.phase, "not scared enough yet");
        d.want(800, withFriends(), PACE);
        assertEquals(Dread.Phase.BUILD, d.phase, "after twice the quiet time it builds anyway");
    }

    @Test
    void smallScaresBuildUpToOnePeakThenSilence() {
        Random r = new Random(1);
        Dread d = new Dread(0);
        d.level = 30;
        long now = 400;
        d.want(now, aloneInACave(), PACE);
        assertEquals(Dread.Phase.BUILD, d.phase);
        int builds = 0;
        while (d.phase == Dread.Phase.BUILD && now < 10_000) {
            now += 20;
            Dread.Want w = d.want(now, aloneInACave(), PACE);
            if (w == Dread.Want.BUILD) {
                d.done(w, Scare.STEPS, now, PACE, r);
                builds++;
            }
        }
        assertEquals(Dread.Phase.PEAK, d.phase);
        assertTrue(builds >= Dread.MIN_BUILDS && builds <= Dread.MAX_BUILDS, "builds: " + builds);
        assertEquals(Dread.Want.PEAK, d.want(now, aloneInACave(), PACE));
        d.done(Dread.Want.PEAK, Scare.BEHIND_YOU, now, PACE, r);
        assertEquals(Dread.Phase.RELAX, d.phase);
        assertEquals(Dread.Want.NOTHING, d.want(now + 999, aloneInACave(), PACE), "silence after the peak");
        d.want(now + 1000, aloneInACave(), PACE);
        assertEquals(Dread.Phase.QUIET, d.phase);
    }

    @Test
    void noPeakWhileTheyAreNearlyDeadOrFighting() {
        Dread d = new Dread(0);
        d.phase = Dread.Phase.PEAK;
        Situation hurt = aloneInACave();
        hurt.lowHealth = true;
        assertEquals(Dread.Want.NOTHING, d.want(10, hurt, PACE));
        Situation fighting = aloneInACave();
        fighting.hostileNear = true;
        assertEquals(Dread.Want.NOTHING, d.want(10, fighting, PACE));
        assertEquals(Dread.Want.PEAK, d.want(10, aloneInACave(), PACE));
    }

    @Test
    void aPeakThatNeverFitsGivesUpAndRests() {
        Random r = new Random(2);
        Dread d = new Dread(0);
        d.phase = Dread.Phase.PEAK;
        d.done(Dread.Want.PEAK, null, 0, PACE, r);
        assertEquals(Dread.Phase.PEAK, d.phase, "nothing fit: try again later");
        d.want(Dread.PEAK_PATIENCE + 1, aloneInACave(), PACE);
        assertEquals(Dread.Phase.RELAX, d.phase);
    }

    @Test
    void aBuildWhereNothingFitsStartsOver() {
        Dread d = new Dread(0);
        d.level = 50;
        d.want(400, aloneInACave(), PACE);
        assertEquals(Dread.Phase.BUILD, d.phase);
        d.want(400 + PACE.buildGapTicks() * (Dread.MAX_BUILDS + 2) + 1, aloneInACave(), PACE);
        assertEquals(Dread.Phase.QUIET, d.phase);
    }

    @Test
    void catchingItEarnsARest() {
        Dread d = new Dread(0);
        d.phase = Dread.Phase.BUILD;
        d.rest(50);
        assertEquals(Dread.Phase.RELAX, d.phase);
    }

    @Test
    void rehearsalOnlyGivesOneSmallSignAtATime() {
        Dread d = new Dread(0);
        long now = 0;
        Dread.Want first = Dread.Want.NOTHING;
        while (first == Dread.Want.NOTHING && now < 4000) {
            now += 20;
            d.feel(aloneInACave(), 1.0);
            first = d.want(now, aloneInACave(), PACE, true);
        }
        assertEquals(Dread.Want.BUILD, first);
        d.done(first, Scare.STEPS, now, PACE, new java.util.Random(1));
        for (long t = now + 20; t < now + 380; t += 20) {
            assertEquals(Dread.Want.NOTHING, d.want(t, aloneInACave(), PACE, true), "quiet again after one sign");
        }
        assertEquals(Dread.Phase.QUIET, d.phase);
    }

    @Test
    void staggeredStartWaitsLonger() {
        Dread d = new Dread(0, 300);
        for (long t = 20; t < 700; t += 20) {
            d.feel(aloneInACave(), 1.0);
            assertEquals(Dread.Want.NOTHING, d.want(t, aloneInACave(), PACE));
        }
    }
}
