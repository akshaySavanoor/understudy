package dev.understudy.director;

import dev.understudy.UnderstudyMod;
import dev.understudy.data.Custody;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Crash-safe item moves. Call {@link #before} after the destination exists and before any item changes hands: the
 * move is recorded and written to disk first. After a restart, {@link #reconcile} gives back anything that ended up
 * in neither place.
 */
public final class Safekeeping {
    private Safekeeping() {}

    /** Records the move and writes it to disk now. Does nothing (and returns null) when there is nothing to move. */
    @Nullable
    public static Custody.Record before(Director d, UUID owner, String kind, ServerLevel level, long dest, long source,
                                        List<ItemStack> items) {
        List<Tag> saved = new ArrayList<>();
        for (ItemStack s : items) if (!s.isEmpty()) saved.add(dev.understudy.Mc.save(s, level.registryAccess()));
        if (saved.isEmpty()) return null;
        Custody.Record r = d.data().custody.open(owner, kind, level.dimension().identifier().toString(), dest, source,
                saved, d.server().overworld().getGameTime());
        d.data().writeNow(d.server());
        return r;
    }

    /** Every few seconds: drops this run's records once the autosaves have caught up with them. */
    static void tick(Director d) {
        if (d.data().custody.expire(d.server().overworld().getGameTime())) d.data().setDirty();
    }

    /**
     * For records left by a crash: checks every chest of theirs the records name (plus their current lost-property
     * chest) and their inventory, and gives back each item that is in none of them.
     */
    static void reconcile(Director d, ServerPlayer p, @Nullable GlobalPos currentChest) {
        Custody custody = d.data().custody;
        List<Custody.Record> records = custody.restoredFor(p.getUUID());
        if (records.isEmpty()) return;
        var registries = p.level().registryAccess();

        // Everything that could still hold their items, as copies we can use up while matching.
        Set<GlobalPos> places = new LinkedHashSet<>();
        for (Custody.Record r : records) {
            ResourceKey<net.minecraft.world.level.Level> dim =
                    ResourceKey.create(Registries.DIMENSION, Identifier.parse(r.dim));
            if (r.dest != Custody.NO_POS) places.add(GlobalPos.of(dim, BlockPos.of(r.dest)));
            if (r.source != Custody.NO_POS) places.add(GlobalPos.of(dim, BlockPos.of(r.source)));
        }
        if (currentChest != null) places.add(currentChest);
        List<ItemStack> pool = new ArrayList<>();
        for (GlobalPos at : places) {
            ServerLevel level = d.server().getLevel(at.dimension());
            if (level == null || !level.getWorldBorder().isWithinBounds(at.pos())) continue;
            level.getChunk(at.pos()); // one chunk, once, after a crash
            if (level.getBlockEntity(at.pos()) instanceof Container c) {
                for (int i = 0; i < c.getContainerSize(); i++) if (!c.getItem(i).isEmpty()) pool.add(c.getItem(i).copy());
            }
        }
        for (int i = 0; i < p.getInventory().getContainerSize(); i++) {
            if (!p.getInventory().getItem(i).isEmpty()) pool.add(p.getInventory().getItem(i).copy());
        }

        List<ItemStack> wanted = new ArrayList<>();
        for (Custody.Record r : records) {
            for (Tag t : r.items) dev.understudy.Mc.parse(registries, t).ifPresent(wanted::add);
        }
        List<ItemStack> missing = Custody.missing(wanted, item -> take(pool, item));
        for (ItemStack s : missing) {
            if (!p.getInventory().add(s)) p.drop(s, false);
        }
        records.forEach(custody::remove);
        d.data().setDirty();
        if (!missing.isEmpty()) {
            p.sendSystemMessage(Component.literal("The theatre gave back " + missing.size()
                    + " thing(s) it was holding for you when the server went down."));
            UnderstudyMod.LOG.info("Understudy: returned {} item stack(s) to {} after an unfinished move",
                    missing.size(), p.getGameProfile().name());
        }
    }

    /** Uses up a matching stack in the pool (same item, same components, at least as many). */
    private static boolean take(List<ItemStack> pool, ItemStack item) {
        for (ItemStack s : pool) {
            if (ItemStack.isSameItemSameComponents(s, item) && s.getCount() >= item.getCount()) {
                s.shrink(item.getCount());
                return true;
            }
        }
        return false;
    }
}
