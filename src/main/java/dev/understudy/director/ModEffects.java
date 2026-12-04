package dev.understudy.director;

import net.minecraft.core.Holder;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Status effects the mod gives (poison and hunger from Dues; blindness, slowness and darkness from the Unmasking), so
 * they can be taken back when danger is switched to off. An effect lasting longer than the mod's (a real cave spider's
 * poison, a potion) is left alone.
 */
public final class ModEffects {
    private static final Map<UUID, Map<Holder<MobEffect>, Long>> given = new HashMap<>();

    private ModEffects() {}

    public static void give(ServerPlayer p, MobEffectInstance effect) {
        p.addEffect(effect);
        long ends = p.serverLevel().getGameTime() + effect.getDuration();
        given.computeIfAbsent(p.getUUID(), k -> new HashMap<>()).merge(effect.getEffect(), ends, Math::max);
    }

    /** Removes every mod-given effect still running on anyone online. Returns how many were removed. */
    public static int clear(MinecraftServer server) {
        int removed = 0;
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            Map<Holder<MobEffect>, Long> mine = given.get(p.getUUID());
            if (mine == null) continue;
            long now = p.serverLevel().getGameTime();
            for (Map.Entry<Holder<MobEffect>, Long> e : mine.entrySet()) {
                MobEffectInstance running = p.getEffect(e.getKey());
                if (running != null && ownedByMod(running.getDuration(), e.getValue() - now)) {
                    p.removeEffect(e.getKey());
                    removed++;
                }
            }
        }
        given.clear();
        return removed;
    }

    /** Ours if it ends no later than the mod's effect would (a tick of slack). */
    static boolean ownedByMod(int remaining, long modRemaining) {
        return modRemaining >= 0 && remaining <= modRemaining + 1;
    }

    public static void reset() {
        given.clear();
    }
}
