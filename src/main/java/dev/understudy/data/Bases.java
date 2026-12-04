package dev.understudy.data;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.LongArrayTag;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

/**
 * Where anyone has built, for every player whether they joined the cast or not. Traps and world tricks stay out of
 * these chunks and the chunks around them. Counted per chunk, so it covers a whole base, not just the last few blocks.
 */
public final class Bases {
    /** A chunk is a base once it has this many placed blocks, or one important block (bed, chest, workstation, door). */
    public static final int PLACEMENTS_FOR_BASE = 4;
    public static final int IMPORTANT_WEIGHT = PLACEMENTS_FOR_BASE;
    /** Per dimension; the least-built chunks are forgotten first. */
    public static final int MAX_CHUNKS = 8192;

    private final Map<String, Map<Long, Integer>> chunks = new HashMap<>();

    public void add(String dimension, BlockPos pos, boolean important) {
        Map<Long, Integer> dim = chunks.computeIfAbsent(dimension, d -> new HashMap<>());
        dim.merge(chunkKey(pos.getX() >> 4, pos.getZ() >> 4), important ? IMPORTANT_WEIGHT : 1,
                (a, b) -> Math.min(1_000_000, a + b));
        if (dim.size() > MAX_CHUNKS) forgetWeakest(dim);
    }

    /** True if {@code pos} is in a built chunk or right next to one (16-32 blocks of margin). */
    public boolean near(String dimension, BlockPos pos) {
        return near(dimension, pos, PLACEMENTS_FOR_BASE);
    }

    /** Dues never changes terrain even near an isolated, newly placed block. */
    public boolean anyPlacementNear(String dimension, BlockPos pos) {
        return near(dimension, pos, 1);
    }

    private boolean near(String dimension, BlockPos pos, int minimum) {
        Map<Long, Integer> dim = chunks.get(dimension);
        if (dim == null || dim.isEmpty()) return false;
        int cx = pos.getX() >> 4;
        int cz = pos.getZ() >> 4;
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                if (dim.getOrDefault(chunkKey(cx + dx, cz + dz), 0) >= minimum) return true;
            }
        }
        return false;
    }

    public int size() {
        int n = 0;
        for (Map<Long, Integer> dim : chunks.values()) n += dim.size();
        return n;
    }

    public void clear() {
        chunks.clear();
    }

    private static void forgetWeakest(Map<Long, Integer> dim) {
        Iterator<Map.Entry<Long, Integer>> it = dim.entrySet().iterator();
        Long weakest = null;
        int least = Integer.MAX_VALUE;
        while (it.hasNext()) {
            Map.Entry<Long, Integer> e = it.next();
            if (e.getValue() < least) {
                least = e.getValue();
                weakest = e.getKey();
            }
        }
        if (weakest != null) dim.remove(weakest);
    }

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        for (Map.Entry<String, Map<Long, Integer>> e : chunks.entrySet()) {
            long[] flat = new long[e.getValue().size() * 2];
            int i = 0;
            for (Map.Entry<Long, Integer> c : e.getValue().entrySet()) {
                flat[i++] = c.getKey();
                flat[i++] = c.getValue();
            }
            tag.put(e.getKey(), new LongArrayTag(flat));
        }
        return tag;
    }

    public static Bases load(CompoundTag tag) {
        Bases b = new Bases();
        for (String dim : tag.keySet()) {
            long[] flat = tag.getLongArray(dim).orElse(new long[0]);
            Map<Long, Integer> m = new HashMap<>();
            for (int i = 0; i + 1 < flat.length; i += 2) m.put(flat[i], (int) Math.min(Integer.MAX_VALUE, flat[i + 1]));
            if (!m.isEmpty()) b.chunks.put(dim, m);
        }
        return b;
    }

    /** Same key as ChunkPos.pack. Written out so this class doesn't load ChunkPos (which needs the game bootstrapped). */
    static long chunkKey(int x, int z) {
        return x & 0xFFFFFFFFL | (z & 0xFFFFFFFFL) << 32;
    }
}
