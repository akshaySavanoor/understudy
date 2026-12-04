package dev.understudy.voice;

import dev.understudy.speech.LineRole;
import dev.understudy.speech.Presence;
import dev.understudy.speech.RoleRules;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Entry point for everything voice. Has no Simple Voice Chat imports, so the mod runs fine without it:
 * {@link #available()} is simply false and every call is a no-op.
 */
public final class Voice {
    public static final VoiceClipStore CLIPS = new VoiceClipStore();
    /** How far a replayed clip carries (also the audio channel distance). */
    public static final double PLAY_DISTANCE = 32;
    private static final Set<UUID> CONSENTING = ConcurrentHashMap.newKeySet();
    /** Members who chose "/understudy consent voice self": their clips are only ever played to themselves. */
    private static final Set<UUID> SELF_ONLY = ConcurrentHashMap.newKeySet();
    /** When each player last sent a voiced frame (any player, timestamps only: no audio of non-consenting players). */
    private static final Map<UUID, Long> LAST_VOICED = new ConcurrentHashMap<>();
    private static volatile VoiceOutput output = VoiceOutput.NONE;
    /** Mirrors the /understudy enabled kill switch, for the voice thread. */
    private static volatile boolean enabled = true;
    /** Published by the server thread every few ticks, read by the voice thread when a clip starts. */
    private static volatile Map<UUID, Presence> presence = Map.of();
    private static volatile int corruption;

    static {
        CLIPS.setContextSource((speaker, now) -> RoleRules.clipStart(speaker, now, presence, LAST_VOICED));
    }

    private Voice() {}

    public static void setOutput(VoiceOutput out) {
        output = out == null ? VoiceOutput.NONE : out;
    }

    public static boolean available() {
        return output.available();
    }

    /** Kept in sync by the Director on the server thread; read by the voice thread. */
    public static void setConsent(UUID player, boolean consent) {
        if (consent) CONSENTING.add(player); else CONSENTING.remove(player);
    }

    public static void setSelfOnly(UUID player, boolean selfOnly) {
        if (selfOnly) SELF_ONLY.add(player); else SELF_ONLY.remove(player);
    }

    public static void setEnabled(boolean on) {
        enabled = on;
    }

    public static boolean canRecord(UUID player) {
        return enabled && CONSENTING.contains(player);
    }

    public static void clearConsent() {
        CONSENTING.clear();
        SELF_ONLY.clear();
        LAST_VOICED.clear();
        presence = Map.of();
    }

    /** Server thread: who is where, hurt, near hostiles. An immutable map, safe to read from any thread. */
    public static void publishPresence(Map<UUID, Presence> snapshot) {
        presence = Map.copyOf(snapshot);
        LAST_VOICED.keySet().retainAll(snapshot.keySet());
    }

    /** Server thread: story stage 0-3, how wrong replays sound. */
    public static void setCorruption(int stage) {
        corruption = Math.max(0, Math.min(3, stage));
    }

    /**
     * Voice thread: one public proximity microphone frame (groups and whispers are filtered out before this).
     * Notes that the player is talking (for ANSWER roles), and records it if they allowed voice.
     */
    public static void onMicrophone(UUID player, byte[] opus) {
        if (VoiceClipStore.voiced(opus)) LAST_VOICED.put(player, System.currentTimeMillis());
        if (canRecord(player)) CLIPS.onFrame(player, opus);
    }

    public static boolean hasClips(UUID player) {
        return available() && CLIPS.clipCount(player) > 0;
    }

    /** Plays one of {@code speaker}'s clips as if {@code source} were speaking. */
    public static boolean playFromEntity(UUID speaker, Entity source, @Nullable UUID onlyListener) {
        return playFromEntity(speaker, source, onlyListener, LineRole.GENERAL);
    }

    /** Plays one of {@code speaker}'s clips from a point in the world. */
    public static boolean playAt(UUID speaker, ServerLevel level, Vec3 pos, @Nullable UUID onlyListener) {
        return playAt(speaker, level, pos, onlyListener, LineRole.GENERAL);
    }

    /**
     * Plays a clip the listeners haven't had replayed, preferring {@code role} (see
     * {@link dev.understudy.speech.ReplayPicker}).
     * @return true if a clip was played; false if voice is off or there is nothing new to play (silence beats a repeat)
     */
    public static boolean playFromEntity(UUID speaker, Entity source, @Nullable UUID onlyListener, LineRole role) {
        if (!available() || !(source.level() instanceof ServerLevel level)) return false;
        Audience a = audience(speaker, level, source.position(), onlyListener);
        List<byte[]> clip = a == null ? null : CLIPS.pick(speaker, a.ids(), role, ThreadLocalRandom.current());
        if (clip == null) return false;
        output.playFromEntity(clip, source, a.only(), corruption);
        return true;
    }

    /** As {@link #playFromEntity(UUID, Entity, UUID, LineRole)}, from a point in the world. */
    public static boolean playAt(UUID speaker, ServerLevel level, Vec3 pos, @Nullable UUID onlyListener, LineRole role) {
        if (!available()) return false;
        Audience a = audience(speaker, level, pos, onlyListener);
        List<byte[]> clip = a == null ? null : CLIPS.pick(speaker, a.ids(), role, ThreadLocalRandom.current());
        if (clip == null) return false;
        output.playAt(clip, level, pos, a.only(), corruption);
        return true;
    }

    private record Audience(List<UUID> ids, @Nullable UUID only) {}

    /** Who will hear a replay at {@code pos}, or null if nobody may. */
    @Nullable
    private static Audience audience(UUID speaker, ServerLevel level, Vec3 pos, @Nullable UUID onlyListener) {
        if (SELF_ONLY.contains(speaker)) {
            if (onlyListener != null && !onlyListener.equals(speaker)) return null;
            ServerPlayer self = level.getServer().getPlayerList().getPlayer(speaker);
            if (self == null || (onlyListener == null && (self.level() != level || self.position().distanceTo(pos) > PLAY_DISTANCE))) {
                return null;
            }
            return new Audience(List.of(speaker), speaker);
        }
        if (onlyListener != null) {
            return level.getServer().getPlayerList().getPlayer(onlyListener) == null ? null
                    : new Audience(List.of(onlyListener), onlyListener);
        }
        List<UUID> ids = new ArrayList<>();
        for (ServerPlayer p : level.players()) {
            if (p.position().distanceTo(pos) <= PLAY_DISTANCE) ids.add(p.getUUID());
        }
        return ids.isEmpty() ? null : new Audience(ids, null);
    }
}
