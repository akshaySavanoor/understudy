package dev.understudy.speech;

import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import java.util.random.RandomGenerator;

/**
 * Chooses which learned line or clip to replay to some listeners. Hard rule: nobody ever gets the same replay
 * twice (silence beats a repeat). Preferences, in order:
 * <ol>
 *   <li>the wanted role, and no listener could hear the original</li>
 *   <li>a GENERAL one no listener heard</li>
 *   <li>only with {@code allowHeard}: the wanted role, then GENERAL, heard by as few listeners as possible</li>
 * </ol>
 * Other roles are never used as stand-ins for a specific wanted role (a greeting doesn't answer anything), but plain
 * chatter (GENERAL) may fall back to answers, then greetings.
 */
public final class ReplayPicker {
    private ReplayPicker() {}

    public interface Candidate {
        LineRole role();
        boolean heardBy(UUID listener);
        boolean playedTo(UUID listener);
    }

    @Nullable
    public static <T extends Candidate> T pick(List<T> candidates, Collection<UUID> listeners, LineRole wanted,
                                               boolean allowHeard, RandomGenerator random) {
        if (listeners.isEmpty() || candidates.isEmpty()) return null;
        T best = unheard(candidates, listeners, wanted, random);
        if (best == null && wanted != LineRole.GENERAL) best = unheard(candidates, listeners, LineRole.GENERAL, random);
        // Plain chatter can be anything they said in conversation: an answer or a hello still sounds like them.
        if (best == null && wanted == LineRole.GENERAL) best = unheard(candidates, listeners, LineRole.ANSWER, random);
        if (best == null && wanted == LineRole.GENERAL) best = unheard(candidates, listeners, LineRole.GREETING, random);
        if (best != null || !allowHeard) return best;
        best = leastHeard(candidates, listeners, wanted, random);
        if (best == null && wanted != LineRole.GENERAL) best = leastHeard(candidates, listeners, LineRole.GENERAL, random);
        if (best == null && wanted == LineRole.GENERAL) best = leastHeard(candidates, listeners, LineRole.ANSWER, random);
        if (best == null && wanted == LineRole.GENERAL) best = leastHeard(candidates, listeners, LineRole.GREETING, random);
        return best;
    }

    /** Nobody listening has had this one replayed to them yet. */
    public static boolean fresh(Candidate c, Collection<UUID> listeners) {
        for (UUID l : listeners) if (c.playedTo(l)) return false;
        return true;
    }

    public static int heardCount(Candidate c, Collection<UUID> listeners) {
        int n = 0;
        for (UUID l : listeners) if (c.heardBy(l)) n++;
        return n;
    }

    @Nullable
    private static <T extends Candidate> T unheard(List<T> candidates, Collection<UUID> listeners, LineRole role,
                                                   RandomGenerator random) {
        List<T> options = new ArrayList<>();
        for (T c : candidates) {
            if (c.role() == role && fresh(c, listeners) && heardCount(c, listeners) == 0) options.add(c);
        }
        return options.isEmpty() ? null : options.get(random.nextInt(options.size()));
    }

    @Nullable
    private static <T extends Candidate> T leastHeard(List<T> candidates, Collection<UUID> listeners, LineRole role,
                                                      RandomGenerator random) {
        List<T> options = new ArrayList<>();
        int fewest = Integer.MAX_VALUE;
        for (T c : candidates) {
            if (c.role() != role || !fresh(c, listeners)) continue;
            int heard = heardCount(c, listeners);
            if (heard < fewest) {
                fewest = heard;
                options.clear();
            }
            if (heard == fewest) options.add(c);
        }
        return options.isEmpty() ? null : options.get(random.nextInt(options.size()));
    }
}
