package dev.understudy.speech;

import dev.understudy.data.Season;


/**
 * Turns "what was happening" into a {@link LineRole}, and the story into a corruption stage. Pure logic, no
 * Minecraft types, so the thresholds are unit-tested.
 */
public final class RoleRules {
    public static final long NEVER = Long.MIN_VALUE;
    public static final long GREETING_MILLIS = 30_000;
    public static final long CHAT_ANSWER_MILLIS = 6_000;
    public static final long HURT_MILLIS = 5_000;
    /** A whisper answers the viewer when they chatted this recently. */
    public static final long WHISPER_ANSWER_MILLIS = 10_000;
    public static final double HOSTILE_RANGE = 8;
    public static final float LOW_HEALTH = 6F;

    private RoleRules() {}

    /** What was happening to the speaker at {@code now}. */
    public record Moment(long now, long joinedAt, long lastOtherSpoke, long lastHurt, boolean hostileNear, float health) {}

    /** True if {@code then} happened at most {@code window} ms before {@code now}. */
    public static boolean within(long now, long then, long window) {
        return then != NEVER && now >= then && now - then <= window;
    }

    /**
     * Danger first (it's the most telling), then a greeting, then an answer. CALL is never inferred here: only the
     * call learner can prove a line works as a call.
     */
    public static LineRole infer(Moment m) {
        if (within(m.now(), m.lastHurt(), HURT_MILLIS) || m.hostileNear() || m.health() <= LOW_HEALTH) return LineRole.DANGER;
        if (within(m.now(), m.joinedAt(), GREETING_MILLIS)) return LineRole.GREETING;
        if (within(m.now(), m.lastOtherSpoke(), CHAT_ANSWER_MILLIS)) return LineRole.ANSWER;
        return LineRole.GENERAL;
    }

    /**
     * How wrong replays sound: 0 = rehearsal or performing, 1 = dangerous, 2 = after one Unmasking,
     * 3 = after two or more, or during one.
     */
    public static int storyStage(Season.Stage stage, int unmaskings, boolean unmasking) {
        if (unmasking || unmaskings >= 2) return 3;
        if (unmaskings == 1) return 2;
        return stage == Season.Stage.DANGEROUS ? 1 : 0;
    }
}
