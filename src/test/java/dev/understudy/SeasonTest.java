package dev.understudy;

import dev.understudy.data.Danger;
import dev.understudy.data.Intensity;
import dev.understudy.data.Season;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class SeasonTest {
    @Test
    void threeWinsReachTheTrueEnding() {
        Season s = new Season();
        assertEquals(Season.Result.NEXT_ROUND, s.win(3, false));
        assertEquals(2, s.round);
        assertEquals(Season.Result.NEXT_ROUND, s.win(3, false));
        assertEquals(Season.Result.TRUE_ENDING, s.win(3, false));
        assertTrue(s.ended);
    }

    @Test
    void endlessNeverEnds() {
        Season s = new Season();
        for (int i = 0; i < 10; i++) assertEquals(Season.Result.NEXT_ROUND, s.win(3, true));
        assertFalse(s.ended);
        assertEquals(11, s.round);
    }

    @Test
    void losingMakesItAngryAndKeepsTheRound() {
        Season s = new Season();
        for (int i = 0; i < 5; i++) assertEquals(Season.Result.ANGRIER, s.loss());
        assertEquals(1, s.round, "a loss doesn't move the story on");
        assertEquals(Season.MAX_RAGE, s.rage, "rage is capped");
        assertEquals(0.4, s.cooldownFactor(), 1e-9);
        s.win(3, false);
        assertEquals(Season.MAX_RAGE - 1, s.rage, "winning calms it down");
    }

    @Test
    void drawChangesNothingButTheCount() {
        Season s = new Season();
        assertEquals(Season.Result.DRAW, s.draw());
        assertEquals(1, s.round);
        assertEquals(0, s.rage);
        assertEquals(1, s.draws);
    }

    private static void playMinutes(Season s, long minutes) {
        s.playTicks += minutes * Season.TICKS_PER_MINUTE;
    }

    @Test
    void stagesUnlockOverPlayTime() {
        Season s = new Season();
        // standard: 20 min of small signs, sightings until minute 45, then everything
        assertEquals(Season.Stage.REHEARSAL, s.stage(Intensity.STANDARD), "the round starts at the first tick");
        playMinutes(s, 19);
        assertEquals(Season.Stage.REHEARSAL, s.stage(Intensity.STANDARD));
        playMinutes(s, 1);
        assertEquals(Season.Stage.PERFORMING, s.stage(Intensity.STANDARD));
        playMinutes(s, 25);
        assertEquals(Season.Stage.DANGEROUS, s.stage(Intensity.STANDARD));
        Season creator = new Season();
        creator.stage(Intensity.CREATOR);
        playMinutes(creator, 3);
        assertEquals(Season.Stage.PERFORMING, creator.stage(Intensity.CREATOR));
    }

    @Test
    void laterRoundsComeBackFaster() {
        Season s = new Season();
        s.stage(Intensity.STANDARD);
        playMinutes(s, 200);
        s.win(3, false);
        assertEquals(Season.Stage.REHEARSAL, s.stage(Intensity.STANDARD), "a short rest after a win");
        playMinutes(s, 5);
        assertEquals(Season.Stage.DANGEROUS, s.stage(Intensity.STANDARD), "round 2 skips the slow build-up");
    }

    @Test
    void storyClockIgnoresTheTimeOfDayAndSurvivesSaving() {
        Season s = new Season();
        s.stage(Intensity.STANDARD);
        playMinutes(s, 30);
        Season copy = Season.load(s.save());
        assertEquals(30, copy.minutesIn());
        assertEquals(Season.Stage.PERFORMING, copy.stage(Intensity.STANDARD));
        Season old = Season.load(new net.minecraft.nbt.CompoundTag());
        assertEquals(0, old.minutesIn(), "worlds from before 0.8 start the play clock fresh");
    }

    @Test
    void roundOneTrapsNeverKill() {
        Season s = new Season();
        assertFalse(s.lethalTraps(Danger.LETHAL));
        s.win(3, false);
        assertTrue(s.lethalTraps(Danger.LETHAL));
        assertFalse(s.lethalTraps(Danger.HURTS));
        Season angry = new Season();
        angry.loss();
        angry.loss();
        assertTrue(angry.lethalTraps(Danger.LETHAL), "an angry round 1 can kill");
    }

    @Test
    void survivesSaveAndLoad() {
        Season s = new Season();
        s.win(5, false);
        s.loss();
        s.draw();
        s.roundStartTicks = 42;
        Season copy = Season.load(s.save());
        assertEquals(s.round, copy.round);
        assertEquals(s.wins, copy.wins);
        assertEquals(s.losses, copy.losses);
        assertEquals(s.draws, copy.draws);
        assertEquals(s.rage, copy.rage);
        assertEquals(42, copy.roundStartTicks);
        assertEquals(1, Season.load(new net.minecraft.nbt.CompoundTag()).round, "old worlds start at round 1");
    }

    @Test
    void creatorIsFasterThanStandardThanSubtle() {
        assertTrue(Intensity.CREATOR.trapCooldownMillis < Intensity.STANDARD.trapCooldownMillis);
        assertTrue(Intensity.STANDARD.trapCooldownMillis < Intensity.SUBTLE.trapCooldownMillis);
        assertTrue(Intensity.CREATOR.minPlayTicks < Intensity.STANDARD.minPlayTicks);
        assertEquals(45L * 60 * 20, Intensity.STANDARD.minPlayTicks, "standard: nothing hurts you in your first 45 minutes");
        assertTrue(Intensity.STANDARD.minPlayTicks >= Intensity.STANDARD.dangerMinutes * Season.TICKS_PER_MINUTE);
    }
}
