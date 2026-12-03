package dev.understudy.voice.svc;

import de.maxhenkel.voicechat.api.VoicechatConnection;
import de.maxhenkel.voicechat.api.VoicechatPlugin;
import de.maxhenkel.voicechat.api.VoicechatServerApi;
import de.maxhenkel.voicechat.api.audiochannel.AudioChannel;
import de.maxhenkel.voicechat.api.audiochannel.EntityAudioChannel;
import de.maxhenkel.voicechat.api.audiochannel.LocationalAudioChannel;
import de.maxhenkel.voicechat.api.events.EventRegistration;
import de.maxhenkel.voicechat.api.events.MicrophonePacketEvent;
import de.maxhenkel.voicechat.api.events.VoicechatServerStartedEvent;
import de.maxhenkel.voicechat.api.events.VoicechatServerStoppedEvent;
import de.maxhenkel.voicechat.api.packets.MicrophonePacket;
import dev.understudy.UnderstudyMod;
import dev.understudy.voice.Voice;
import dev.understudy.voice.VoiceOutput;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Simple Voice Chat plugin. Only loaded when Simple Voice Chat is installed (fabric.mod.json "voicechat" entrypoint).
 * Records consenting players' public proximity speech (never groups, never whispers) and plays clips back.
 */
public class UnderstudyVoicePlugin implements VoicechatPlugin {
    public static final String CATEGORY = "understudy";
    private static final float DISTANCE = 32F;

    private final ScheduledExecutorService player = Executors.newSingleThreadScheduledExecutor(r -> {
        Thread t = new Thread(r, "Understudy voice");
        t.setDaemon(true);
        return t;
    });

    @Override
    public String getPluginId() {
        return UnderstudyMod.MOD_ID;
    }

    @Override
    public void registerEvents(EventRegistration registration) {
        registration.registerEvent(VoicechatServerStartedEvent.class, this::onStarted);
        registration.registerEvent(VoicechatServerStoppedEvent.class, e -> Voice.setOutput(null));
        registration.registerEvent(MicrophonePacketEvent.class, this::onMicrophone);
    }

    private void onStarted(VoicechatServerStartedEvent event) {
        VoicechatServerApi api = event.getVoicechat();
        api.registerVolumeCategory(api.volumeCategoryBuilder()
                .setId(CATEGORY)
                .setName("Understudy")
                .setDescription("Voices played by the Understudy horror mod")
                .build());
        Voice.setOutput(new Output(api));
        UnderstudyMod.LOG.info("Simple Voice Chat found: Understudy voice clips enabled.");
    }

    private void onMicrophone(MicrophonePacketEvent event) {
        VoicechatConnection sender = event.getSenderConnection();
        if (sender == null || sender.isInGroup()) return;           // group calls are private
        MicrophonePacket packet = event.getPacket();
        if (packet.isWhispering()) return;                            // whispers are private
        UUID id = sender.getPlayer().getUuid();
        if (!Voice.canRecord(id)) return;                             // only players who allowed voice
        Voice.CLIPS.onFrame(id, packet.getOpusEncodedData());
    }

    private final class Output implements VoiceOutput {
        private final VoicechatServerApi api;

        Output(VoicechatServerApi api) {
            this.api = api;
        }

        @Override
        public boolean available() {
            return true;
        }

        @Override
        public void playFromEntity(List<byte[]> clip, Entity source, @Nullable UUID onlyListener) {
            EntityAudioChannel channel = api.createEntityAudioChannel(UUID.randomUUID(), api.fromEntity(source));
            if (channel == null) return;
            channel.setDistance(DISTANCE);
            stream(channel, clip, onlyListener);
        }

        @Override
        public void playAt(List<byte[]> clip, ServerLevel level, Vec3 pos, @Nullable UUID onlyListener) {
            LocationalAudioChannel channel = api.createLocationalAudioChannel(UUID.randomUUID(),
                    api.fromServerLevel(level), api.createPosition(pos.x, pos.y, pos.z));
            if (channel == null) return;
            channel.setDistance(DISTANCE);
            stream(channel, clip, onlyListener);
        }

        /** Sends one 20 ms Opus frame at a time, like a real speaker would. */
        private void stream(AudioChannel channel, List<byte[]> clip, @Nullable UUID onlyListener) {
            channel.setCategory(CATEGORY);
            if (onlyListener != null) channel.setFilter(p -> onlyListener.equals(p.getUuid()));
            AtomicInteger index = new AtomicInteger();
            AtomicReference<ScheduledFuture<?>> task = new AtomicReference<>();
            task.set(player.scheduleAtFixedRate(() -> {
                int i = index.getAndIncrement();
                if (i < clip.size() && !channel.isClosed()) {
                    channel.send(clip.get(i));
                    return;
                }
                channel.flush();
                ScheduledFuture<?> f = task.get();
                if (f != null) f.cancel(false);
            }, 20, 20, TimeUnit.MILLISECONDS));
        }
    }
}
