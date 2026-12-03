package dev.understudy.data;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/** Per-world state, saved as data/understudy.dat inside the world folder. */
public class UnderstudyData extends SavedData {
    private static final int MAX_PLAYBILL = 100;
    private static final Factory<UnderstudyData> FACTORY =
            new Factory<>(UnderstudyData::new, UnderstudyData::load, null);

    public final Map<UUID, CastMember> cast = new HashMap<>();
    public final List<PlaybillEntry> playbill = new ArrayList<>();
    public Intensity intensity = Intensity.STANDARD;
    public boolean enabled = true;
    public long lastPerformanceMillis;
    public long lastSceneMillis;
    /** Performances since the last Curtain (Act IV). */
    public int performancesSinceCurtain;
    public int curtains;
    /** Cast members who were offline at a Curtain and still need their copy of the Playbill. */
    public final Set<UUID> pendingPlaybill = new HashSet<>();

    public static UnderstudyData get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(FACTORY, "understudy");
    }

    public CastMember member(UUID id, String name) {
        CastMember m = cast.computeIfAbsent(id, k -> new CastMember(k, name));
        m.name = name;
        return m;
    }

    public Optional<CastMember> byName(String name) {
        return cast.values().stream().filter(m -> m.name.equalsIgnoreCase(name)).findFirst();
    }

    public void addPlaybill(PlaybillEntry entry) {
        addPlaybill(entry, true);
    }

    /** @param countsAsPerformance false for entries (like a wrong Spotlight) that shouldn't bring the finale closer */
    public void addPlaybill(PlaybillEntry entry, boolean countsAsPerformance) {
        playbill.add(entry);
        if (countsAsPerformance) performancesSinceCurtain++;
        while (playbill.size() > MAX_PLAYBILL) playbill.remove(0);
        setDirty();
    }

    /**
     * For "forget me" and declining: removes the player from the Playbill. Entries where they were played lose
     * the quoted lines (those were their words); their name is replaced wherever it appears.
     */
    public void anonymise(CastMember member) {
        pendingPlaybill.remove(member.id);
        String name = member.name;
        for (int i = 0; i < playbill.size(); i++) {
            PlaybillEntry e = playbill.get(i);
            boolean played = e.castName().equalsIgnoreCase(name);
            boolean mentioned = played || e.witnesses().stream().anyMatch(w -> w.equalsIgnoreCase(name))
                    || e.exit().contains(name);
            if (!mentioned) continue;
            playbill.set(i, new PlaybillEntry(e.timeMillis(), played ? "someone" : e.castName(),
                    e.witnesses().stream().map(w -> w.equalsIgnoreCase(name) ? "someone" : w).toList(),
                    played ? List.of() : e.lines(), e.blocksPlaced(), e.exit().replace(name, "someone")));
        }
        setDirty();
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        ListTag castTags = new ListTag();
        for (CastMember m : cast.values()) castTags.add(m.save());
        tag.put("cast", castTags);
        ListTag bill = new ListTag();
        for (PlaybillEntry e : playbill) bill.add(e.save());
        tag.put("playbill", bill);
        tag.putString("intensity", intensity.id());
        tag.putBoolean("enabled", enabled);
        tag.putLong("lastPerformance", lastPerformanceMillis);
        tag.putLong("lastScene", lastSceneMillis);
        tag.putInt("sinceCurtain", performancesSinceCurtain);
        tag.putInt("curtains", curtains);
        ListTag pending = new ListTag();
        for (UUID id : pendingPlaybill) pending.add(net.minecraft.nbt.NbtUtils.createUUID(id));
        tag.put("pendingPlaybill", pending);
        return tag;
    }

    private static UnderstudyData load(CompoundTag tag, HolderLookup.Provider registries) {
        UnderstudyData data = new UnderstudyData();
        for (Tag t : tag.getList("cast", Tag.TAG_COMPOUND)) {
            CastMember m = CastMember.load((CompoundTag) t);
            data.cast.put(m.id, m);
        }
        for (Tag t : tag.getList("playbill", Tag.TAG_COMPOUND)) data.playbill.add(PlaybillEntry.load((CompoundTag) t));
        try {
            data.intensity = Intensity.parse(tag.getString("intensity"));
        } catch (IllegalArgumentException ignored) {
            data.intensity = Intensity.STANDARD;
        }
        data.enabled = !tag.contains("enabled") || tag.getBoolean("enabled");
        data.lastPerformanceMillis = tag.getLong("lastPerformance");
        data.lastSceneMillis = tag.getLong("lastScene");
        data.performancesSinceCurtain = tag.getInt("sinceCurtain");
        data.curtains = tag.getInt("curtains");
        for (Tag t : tag.getList("pendingPlaybill", Tag.TAG_INT_ARRAY)) data.pendingPlaybill.add(net.minecraft.nbt.NbtUtils.loadUUID(t));
        return data;
    }
}
