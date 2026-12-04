package dev.understudy.speech;

import dev.understudy.data.Season;

import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Turns "what was happening" into a {@link LineRole}, and the story into a corruption stage. Pure logic, no
 * Minecraft types, so the thresholds are unit-tested.
 */
public final class RoleRules {
    public static final long NEVER = Long.MIN_VALUE;
    public static final long GREETING_MILLIS = 30_000;
    public static final long CHAT_ANSWER_MILLIS = 6_000;
    public static final long VOICE_ANSWER_MILLIS = 2_000;
    public static final long HURT_MILLIS = 5_000;
    /** A whisper answers the viewer when they chatted this recently. */
    public static final long WHISPER_ANSWER_MILLIS = 10_000;
    public static final double HOSTILE_RANGE = 8;
    public static final float LOW_HEALTH = 6F;
    /** Who could hear a voice clip when it was recorded (Simple Voice Chat's default proximity range). */
    public static final double VOICE_HEARING_RANGE = 48;

    private RoleRules() {}

    /** What was happening to the speaker at {@code now}. */
    public record Moment(long now, long joinedAt, long lastOtherSpoke, long lastHurt, boolean hostileNear, float health) {}

    /** How a voice clip starts: its role, and who could hear the original. {@code tag} is passed through untouched. */
    public record ClipStart(LineRole role, Set<UUID> heard, Object tag) {
        public static final ClipStart UNKNOWN = new ClipStart(LineRole.GENERAL, Set.of(), null);
    }

    /** True if {@code then} happened at most {@code window} ms before {@code now}. */
    public static boolean within(long now, long then, long window) {
        return then != NEVER && now >= then && now - then <= window;
    }

    /**
     * Danger first (it's the most telling), then a greeting, then an answer. CALL is never inferred here: only the
     * call learner can prove a line works as a call.
     */
    public static LineRole infer(Moment m, boolean voice) {
        if (within(m.now(), m.lastHurt(), HURT_MILLIS) || m.hostileNear() || m.health() <= LOW_HEALTH) return LineRole.DANGER;
        if (within(m.now(), m.joinedAt(), GREETING_MILLIS)) return LineRole.GREETING;
        if (within(m.now(), m.lastOtherSpoke(), voice ? VOICE_ANSWER_MILLIS : CHAT_ANSWER_MILLIS)) return LineRole.ANSWER;
        return LineRole.GENERAL;
    }

    /**
     * The start of a voice clip, worked out on the voice thread from the latest server snapshot.
     * @param snapshot every online player, as last published by the server thread
     * @param lastVoiced when each player last sent a voiced frame
     */
    public static ClipStart clipStart(UUID speaker, long now, Map<UUID, Presence> snapshot, Map<UUID, Long> lastVoiced) {
        Presence me = snapshot.get(speaker);
        if (me == null) return ClipStart.UNKNOWN;
        Set<UUID> heard = new HashSet<>();
        long lastOther = NEVER;
        for (Presence p : snapshot.values()) {
            if (p.id().equals(speaker) || !p.dimension().equals(me.dimension())) continue;
            if (p.distanceTo(me) > VOICE_HEARING_RANGE) continue;
            heard.add(p.id());
            Long t = lastVoiced.get(p.id());
            if (t != null && t > lastOther && t <= now) lastOther = t;
        }
        LineRole role = infer(new Moment(now, me.joinedAt(), lastOther, me.lastHurt(), me.hostileNear(), me.health()), true);
        return new ClipStart(role, Set.copyOf(heard), snapshot);
    }

    /**
     * How wrong replays sound: 0 = rehearsal or performing at rage 0, 1 = dangerous, 2 = rage 1,
     * 3 = rage 2+ or the finale hunt.
     */
    public static int storyStage(Season.Stage stage, int rage, boolean hunt) {
        if (hunt || rage >= 2) return 3;
        if (rage == 1) return 2;
        return stage == Season.Stage.DANGEROUS ? 1 : 0;
    }
}
