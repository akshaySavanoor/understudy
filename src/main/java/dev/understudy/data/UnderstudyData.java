package dev.understudy.data;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import com.mojang.serialization.Codec;
import net.minecraft.resources.Identifier;
import net.minecraft.util.datafix.DataFixTypes;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;
import net.minecraft.world.level.storage.LevelResource;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Per-world state, saved as data/understudy/understudy.dat inside the world folder. Worlds from the 1.21.1 builds kept
 * it in data/understudy.dat; that file is read once if the new one doesn't exist yet, and left in place.
 */
public class UnderstudyData extends SavedData {
    private static final int MAX_PLAYBILL = 100;
    private static final int MAX_USED_LURES = 500;
    private static final Codec<UnderstudyData> CODEC = CompoundTag.CODEC.xmap(UnderstudyData::load, d -> d.save(new CompoundTag()));
    // Command storage's data fixer leaves the contents alone, which is what arbitrary mod data needs.
    private static final SavedDataType<UnderstudyData> TYPE = new SavedDataType<>(
            Identifier.fromNamespaceAndPath("understudy", "understudy"), UnderstudyData::new, CODEC,
            DataFixTypes.SAVED_DATA_COMMAND_STORAGE);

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
            dev.understudy.data.Nbt.putUuid(t, "id", id);
            t.putString("mode", gameMode);
            t.putString("dim", dimension);
            t.putDouble("x", x);
            t.putDouble("y", y);
            t.putDouble("z", z);
            return t;
        }

        static Recast load(CompoundTag t) {
            return new Recast(t.getStringOr("mode", ""), t.getStringOr("dim", ""), t.getDoubleOr("x", 0d), t.getDoubleOr("y", 0d), t.getDoubleOr("z", 0d));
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
        java.nio.file.Path file = newFile(server);
        try {
            java.nio.file.Files.createDirectories(file.getParent());
            java.nio.file.Path tmp = file.resolveSibling("understudy.dat.tmp");
            CompoundTag root = new CompoundTag();
            root.put("data", save(new CompoundTag()));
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
        var storage = server.getDataStorage();
        UnderstudyData data = storage.get(TYPE);
        if (data != null) return data;
        data = readLegacy(server);
        if (data == null) return storage.computeIfAbsent(TYPE);
        storage.set(TYPE, data);
        return data;
    }

    private static java.nio.file.Path newFile(MinecraftServer server) {
        return TYPE.id().withSuffix(".dat").resolveAgainst(server.getWorldPath(LevelResource.DATA));
    }

    /** The 1.21.1 file, data/understudy.dat, if this world has one and nothing newer. */
    private static UnderstudyData readLegacy(MinecraftServer server) {
        java.nio.file.Path old = server.getWorldPath(LevelResource.DATA).resolve("understudy.dat");
        if (!java.nio.file.Files.exists(old) || java.nio.file.Files.exists(newFile(server))) return null;
        try {
            CompoundTag root = net.minecraft.nbt.NbtIo.readCompressed(old, net.minecraft.nbt.NbtAccounter.unlimitedHeap());
            UnderstudyData data = load(root.getCompoundOrEmpty("data"));
            dev.understudy.UnderstudyMod.LOG.info("Understudy: carried this world's data over from {}", old);
            return data;
        } catch (java.io.IOException | RuntimeException e) {
            dev.understudy.UnderstudyMod.LOG.error("Understudy: could not read the old {}", old, e);
            return null;
        }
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

    public CompoundTag save(CompoundTag tag) {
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
        for (UUID id : pendingPlaybill) pending.add(dev.understudy.data.Nbt.uuidTag(id));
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
        if (nextRole != null) dev.understudy.data.Nbt.putUuid(tag, "nextRole", nextRole);
        tag.putLong("lastBedScareNight", lastBedScareNight);
        tag.putLong("lastTitledNight", lastTitledNight);
        return tag;
    }

    private static UnderstudyData load(CompoundTag tag) {
        UnderstudyData data = new UnderstudyData();
        for (Tag t : tag.getListOrEmpty("cast")) {
            CastMember m = CastMember.load((CompoundTag) t);
            data.cast.put(m.id, m);
        }
        for (Tag t : tag.getListOrEmpty("playbill")) data.playbill.add(PlaybillEntry.load((CompoundTag) t));
        try {
            data.intensity = Intensity.parse(tag.getStringOr("intensity", ""));
        } catch (IllegalArgumentException ignored) {
            data.intensity = Intensity.STANDARD;
        }
        data.enabled = !tag.contains("enabled") || tag.getBooleanOr("enabled", false);
        data.lastPerformanceMillis = tag.getLongOr("lastPerformance", 0L);
        data.lastSceneMillis = tag.getLongOr("lastScene", 0L);
        for (Tag t : tag.getListOrEmpty("pendingPlaybill")) data.pendingPlaybill.add(dev.understudy.data.Nbt.uuid(t));
        try {
            data.danger = tag.contains("danger") ? Danger.parse(tag.getStringOr("danger", "")) : Danger.HURTS;
        } catch (IllegalArgumentException ignored) {
            data.danger = Danger.HURTS;
        }
        data.season = Season.load(tag.getCompoundOrEmpty("season"));
        data.dues = dev.understudy.dues.DuesData.load(tag.getCompoundOrEmpty("dues"));
        data.bases = Bases.load(tag.getCompoundOrEmpty("bases"));
        data.custody = Custody.load(tag.getListOrEmpty("custody"));
        for (Tag t : tag.getListOrEmpty("usedLures")) data.usedLures.add(dev.understudy.data.Nbt.string(t));
        for (Tag t : tag.getListOrEmpty("recast")) {
            CompoundTag ct = (CompoundTag) t;
            data.recast.put(dev.understudy.data.Nbt.uuid(ct, "id"), Recast.load(ct));
        }
        data.fairPlay = !tag.contains("fairPlay") || tag.getBooleanOr("fairPlay", false);
        if (dev.understudy.data.Nbt.hasUuid(tag, "nextRole")) data.nextRole = dev.understudy.data.Nbt.uuid(tag, "nextRole");
        if (tag.contains("lastBedScareNight")) data.lastBedScareNight = tag.getLongOr("lastBedScareNight", 0L);
        data.lastTitledNight = tag.contains("lastTitledNight") ? tag.getLongOr("lastTitledNight", 0L) : Long.MIN_VALUE;
        return data;
    }
}
