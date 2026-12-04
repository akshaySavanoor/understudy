package dev.understudy.director;

import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundBlockUpdatePacket;
import net.minecraft.network.protocol.game.ClientboundSectionBlocksUpdatePacket;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Every block that exists on one player's screen only (evidence, fake ore, torches that went out).
 * <p>
 * The client can lose a fake block whenever the server sends it the real one: a break prediction being acknowledged,
 * a neighbour update, or a client mod that asks for the truth. Every outgoing block update passes through
 * {@link #afterSend}: if it carries the real state for a registered position, the fake one is sent right after it.
 * If the world itself changed there (someone built in that spot), the illusion is dropped and the truth wins.
 */
public final class Illusions {
    private record Entry(ResourceKey<Level> dimension, BlockState fake, BlockState real) {}

    private final Map<UUID, Map<BlockPos, Entry>> byViewer = new ConcurrentHashMap<>();

    /** Shows {@code fake} at {@code pos} to the viewer only, and keeps it there until dispelled. */
    void show(ServerPlayer viewer, BlockPos pos, BlockState fake) {
        BlockPos at = pos.immutable();
        BlockState real = viewer.level().getBlockState(at);
        byViewer.computeIfAbsent(viewer.getUUID(), k -> new ConcurrentHashMap<>())
                .put(at, new Entry(viewer.level().dimension(), fake, real));
        viewer.connection.send(new ClientboundBlockUpdatePacket(at, fake));
    }

    /** Ends one illusion and shows the viewer the real block (if they're online and in that dimension). */
    void dispel(UUID viewerId, @Nullable ServerPlayer viewer, BlockPos pos) {
        Map<BlockPos, Entry> mine = byViewer.get(viewerId);
        Entry e = mine == null ? null : mine.remove(pos);
        if (e != null && viewer != null && viewer.level().dimension() == e.dimension()) {
            Stagecraft.resend(viewer, viewer.level(), pos);
        }
    }

    boolean has(UUID viewerId, BlockPos pos) {
        Map<BlockPos, Entry> mine = byViewer.get(viewerId);
        return mine != null && mine.containsKey(pos);
    }

    /** Logout, death, changing dimension: their illusions are over (and shown as the truth if they're still here). */
    void clear(UUID viewerId, @Nullable ServerPlayer viewer) {
        Map<BlockPos, Entry> mine = byViewer.remove(viewerId);
        if (mine == null || viewer == null) return;
        for (Map.Entry<BlockPos, Entry> e : mine.entrySet()) {
            if (viewer.level().dimension() == e.getValue().dimension()) Stagecraft.resend(viewer, viewer.level(), e.getKey());
        }
    }

    void clearAll() {
        byViewer.clear();
    }

    int count(UUID viewerId) {
        Map<BlockPos, Entry> mine = byViewer.get(viewerId);
        return mine == null ? 0 : mine.size();
    }

    /** Called for every packet sent to {@code player}. */
    public void afterSend(ServerPlayer player, Packet<?> packet) {
        Map<BlockPos, Entry> mine = byViewer.get(player.getUUID());
        if (mine == null || mine.isEmpty()) return;
        if (packet instanceof ClientboundBlockUpdatePacket p) {
            reapply(player, mine, p.getPos(), p.getBlockState());
        } else if (packet instanceof ClientboundSectionBlocksUpdatePacket p) {
            List<BlockPos> hits = new ArrayList<>();
            List<BlockState> states = new ArrayList<>();
            p.runUpdates((pos, state) -> {
                if (mine.containsKey(pos)) {
                    hits.add(pos.immutable());
                    states.add(state);
                }
            });
            for (int i = 0; i < hits.size(); i++) reapply(player, mine, hits.get(i), states.get(i));
        }
    }

    private void reapply(ServerPlayer player, Map<BlockPos, Entry> mine, BlockPos pos, BlockState sent) {
        Entry e = mine.get(pos);
        if (e == null || sent == e.fake() || player.level().dimension() != e.dimension()) return;
        if (sent != e.real()) {
            // The world really changed here: the illusion is over.
            mine.remove(pos);
            return;
        }
        player.connection.send(new ClientboundBlockUpdatePacket(pos, e.fake()));
    }
}
