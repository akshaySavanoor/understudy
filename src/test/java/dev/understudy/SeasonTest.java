package dev.understudy;

import dev.understudy.data.Danger;
import dev.understudy.data.Intensity;
import dev.understudy.data.Season;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class SeasonTest {
    @Test
    void unmaskingsAreCounted() {
        Season s = new Season();
        s.playTicks = 5000;
        assertEquals(Long.MAX_VALUE, s.minutesSinceUnmasking(), "never had one");
        s.recordUnmasking(true);
        s.recordUnmasking(false);
        assertEquals(2, s.unmaskings);
        assertEquals(1, s.unmaskingsWon);
        assertEquals(1, s.unmaskingsLost);
        s.playTicks += 90 * Season.TICKS_PER_MINUTE;
        assertEquals(90, s.minutesSinceUnmasking());
    }

    private static void playMinutes(Season s, long minutes) {
        s.playTicks += minutes * Season.TICKS_PER_MINUTE;
    }

    @Test
    void stagesUnlockOverPlayTime() {
        Season s = new Season();
        // standard: 20 min of small signs, sightings until minute 45, then everything
        assertEquals(Season.Stage.REHEARSAL, s.stage(Intensity.STANDARD), "the story starts at the first tick");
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
    void trapsOnlyKillAfterTheFirstUnmasking() {
        Season s = new Season();
        assertFalse(s.lethalTraps(Danger.LETHAL));
        s.recordUnmasking(true);
        assertTrue(s.lethalTraps(Danger.LETHAL));
        assertFalse(s.lethalTraps(Danger.HURTS));
    }

    @Test
    void survivesSaveAndLoad() {
        Season s = new Season();
        s.playTicks = 99_000;
        s.storyStartTicks = 42;
        s.recordUnmasking(false);
        Season copy = Season.load(s.save());
        assertEquals(99_000, copy.playTicks);
        assertEquals(42, copy.storyStartTicks);
        assertEquals(1, copy.unmaskings);
        assertEquals(1, copy.unmaskingsLost);
        assertEquals(99_000, copy.lastUnmaskingTicks);
    }

    @Test
    void oldFinalesCountAsUnmaskings() {
        net.minecraft.nbt.CompoundTag old = new net.minecraft.nbt.CompoundTag();
        old.putInt("round", 2);
        old.putInt("wins", 1);
        old.putInt("losses", 2);
        old.putInt("rage", 2);
        old.putLong("roundStart", 7);
        Season s = Season.load(old);
        assertEquals(3, s.unmaskings);
        assertEquals(1, s.unmaskingsWon);
        assertEquals(7, s.storyStartTicks);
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
