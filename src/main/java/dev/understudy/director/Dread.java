package dev.understudy.director;

import java.util.EnumMap;
import java.util.Locale;
import java.util.Map;
import java.util.Random;

/**
 * One player's tension, the way a horror film paces it: long quiet, a slow build of small wrong things,
 * one real scare, then a long silence so the next one lands.
 * <p>
 * Dread (0-100) rises while you're alone, underground, in the dark or out at night, and falls near friends or at
 * home in daylight. High dread makes the build shorter and the peak come sooner. Low dread only slows it down, so
 * a group standing together still gets the scares that work on groups (a friend's face slipping, a whisper).
 * <p>
 * No Minecraft types here, so the pacing can be tested on its own.
 */
final class Dread {
    enum Phase { QUIET, BUILD, PEAK, RELAX }

    enum Want { NOTHING, BUILD, PEAK }

    static final double BUILD_AT = 20;
    static final double PEAK_AT = 60;
    static final int MIN_BUILDS = 2;
    static final int MAX_BUILDS = 4;
    static final double BUILD_KICK = 10;
    static final double PEAK_KICK = 25;
    /** A peak that can't find anything that fits gives up after this long, and the player gets a rest anyway. */
    static final long PEAK_PATIENCE = 20L * 180;
    static final long RETRY = 20L * 10;

    /** How long each phase takes, from the intensity (and shortened by rage). */
    record Pacing(long quietTicks, long buildGapTicks, long relaxTicks, double rate) {}

    double level;
    Phase phase = Phase.QUIET;
    long phaseStart;
    long nextScare;
    int builds;
    final Map<Scare, Long> lastUsed = new EnumMap<>(Scare.class);
    Scare last;

    Dread(long now) {
        this(now, 0);
    }

    /** {@code stagger}: extra quiet before this player's first build, so friends don't all start at once. */
    Dread(long now, long stagger) {
        this.phaseStart = now + Math.max(0, stagger);
    }

    /** One second passes. */
    void feel(Situation s, double rate) {
        double d = 0.12;                        // the world itself is unsettling
        if (s.alone) d += 0.35;
        if (s.friendClose) d -= 0.45;
        if (s.underground) d += 0.3;
        if (s.dark) d += 0.3;
        if (s.night && !s.underground) d += 0.25;
        if (s.atBase && !s.night) d -= 0.3;
        if (s.lowHealth) d -= 0.3;
        if (phase == Phase.RELAX) d -= 0.6;
        level = clamp(level + (d > 0 ? d * rate : d));
    }

    /** What the director should try right now. */
    Want want(long now, Situation s, Pacing p) {
        return want(now, s, p, false);
    }

    /**
     * What the director should try right now. With {@code signsOnly} (the rehearsal), a build is one small sign and
     * then quiet again: no peak.
     */
    Want want(long now, Situation s, Pacing p, boolean signsOnly) {
        long in = now - phaseStart;
        if (signsOnly && phase == Phase.PEAK) {
            enter(Phase.RELAX, now);
            return Want.NOTHING;
        }
        switch (phase) {
            case QUIET -> {
                if (in >= p.quietTicks() && (level >= BUILD_AT || in >= 2 * p.quietTicks())) {
                    enter(Phase.BUILD, now);
                    // The first small thing comes quickly once the build starts.
                    nextScare = now + p.buildGapTicks() / 2;
                }
                return Want.NOTHING;
            }
            case BUILD -> {
                if (in > p.buildGapTicks() * (MAX_BUILDS + 2)) {
                    // Nothing small fit for too long. If something happened at all, go for the peak; otherwise start over.
                    if (builds == 0) {
                        enter(Phase.QUIET, now);
                        return Want.NOTHING;
                    }
                    builds = MAX_BUILDS;
                }
                if (signsOnly && builds >= 1) {
                    enter(Phase.QUIET, now);
                    return Want.NOTHING;
                }
                if (s.sleeping || s.hostileNear) return Want.NOTHING;
                boolean ready = !signsOnly && (builds >= MAX_BUILDS || (builds >= MIN_BUILDS && level >= PEAK_AT));
                if (ready && s.lowHealth) return Want.NOTHING;   // wait for them to heal, then the peak
                if (ready) {
                    enter(Phase.PEAK, now);
                    nextScare = now;
                } else if (now >= nextScare) {
                    return Want.BUILD;
                }
                return phase == Phase.PEAK ? Want.PEAK : Want.NOTHING;
            }
            case PEAK -> {
                if (in > PEAK_PATIENCE) {
                    enter(Phase.RELAX, now);
                    return Want.NOTHING;
                }
                if (s.sleeping || s.hostileNear || s.lowHealth || now < nextScare) return Want.NOTHING;
                return Want.PEAK;
            }
            default -> {
                if (in >= p.relaxTicks()) enter(Phase.QUIET, now);
                return Want.NOTHING;
            }
        }
    }

    /** Reports how the attempt went. */
    void done(Want want, Scare scare, long now, Pacing p, Random random) {
        if (scare == null) {
            nextScare = now + RETRY;
            return;
        }
        lastUsed.put(scare, now);
        last = scare;
        if (want == Want.BUILD) {
            builds++;
            level = clamp(level + BUILD_KICK);
            // The more scared they are, the faster the next one comes.
            double speed = 1.25 - level / 100.0;
            nextScare = now + (long) (p.buildGapTicks() * speed * (0.7 + random.nextDouble() * 0.6));
        } else if (want == Want.PEAK) {
            level = clamp(level + PEAK_KICK);
            enter(Phase.RELAX, now);
        }
    }

    /** The real friend was put in the spotlight by mistake: the Understudy enjoyed that. Everything comes sooner. */
    void applause(long now, Pacing p) {
        level = clamp(level + 15);
        if (phase == Phase.RELAX || phase == Phase.QUIET) phaseStart -= (phase == Phase.RELAX ? p.relaxTicks() : p.quietTicks()) / 2;
    }

    /** They caught it in the act: they've earned a rest. */
    void rest(long now) {
        enter(Phase.RELAX, now);
    }

    private void enter(Phase next, long now) {
        phase = next;
        phaseStart = now;
        if (next == Phase.BUILD || next == Phase.QUIET) builds = 0;
    }

    String describe(long now, Pacing p) {
        long in = now - phaseStart;
        String next = switch (phase) {
            case QUIET -> "build starts in ~" + Math.max(0, (p.quietTicks() - in) / 20) + "s"
                    + (level < BUILD_AT ? " (needs dread " + (int) BUILD_AT + ", or ~" + Math.max(0, (2 * p.quietTicks() - in) / 20) + "s)" : "");
            case BUILD -> builds + " small scare(s) so far, next in ~" + Math.max(0, (nextScare - now) / 20) + "s";
            case PEAK -> "looking for the right moment";
            case RELAX -> "silence for ~" + Math.max(0, (p.relaxTicks() - in) / 20) + "s";
        };
        return String.format(Locale.ROOT, "dread %d/100, %s: %s", (int) level, phase.name().toLowerCase(Locale.ROOT), next);
    }

    private static double clamp(double v) {
        return Math.max(0, Math.min(100, v));
    }
}
