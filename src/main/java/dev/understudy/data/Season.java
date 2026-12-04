package dev.understudy.data;

import net.minecraft.nbt.CompoundTag;

/**
 * The story of one world, on a clock of real play time: a quiet start (rehearsal), sightings, then danger, and now
 * and then the Unmasking. There are no rounds and no ending: the Understudy only gets better at being you.
 */
public final class Season {
    public enum Stage {
        /** It's learning. Only small signs: steps, a knock, a torch going out, a chest lid. */
        REHEARSAL,
        /** Stand-Ins and private scenes. */
        PERFORMING,
        /** Traps, lures and the Unmasking are allowed too. */
        DANGEROUS
    }

    public static final long TICKS_PER_MINUTE = 1200L;

    /**
     * Ticks played with at least one player online. The story clock runs on this, not on the world's time of day, so
     * {@code /time set}, sleeping and a frozen daylight cycle can't move it.
     */
    public long playTicks;
    /** {@link #playTicks} when the story started, or -1 if not started yet. */
    public long storyStartTicks = -1;
    /** Unmaskings so far on this world, and how they went. */
    public int unmaskings;
    public int unmaskingsWon;
    public int unmaskingsLost;
    /** {@link #playTicks} at the end of the last Unmasking, or -1 if there hasn't been one. */
    public long lastUnmaskingTicks = -1;

    /** Minutes played since the story started. Starts the story clock on first use. */
    public long minutesIn() {
        if (storyStartTicks < 0 || playTicks < storyStartTicks) storyStartTicks = playTicks;
        return (playTicks - storyStartTicks) / TICKS_PER_MINUTE;
    }

    public Stage stage(Intensity intensity) {
        long minutes = minutesIn();
        if (minutes < intensity.rehearsalMinutes) return Stage.REHEARSAL;
        if (minutes < intensity.dangerMinutes) return Stage.PERFORMING;
        return Stage.DANGEROUS;
    }

    /** Minutes of play since the last Unmasking ended, or {@link Long#MAX_VALUE} if there hasn't been one. */
    public long minutesSinceUnmasking() {
        if (lastUnmaskingTicks < 0 || playTicks < lastUnmaskingTicks) return Long.MAX_VALUE;
        return (playTicks - lastUnmaskingTicks) / TICKS_PER_MINUTE;
    }

    public void recordUnmasking(boolean won) {
        unmaskings++;
        if (won) unmaskingsWon++;
        else unmaskingsLost++;
        lastUnmaskingTicks = playTicks;
    }

    /** Whether traps may kill: danger lethal, and only after the world's first Unmasking. */
    public boolean lethalTraps(Danger danger) {
        return danger == Danger.LETHAL && unmaskings >= 1;
    }

    public void reset() {
        storyStartTicks = -1;
        unmaskings = 0;
        unmaskingsWon = 0;
        unmaskingsLost = 0;
        lastUnmaskingTicks = -1;
    }

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putLong("playTicks", playTicks);
        tag.putLong("storyStart", storyStartTicks);
        tag.putInt("unmaskings", unmaskings);
        tag.putInt("unmaskingsWon", unmaskingsWon);
        tag.putInt("unmaskingsLost", unmaskingsLost);
        tag.putLong("lastUnmasking", lastUnmaskingTicks);
        return tag;
    }

    public static Season load(CompoundTag tag) {
        Season s = new Season();
        if (tag.isEmpty()) return s;
        // Worlds from before 0.8 kept a day-based clock: the play clock starts fresh.
        s.playTicks = Math.max(0, tag.getLongOr("playTicks", 0L));
        if (tag.contains("storyStart")) s.storyStartTicks = tag.getLongOr("storyStart", 0L);
        else if (tag.contains("roundStart")) s.storyStartTicks = tag.getLongOr("roundStart", 0L);
        if (tag.contains("unmaskings")) {
            s.unmaskings = Math.max(0, tag.getIntOr("unmaskings", 0));
            s.unmaskingsWon = Math.max(0, tag.getIntOr("unmaskingsWon", 0));
            s.unmaskingsLost = Math.max(0, tag.getIntOr("unmaskingsLost", 0));
            s.lastUnmaskingTicks = tag.contains("lastUnmasking") ? tag.getLongOr("lastUnmasking", 0L) : -1;
        } else {
            // 0.7 finales (wins and losses) count as Unmaskings already played.
            s.unmaskingsWon = Math.max(0, tag.getIntOr("wins", 0));
            s.unmaskingsLost = Math.max(0, tag.getIntOr("losses", 0));
            s.unmaskings = s.unmaskingsWon + s.unmaskingsLost;
        }
        return s;
    }
}
