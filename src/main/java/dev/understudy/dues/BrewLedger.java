package dev.understudy.dues;

import java.util.*;

/**
 * Which potions each brewing stand really brewed, and for whom. A potion only counts toward a "brew" task when it came
 * out of a stand that brewed it while the taker was there (nearby or using the stand), after their task began. A
 * potion someone hands you, put into a stand and taken out again, counts for nothing.
 */
public final class BrewLedger {
    /** Per stand, the oldest batches are forgotten first. */
    static final int MAX_BATCHES = 8;
    static final int MAX_STANDS = 1024;

    record Batch(long tick, Set<UUID> brewers, Map<String, Integer> unclaimed) {}

    private final Map<String, Deque<Batch>> stands = new LinkedHashMap<>(16, 0.75f, true) {
        @Override protected boolean removeEldestEntry(Map.Entry<String, Deque<Batch>> eldest) {
            return size() > MAX_STANDS;
        }
    };

    /** A stand finished brewing these potions (one entry per output slot) with these players at it. */
    public void brewed(String stand, long tick, Collection<UUID> brewers, List<String> potions) {
        if (potions.isEmpty()) return;
        Map<String, Integer> counts = new HashMap<>();
        for (String potion : potions) counts.merge(potion, 1, Integer::sum);
        Deque<Batch> batches = stands.computeIfAbsent(stand, k -> new ArrayDeque<>());
        // Brewing again turns the previous outputs into the new ones: what was unclaimed is now this batch.
        batches.clear();
        batches.addLast(new Batch(tick, Set.copyOf(brewers), counts));
        while (batches.size() > MAX_BATCHES) batches.removeFirst();
    }

    /**
     * A potion was taken out of a stand. Uses up one brewed potion of that kind either way.
     * @return when it was brewed, if {@code taker} brewed it; or -1 when it doesn't count
     */
    public long take(String stand, UUID taker, String potion) {
        Deque<Batch> batches = stands.get(stand);
        if (batches == null) return -1;
        for (Iterator<Batch> it = batches.descendingIterator(); it.hasNext(); ) {
            Batch b = it.next();
            Integer left = b.unclaimed.get(potion);
            if (left == null || left <= 0) continue;
            if (left == 1) b.unclaimed.remove(potion); else b.unclaimed.put(potion, left - 1);
            if (b.unclaimed.isEmpty()) it.remove();
            return b.brewers.contains(taker) ? b.tick : -1;
        }
        return -1;
    }

    public static String key(String dimension, long pos) {
        return dimension + "@" + pos;
    }
}
