package dev.understudy.voice;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/** Where voice clips get played. Backed by Simple Voice Chat when it's installed, otherwise does nothing. */
public interface VoiceOutput {
    VoiceOutput NONE = new VoiceOutput() {
        @Override public boolean available() { return false; }
        @Override public void playFromEntity(List<byte[]> clip, Entity source, @Nullable java.util.UUID onlyListener, int corruption) {}
        @Override public void playAt(List<byte[]> clip, ServerLevel level, Vec3 pos, @Nullable java.util.UUID onlyListener, int corruption) {}
    };

    boolean available();

    /**
     * Plays a clip as if {@code source} were speaking. With {@code onlyListener}, nobody else hears it.
     * @param corruption story stage 0-3, see {@link VoiceDsp}
     */
    void playFromEntity(List<byte[]> clip, Entity source, @Nullable java.util.UUID onlyListener, int corruption);

    /** Plays a clip from a point in the world. */
    void playAt(List<byte[]> clip, ServerLevel level, Vec3 pos, @Nullable java.util.UUID onlyListener, int corruption);
}
