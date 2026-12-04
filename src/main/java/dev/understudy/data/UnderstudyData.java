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
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/** Per-world state, saved as data/understudy.dat inside the world folder. */
public class UnderstudyData extends SavedData {
    private static final int MAX_PLAYBILL = 100;
    private static final int MAX_USED_LURES = 500;
    private static final Factory<UnderstudyData> FACTORY =
            new Factory<>(UnderstudyData::new, UnderstudyData::load, null);

    public final Map<UUID, CastMember> cast = new HashMap<>();
    /** Where anyone has built (cast or not): traps and world tricks stay away. Never reset. */
    public dev.understudy.dues.DuesData dues = new dev.understudy.dues.DuesData();
    public Bases bases = new Bases();
    /** Items in transit between a player and a chest, until a crash can no longer lose them. */
    public Custody custody = new Custody();
    public final List<PlaybillEntry> playbill = new ArrayList<>();
    public Intensity intensity = Intensity.STANDARD;
    public boolean enabled = true;
    public long lastPerformanceMillis;
    public long lastSceneMillis;
    /** Cast members who were offline at an Unmasking and still need their copy of the Playbill. */
    public final Set<UUID> pendingPlaybill = new HashSet<>();
    public Danger danger = Danger.HURTS;
    public Season season = new Season();
    /** "target uuid:line" pairs already used as lures, so the same bait is never used twice on the same person. */
    public final Set<String> usedLures = new LinkedHashSet<>();
    /**
     * Players a 0.7 finale hunt left in spectator mode, and how to give them back. Only read from old saves:
     * each one is restored the next time they join, then dropped.
     */
    public final Map<UUID, Recast> recast = new HashMap<>();
    /** Send Xaero's minimap fair-play code on join (no entity radar, no cave mode), so the radar can't spot it. */
    public boolean fairPlay = true;
    /** Who the Understudy has announced it will play next ("Tonight it plays: Sam"), or null. */
    @org.jetbrains.annotations.Nullable public UUID nextRole;
    /** The last night number that got its title card. */
    public long lastBedScareNight = Long.MIN_VALUE;
    public long lastTitledNight = Long.MIN_VALUE;
    /** Not saved: the event log listens here. */
    public transient java.util.function.Consumer<PlaybillEntry> playbillListener;

    /** Where a 0.7 recast player goes back to, and in which game mode. */
    public record Recast(String gameMode, String dimension, double x, double y, double z) {
        CompoundTag save(UUID id) {
            CompoundTag t = new CompoundTag();
            t.putUUID("id", id);
            t.putString("mode", gameMode);
            t.putString("dim", dimension);
            t.putDouble("x", x);
            t.putDouble("y", y);
            t.putDouble("z", z);
            return t;
        }

        static Recast load(CompoundTag t) {
            return new Recast(t.getString("mode"), t.getString("dim"), t.getDouble("x"), t.getDouble("y"), t.getDouble("z"));
        }
    }

    public boolean lureUsed(UUID target, String line) {
        return usedLures.contains(target + ":" + line);
    }

    public void markLureUsed(UUID target, String line) {
        usedLures.add(target + ":" + line);
        while (usedLures.size() > MAX_USED_LURES) usedLures.remove(usedLures.iterator().next());
        setDirty();
    }

    /**
     * Writes understudy.dat now, before items change hands, so a crash can't leave the move unrecorded. Written to a
     * temporary file and swapped in, so a crash mid-write can't corrupt the old file either.
     */
    public void writeNow(MinecraftServer server) {
        java.nio.file.Path file = server.getWorldPath(net.minecraft.world.level.storage.LevelResource.ROOT)
                .resolve("data").resolve("understudy.dat");
        try {
            java.nio.file.Files.createDirectories(file.getParent());
            java.nio.file.Path tmp = file.resolveSibling("understudy.dat.tmp");
            CompoundTag root = new CompoundTag();
            root.put("data", save(new CompoundTag(), server.registryAccess()));
            net.minecraft.nbt.NbtUtils.addCurrentDataVersion(root);
            net.minecraft.nbt.NbtIo.writeCompressed(root, tmp);
            try {
                java.nio.file.Files.move(tmp, file, java.nio.file.StandardCopyOption.REPLACE_EXISTING,
                        java.nio.file.StandardCopyOption.ATOMIC_MOVE);
            } catch (java.nio.file.AtomicMoveNotSupportedException e) {
                java.nio.file.Files.move(tmp, file, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (java.io.IOException e) {
            dev.understudy.UnderstudyMod.LOG.error("Understudy: could not write custody record early", e);
        }
        setDirty();
    }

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
        playbill.add(entry);
        if (playbillListener != null) playbillListener.accept(entry);
        while (playbill.size() > MAX_PLAYBILL) playbill.remove(0);
        setDirty();
    }

    /**
     * For "forget me" and declining: removes the player from the Playbill. Entries where they were played lose
     * the quoted lines (those were their words); their name is replaced wherever it appears.
     */
    public void anonymise(CastMember member) {
        pendingPlaybill.remove(member.id);
        usedLures.removeIf(k -> k.startsWith(member.id + ":"));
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
        ListTag pending = new ListTag();
        for (UUID id : pendingPlaybill) pending.add(net.minecraft.nbt.NbtUtils.createUUID(id));
        tag.put("pendingPlaybill", pending);
        tag.putString("danger", danger.id());
        tag.put("season", season.save());
        tag.put("dues", dues.save());
        tag.put("bases", bases.save());
        tag.put("custody", custody.save());
        ListTag lures = new ListTag();
        for (String k : usedLures) lures.add(net.minecraft.nbt.StringTag.valueOf(k));
        tag.put("usedLures", lures);
        ListTag recastTags = new ListTag();
        recast.forEach((id, r) -> recastTags.add(r.save(id)));
        tag.put("recast", recastTags);
        tag.putBoolean("fairPlay", fairPlay);
        if (nextRole != null) tag.putUUID("nextRole", nextRole);
        tag.putLong("lastBedScareNight", lastBedScareNight);
        tag.putLong("lastTitledNight", lastTitledNight);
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
        for (Tag t : tag.getList("pendingPlaybill", Tag.TAG_INT_ARRAY)) data.pendingPlaybill.add(net.minecraft.nbt.NbtUtils.loadUUID(t));
        try {
            data.danger = tag.contains("danger") ? Danger.parse(tag.getString("danger")) : Danger.HURTS;
        } catch (IllegalArgumentException ignored) {
            data.danger = Danger.HURTS;
        }
        data.season = Season.load(tag.getCompound("season"));
        data.dues = dev.understudy.dues.DuesData.load(tag.getCompound("dues"));
        data.bases = Bases.load(tag.getCompound("bases"));
        data.custody = Custody.load(tag.getList("custody", Tag.TAG_COMPOUND));
        for (Tag t : tag.getList("usedLures", Tag.TAG_STRING)) data.usedLures.add(t.getAsString());
        for (Tag t : tag.getList("recast", Tag.TAG_COMPOUND)) {
            CompoundTag ct = (CompoundTag) t;
            data.recast.put(ct.getUUID("id"), Recast.load(ct));
        }
        data.fairPlay = !tag.contains("fairPlay") || tag.getBoolean("fairPlay");
        if (tag.hasUUID("nextRole")) data.nextRole = tag.getUUID("nextRole");
        if (tag.contains("lastBedScareNight")) data.lastBedScareNight = tag.getLong("lastBedScareNight");
        data.lastTitledNight = tag.contains("lastTitledNight") ? tag.getLong("lastTitledNight") : Long.MIN_VALUE;
        return data;
    }
}
