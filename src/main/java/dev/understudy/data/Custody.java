package dev.understudy.data;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.UUID;
import java.util.function.Predicate;

/**
 * Items the mod is moving between a player and a chest (or chest to chest). Minecraft saves player files, chunks and
 * this mod's data at different moments, so a crash in between could lose them. Every move is written here (and to
 * disk) before anything changes hands, kept until a few autosaves have passed, and checked after a restart: anything
 * found in neither place is given back. A duplicate is preferred over a loss.
 */
public final class Custody {
    /** Three default autosaves (every 5 minutes): the chunk and player files have both been written since. */
    public static final long KEEP_TICKS = 20L * 60 * 15;
    public static final long NO_POS = Long.MIN_VALUE;
    /** Bounded: a world that crashes repeatedly while nobody rejoins can't grow this forever. */
    public static final int MAX_RECORDS = 512;

    public static final class Record {
        public final UUID owner;
        public final String kind;
        public final String dim;
        /** Where the items go: a chest position, or {@link #NO_POS} when they go to the player. */
        public final long dest;
        /** Where they came from when that's a chest (a chest moving), else {@link #NO_POS}. */
        public final long source;
        /** Each item as saved by ItemStack.save, so this class needs no registries. */
        public final List<Tag> items;
        public final long created;
        /** Loaded from disk: written before the last stop or crash and never settled. Not saved. */
        public transient boolean restored;

        public Record(UUID owner, String kind, String dim, long dest, long source, List<Tag> items, long created) {
            this.owner = owner;
            this.kind = kind;
            this.dim = dim;
            this.dest = dest;
            this.source = source;
            this.items = List.copyOf(items);
            this.created = created;
        }

        CompoundTag save() {
            CompoundTag t = new CompoundTag();
            dev.understudy.data.Nbt.putUuid(t, "owner", owner);
            t.putString("kind", kind);
            t.putString("dim", dim);
            t.putLong("dest", dest);
            t.putLong("source", source);
            t.putLong("created", created);
            ListTag list = new ListTag();
            list.addAll(items);
            t.put("items", list);
            return t;
        }

        static Record load(CompoundTag t) {
            List<Tag> items = new ArrayList<>();
            for (Tag i : t.getListOrEmpty("items")) items.add(i);
            Record r = new Record(dev.understudy.data.Nbt.uuid(t, "owner"), t.getStringOr("kind", ""), t.getStringOr("dim", ""), t.getLongOr("dest", 0L),
                    t.getLongOr("source", 0L), items, t.getLongOr("created", 0L));
            r.restored = true;
            return r;
        }
    }

    private final List<Record> records = new ArrayList<>();

    public Record open(UUID owner, String kind, String dim, long dest, long source, List<Tag> items, long now) {
        Record r = new Record(owner, kind, dim, dest, source, items, now);
        records.add(r);
        while (records.size() > MAX_RECORDS) records.remove(0);
        return r;
    }

    /** Records from this run that every save has caught up with. Restored ones wait for their owner. */
    public boolean expire(long now) {
        return records.removeIf(r -> !r.restored && (now - r.created >= KEEP_TICKS || now < r.created));
    }

    /** A clean stop saves players and chunks together: this run's records are no longer needed. */
    public void settleRun() {
        records.removeIf(r -> !r.restored);
    }

    public List<Record> restoredFor(UUID owner) {
        List<Record> out = new ArrayList<>();
        for (Record r : records) if (r.restored && r.owner.equals(owner)) out.add(r);
        return out;
    }

    public void remove(Record r) {
        records.remove(r);
    }

    public void forget(UUID owner) {
        records.removeIf(r -> r.owner.equals(owner));
    }

    public int size() {
        return records.size();
    }

    /**
     * The items of a restored record that are nowhere to be found, and so must be given back. {@code found} answers
     * "is this item still in one of the places it could be (any chest of theirs, or their inventory)", and should use
     * each match once.
     */
    public static <T> List<T> missing(List<T> items, Predicate<T> found) {
        List<T> out = new ArrayList<>();
        for (T item : items) if (!found.test(item)) out.add(item);
        return out;
    }

    public ListTag save() {
        ListTag list = new ListTag();
        for (Record r : records) list.add(r.save());
        return list;
    }

    public static Custody load(ListTag list) {
        Custody c = new Custody();
        for (Tag t : list) c.records.add(Record.load((CompoundTag) t));
        return c;
    }

    public Iterator<Record> iterator() {
        return records.iterator();
    }
}
