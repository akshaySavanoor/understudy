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
        /** It only learns. Nothing happens unless a stage manager cues it. */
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
    /** Story day the current round started, or -1 if not started yet. */
    public long roundStartDay = -1;
    /**
     * Ticks played with at least one player online. The story clock runs on this, not on the world's time of day, so
     * {@code /time set}, sleeping and a frozen daylight cycle can't move it.
     */
    public long playTicks;

    /** One story day is one full Minecraft day (20 minutes) of actual play. */
    public static final long STORY_DAY_TICKS = 24000L;

    public long storyDay() {
        return playTicks / STORY_DAY_TICKS;
    }

    public Result win(int rounds, boolean endless) {
        wins++;
        rage = Math.max(0, rage - 1);
        if (!endless && wins >= rounds) {
            ended = true;
            return Result.TRUE_ENDING;
        }
        round++;
        roundStartDay = -1;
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
        roundStartDay = -1;
    }

    /** Starts the round clock on first use, and keeps it sane if someone turns time backwards. */
    public long daysIn(long currentDay) {
        if (roundStartDay < 0 || currentDay < roundStartDay) roundStartDay = currentDay;
        return currentDay - roundStartDay;
    }

    public Stage stage(long currentDay, Intensity intensity) {
        long days = daysIn(currentDay);
        // The first round has the full slow start. Later rounds it comes back after a short rest.
        int rehearsal = round == 1 ? intensity.rehearsalDays : Math.min(1, intensity.rehearsalDays);
        if (days < rehearsal) return Stage.REHEARSAL;
        if (days < rehearsal + intensity.trapDelayDays && round == 1) return Stage.PERFORMING;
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
        tag.putLong("startDay", roundStartDay);
        tag.putLong("playTicks", playTicks);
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
        s.roundStartDay = tag.contains("startDay") ? tag.getLong("startDay") : -1;
        if (tag.contains("playTicks")) {
            s.playTicks = Math.max(0, tag.getLong("playTicks"));
        } else {
            // Saved by an older version on the world's day clock: start the play clock fresh.
            s.roundStartDay = -1;
        }
        return s;
    }
}
