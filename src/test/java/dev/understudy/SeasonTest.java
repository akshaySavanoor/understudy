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

    @Test
    void stagesUnlockOverDays() {
        Season s = new Season();
        // standard: 3 rehearsal days, then 2 days of performances, then traps
        assertEquals(Season.Stage.REHEARSAL, s.stage(100, Intensity.STANDARD));
        assertEquals(Season.Stage.REHEARSAL, s.stage(102, Intensity.STANDARD));
        assertEquals(Season.Stage.PERFORMING, s.stage(103, Intensity.STANDARD));
        assertEquals(Season.Stage.DANGEROUS, s.stage(105, Intensity.STANDARD));
        // creator mode is ready immediately
        assertEquals(Season.Stage.DANGEROUS, new Season().stage(0, Intensity.CREATOR));
    }

    @Test
    void laterRoundsComeBackFaster() {
        Season s = new Season();
        s.stage(10, Intensity.STANDARD);
        s.win(3, false);
        assertEquals(Season.Stage.REHEARSAL, s.stage(20, Intensity.STANDARD), "a one-day rest after a win");
        assertEquals(Season.Stage.DANGEROUS, s.stage(21, Intensity.STANDARD), "round 2 skips the slow build-up");
    }

    @Test
    void timeGoingBackwardsDoesNotBreakTheClock() {
        Season s = new Season();
        s.stage(50, Intensity.STANDARD);
        assertEquals(0, s.daysIn(10), "/time set backwards restarts the round clock instead of going negative");
    }

    @Test
    void storyClockRunsOnPlayTime() {
        Season s = new Season();
        assertEquals(Season.Stage.REHEARSAL, s.stage(s.storyDay(), Intensity.STANDARD), "the round starts at the first tick");
        s.playTicks = 3 * Season.STORY_DAY_TICKS - 1;
        assertEquals(Season.Stage.REHEARSAL, s.stage(s.storyDay(), Intensity.STANDARD));
        s.playTicks++;
        assertEquals(Season.Stage.PERFORMING, s.stage(s.storyDay(), Intensity.STANDARD));
        Season copy = Season.load(s.save());
        assertEquals(s.playTicks, copy.playTicks);
        assertEquals(Season.Stage.PERFORMING, copy.stage(copy.storyDay(), Intensity.STANDARD));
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
        s.roundStartDay = 42;
        Season copy = Season.load(s.save());
        assertEquals(s.round, copy.round);
        assertEquals(s.wins, copy.wins);
        assertEquals(s.losses, copy.losses);
        assertEquals(s.draws, copy.draws);
        assertEquals(s.rage, copy.rage);
        assertEquals(42, copy.roundStartDay);
        assertEquals(1, Season.load(new net.minecraft.nbt.CompoundTag()).round, "old worlds start at round 1");
    }

    @Test
    void creatorIsFasterThanStandardThanSubtle() {
        assertTrue(Intensity.CREATOR.trapCooldownMillis < Intensity.STANDARD.trapCooldownMillis);
        assertTrue(Intensity.STANDARD.trapCooldownMillis < Intensity.SUBTLE.trapCooldownMillis);
        assertTrue(Intensity.CREATOR.minPlayTicks < Intensity.STANDARD.minPlayTicks);
        assertEquals(60L * 60 * 20, Intensity.STANDARD.minPlayTicks, "standard: nothing hurts you in your first hour");
    }
}
