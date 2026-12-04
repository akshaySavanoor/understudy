package dev.understudy.dues;

import com.google.gson.Gson;
import java.util.*;
import net.minecraft.nbt.*;

/** World-owned state. Exact history uses individual NBT strings, with no total UTF string limit. */
public final class DuesData {
    private static final Gson JSON = new Gson();
    public boolean enabled = true, betrayal;
    final Map<UUID, Ledger> players = new HashMap<>();
    final Map<UUID, Long> victims = new HashMap<>();
    long dawn, lastWorldDay = Long.MIN_VALUE;
    /** Lava and magma Dues placed ("dim|pos|lava" or "dim|pos|magma"), turned back if danger goes to off. */
    final Deque<String> placed = new ArrayDeque<>();
    static final int MAX_PLACED = 256;
    void place(String dim, long pos, String kind) {
        placed.addLast(dim + "|" + pos + "|" + kind);
        while (placed.size() > MAX_PLACED) placed.removeFirst();
    }
    static final class Ledger {
        TaskGenerator.Memory memory = new TaskGenerator.Memory();
        TaskGenerator.Task task;
        double debt;
        int progress, run, streak, minuteTicks, buildSamples, samples;
        long issued, lastCalled = -1;
        /** Game time the current task (or its reroll) began: only brews after it count. */
        long taskStartedAt;
        long partnerOfflineSince;
        boolean freeSwapOffered;
        long presentAtDawn = -1;
        boolean rerolled, late;
        Map<String, Long> portals = new HashMap<>();
        long chest, origin, moved;
        transient long moveRetryAt, searchRetryAt;
        String chestDim = "", clue = "", contents = "";
        boolean bed, exactClue, costume, costumePending;
        String luredMob = "";
        long ledUntil;
        boolean clueDue;
        boolean slept, building, inCave, swimming, ledFriend;
        int mapId = -1;
        Set<Long> squares = new HashSet<>();
        int healthLeft;
        String lastChestDim = "";
        long lastChest;
    }
    Ledger of(UUID id) {
        return players.computeIfAbsent(id, k -> new Ledger());
    }

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag(), entries = new CompoundTag(), reserved = new CompoundTag();
        tag.putBoolean("enabled", enabled);
        tag.putBoolean("betrayal", betrayal);
        tag.putLong("dawn", dawn);
        tag.putLong("worldDay", lastWorldDay);
        players.forEach((id, p) -> {
            CompoundTag value = new CompoundTag();
            value.putString("ledger", JSON.toJson(p));
            ListTag history = new ListTag();
            p.memory.exact.forEach(key -> history.add(StringTag.valueOf(key)));
            value.put("history", history);
            entries.put(id.toString(), value);
        });
        victims.forEach((id, day) -> reserved.putLong(id.toString(), day));
        tag.put("players", entries);
        tag.put("victims", reserved);
        ListTag placedTags = new ListTag();
        placed.forEach(e -> placedTags.add(StringTag.valueOf(e)));
        tag.put("placed", placedTags);
        return tag;
    }

    public static DuesData load(CompoundTag tag) {
        DuesData data = new DuesData();
        if (!tag.contains("enabled"))
            return data;
        data.enabled = tag.getBooleanOr("enabled", false);
        data.betrayal = tag.getBooleanOr("betrayal", false);
        data.dawn = tag.getLongOr("dawn", 0L);
        data.lastWorldDay = tag.getLongOr("worldDay", 0L);
        CompoundTag entries = tag.getCompoundOrEmpty("players"), reserved = tag.getCompoundOrEmpty("victims");
        for (String id : entries.keySet()) {
            CompoundTag value = entries.getCompoundOrEmpty(id);
            Ledger p = JSON.fromJson(value.getStringOr("ledger", ""), Ledger.class);
            for (Tag key : value.getListOrEmpty("history")) p.memory.exact.add(dev.understudy.data.Nbt.string(key));
            data.players.put(UUID.fromString(id), p);
        }
        for (String id : reserved.keySet()) data.victims.put(UUID.fromString(id), reserved.getLongOr(id, 0L));
        for (Tag e : tag.getListOrEmpty("placed")) data.placed.addLast(dev.understudy.data.Nbt.string(e));
        return data;
    }
}
