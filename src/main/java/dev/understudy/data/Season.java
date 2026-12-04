package dev.understudy.data;

import net.minecraft.nbt.CompoundTag;

/**
 * The story arc of one world, modelled on how popular horror mods escalate:
 * a quiet start (rehearsal days), stages that unlock over in-game days, cooldowns that shrink when it's angry,
 * a finale you can win, and a true ending after enough wins (unless endless mode is on).
 */
public final class Season {
    public static final int MAX_RAGE = 3;

    public enum Stage {
        /** It's learning. Only small signs: steps, a knock, a torch going out, a chest lid. */
        REHEARSAL,
        /** Stand-Ins and private scenes. */
        PERFORMING,
        /** Traps and lures are allowed too. */
        DANGEROUS
    }

    public enum Result {
        /** Players won the finale: the next round starts, a little harder. */
        NEXT_ROUND,
        /** Players won the last round: the Understudy is gone for good on this world. */
        TRUE_ENDING,
        /** It won: same round again, and it's angrier. */
        ANGRIER,
        /** Nobody won: the finale comes back soon. */
        DRAW
    }

    public int round = 1;
    public int wins;
    public int losses;
    public int draws;
    /** 0-3. Grows when it wins the finale; shrinks when it loses. Shorter cooldowns, harder hunts. */
    public int rage;
    public boolean ended;
    /**
     * Ticks played with at least one player online. The story clock runs on this, not on the world's time of day, so
     * {@code /time set}, sleeping and a frozen daylight cycle can't move it.
     */
    public long playTicks;
    /** {@link #playTicks} when the current round started, or -1 if not started yet. */
    public long roundStartTicks = -1;

    public static final long TICKS_PER_MINUTE = 1200L;

    public Result win(int rounds, boolean endless) {
        wins++;
        rage = Math.max(0, rage - 1);
        if (!endless && wins >= rounds) {
            ended = true;
            return Result.TRUE_ENDING;
        }
        round++;
        roundStartTicks = -1;
        return Result.NEXT_ROUND;
    }

    public Result loss() {
        losses++;
        rage = Math.min(MAX_RAGE, rage + 1);
        return Result.ANGRIER;
    }

    public Result draw() {
        draws++;
        return Result.DRAW;
    }

    public void reset() {
        round = 1;
        wins = 0;
        losses = 0;
        draws = 0;
        rage = 0;
        ended = false;
        roundStartTicks = -1;
    }

    /** Minutes played in this round. Starts the round clock on first use. */
    public long minutesIn() {
        if (roundStartTicks < 0 || playTicks < roundStartTicks) roundStartTicks = playTicks;
        return (playTicks - roundStartTicks) / TICKS_PER_MINUTE;
    }

    public Stage stage(Intensity intensity) {
        long minutes = minutesIn();
        // The first round has the full slow start. Later rounds it comes back after a short rest.
        int rehearsal = round == 1 ? intensity.rehearsalMinutes : Math.min(5, intensity.rehearsalMinutes);
        if (minutes < rehearsal) return Stage.REHEARSAL;
        if (round == 1 && minutes < intensity.dangerMinutes) return Stage.PERFORMING;
        return Stage.DANGEROUS;
    }

    /** Multiplier for cooldowns: 1.0 calm, down to 0.4 at full rage. */
    public double cooldownFactor() {
        return 1.0 - 0.2 * rage;
    }

    /** Whether traps (outside the finale) may kill. Round 1 traps only hurt. */
    public boolean lethalTraps(Danger danger) {
        return danger == Danger.LETHAL && (round >= 2 || rage >= 2);
    }

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putInt("round", round);
        tag.putInt("wins", wins);
        tag.putInt("losses", losses);
        tag.putInt("draws", draws);
        tag.putInt("rage", rage);
        tag.putBoolean("ended", ended);
        tag.putLong("playTicks", playTicks);
        tag.putLong("roundStart", roundStartTicks);
        return tag;
    }

    public static Season load(CompoundTag tag) {
        Season s = new Season();
        if (tag.isEmpty()) return s;
        s.round = Math.max(1, tag.getInt("round"));
        s.wins = tag.getInt("wins");
        s.losses = tag.getInt("losses");
        s.draws = tag.getInt("draws");
        s.rage = Math.max(0, Math.min(MAX_RAGE, tag.getInt("rage")));
        s.ended = tag.getBoolean("ended");
        // Worlds from before 0.8 kept a day-based clock: the play clock starts fresh.
        s.playTicks = Math.max(0, tag.getLong("playTicks"));
        s.roundStartTicks = tag.contains("roundStart") ? tag.getLong("roundStart") : -1;
        return s;
    }
}
