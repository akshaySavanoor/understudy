package dev.understudy.director;

import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;

/**
 * Learns which of a player's chat lines actually make friends come over ("bro come", "vaa inga", "cave la diamond").
 * It never reads the words: a line counts as a call when, within a minute of it being sent, another player who was
 * at least {@link #MIN_START_DISTANCE} blocks away walks to where it was sent. Works in any language or slang.
 */
public final class CallLearner {
    static final double MIN_START_DISTANCE = 16;
    static final double ARRIVED_DISTANCE = 8;
    static final long WINDOW_TICKS = 1200;      // one minute
    static final int MAX_LINE_LENGTH = 60;
    private static final int MAX_PENDING = 20;

    public record Learned(UUID speaker, String line) {}

    private record Pending(UUID speaker, String line, String dimension, Vec3 at, long tick, Map<UUID, Double> startDistance) {}

    private final List<Pending> pending = new ArrayList<>();

    /**
     * @param others positions of the other players in the same dimension when the line was sent
     */
    public void onChat(UUID speaker, String line, String dimension, Vec3 at, long tick, Map<UUID, Vec3> others) {
        if (line.length() > MAX_LINE_LENGTH || line.startsWith("/")) return;
        Map<UUID, Double> far = new HashMap<>();
        others.forEach((id, pos) -> {
            double d = pos.distanceTo(at);
            if (!id.equals(speaker) && d >= MIN_START_DISTANCE) far.put(id, d);
        });
        if (far.isEmpty()) return;
        pending.add(new Pending(speaker, line, dimension, at, tick, far));
        while (pending.size() > MAX_PENDING) pending.remove(0);
    }

    /**
     * @param positionOf a player's current position in {@code dimension}, or null if they're elsewhere or offline
     * @return lines that just proved they work as calls
     */
    public List<Learned> tick(long tick, PositionLookup positionOf) {
        List<Learned> learned = new ArrayList<>();
        Iterator<Pending> it = pending.iterator();
        while (it.hasNext()) {
            Pending p = it.next();
            if (tick - p.tick() > WINDOW_TICKS) {
                it.remove();
                continue;
            }
            for (Map.Entry<UUID, Double> e : p.startDistance().entrySet()) {
                Vec3 now = positionOf.find(e.getKey(), p.dimension());
                if (now != null && now.distanceTo(p.at()) <= ARRIVED_DISTANCE) {
                    learned.add(new Learned(p.speaker(), p.line()));
                    it.remove();
                    break;
                }
            }
        }
        return learned;
    }

    public void forget(UUID speaker) {
        pending.removeIf(p -> p.speaker().equals(speaker));
    }

    int pendingCount() {
        return pending.size();
    }

    @FunctionalInterface
    public interface PositionLookup {
        @Nullable Vec3 find(UUID player, String dimension);
    }

    /** Adapts a simple id-to-position function that ignores the dimension (for tests). */
    static PositionLookup ignoringDimension(Function<UUID, Vec3> f) {
        return (id, dim) -> f.apply(id);
    }
}
