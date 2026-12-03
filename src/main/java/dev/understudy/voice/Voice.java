package dev.understudy.voice;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Entry point for everything voice. Has no Simple Voice Chat imports, so the mod runs fine without it:
 * {@link #available()} is simply false and every call is a no-op.
 */
public final class Voice {
    public static final VoiceClipStore CLIPS = new VoiceClipStore();
    private static final Set<UUID> CONSENTING = ConcurrentHashMap.newKeySet();
    private static volatile VoiceOutput output = VoiceOutput.NONE;
    /** Mirrors the /understudy enabled kill switch, for the voice thread. */
    private static volatile boolean enabled = true;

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

    public static void setEnabled(boolean on) {
        enabled = on;
    }

    public static boolean canRecord(UUID player) {
        return enabled && CONSENTING.contains(player);
    }

    public static void clearConsent() {
        CONSENTING.clear();
    }

    public static boolean hasClips(UUID player) {
        return available() && CLIPS.clipCount(player) > 0;
    }

    /** @return true if a clip was played */
    public static boolean playFromEntity(UUID speaker, Entity source, @Nullable UUID onlyListener) {
        List<byte[]> clip = available() ? CLIPS.randomClip(speaker) : null;
        if (clip == null) return false;
        output.playFromEntity(clip, source, onlyListener);
        return true;
    }

    /** @return true if a clip was played */
    public static boolean playAt(UUID speaker, ServerLevel level, Vec3 pos, @Nullable UUID onlyListener) {
        List<byte[]> clip = available() ? CLIPS.randomClip(speaker) : null;
        if (clip == null) return false;
        output.playAt(clip, level, pos, onlyListener);
        return true;
    }
}
