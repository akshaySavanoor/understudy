package dev.understudy.director;

/**
 * The numbers behind the Unmasking, kept free of Minecraft types so they can be tested on their own: how fast each
 * player's heart beats, how often the dark takes a bite, and how tough the clone is.
 */
final class Heartbeat {
    static final int CALM_BPM = 60;
    static final int PANIC_BPM = 140;
    /** At or inside this distance from the clone, the heart is at full panic. */
    static final double PANIC_DISTANCE = 8;
    /** Beyond this distance the clone doesn't raise the heart rate at all. */
    static final double CALM_DISTANCE = 32;
    /** At or below this health (3 hearts) the heart is at full panic. */
    static final float PANIC_HEALTH = 6;
    /** At or above this health (8 hearts) health doesn't raise the heart rate. */
    static final float CALM_HEALTH = 16;

    /** The drain starts every 10 s, and shrinks to every 3 s over 2 minutes without an exposure. */
    static final long DRAIN_START_TICKS = 200;
    static final long DRAIN_MIN_TICKS = 60;
    static final long DRAIN_RAMP_TICKS = 2400;

    static final int CLONE_BASE_HEALTH = 30;
    static final int CLONE_HEALTH_PER_PLAYER = 15;

    private Heartbeat() {}

    /** Beats per minute for a player this far from the clone, on this much health. */
    static int bpm(double cloneDistance, float health) {
        double near = clamp((CALM_DISTANCE - cloneDistance) / (CALM_DISTANCE - PANIC_DISTANCE));
        double hurt = clamp((CALM_HEALTH - health) / (CALM_HEALTH - PANIC_HEALTH));
        return (int) Math.round(CALM_BPM + (PANIC_BPM - CALM_BPM) * Math.max(near, hurt));
    }

    /** The warning before the clone appears: the heart speeds up from 45 to 80 bpm. */
    static int warningBpm(long ticksIn, long warningTicks) {
        double f = clamp(ticksIn / (double) Math.max(1, warningTicks));
        return (int) Math.round(45 + 35 * f);
    }

    /** Ticks between beats at this rate. */
    static long beatTicks(int bpm) {
        return Math.max(4, Math.round(1200.0 / Math.max(1, bpm)));
    }

    /** Ticks until the next half-heart is drained, given how long it has been since anyone exposed the clone. */
    static long drainInterval(long ticksSinceExposure) {
        double f = clamp(ticksSinceExposure / (double) DRAIN_RAMP_TICKS);
        return Math.round(DRAIN_START_TICKS - (DRAIN_START_TICKS - DRAIN_MIN_TICKS) * f);
    }

    /** The darkness advances every 30 seconds after the warning or a Spotlight pause. */
    static int pressureLevel(long ticksSincePause) {
        return (int) Math.clamp(ticksSincePause / 600, 0, 3);
    }

    /**
     * How many of {@code lights} lights are out at this heart rate: none at a calm 50 bpm, a third at 80 (the end of
     * the warning), all of them at 140.
     */
    static int lightsDown(int bpm, int lights) {
        return (int) Math.round(clamp((bpm - 50) / 90.0) * lights);
    }

    /** The clone's health: 45 with one player, 60 with two, and so on. */
    static int cloneHealth(int players) {
        return CLONE_BASE_HEALTH + CLONE_HEALTH_PER_PLAYER * Math.max(1, players);
    }

    private static double clamp(double v) {
        return Math.max(0, Math.min(1, v));
    }
}
