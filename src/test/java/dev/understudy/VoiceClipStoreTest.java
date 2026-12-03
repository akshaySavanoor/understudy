package dev.understudy;

import dev.understudy.voice.VoiceClipStore;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.DataOutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class VoiceClipStoreTest {
    private static void speak(VoiceClipStore store, UUID who, int frames) {
        for (int i = 0; i < frames; i++) store.onFrame(who, new byte[]{1, 2, 3, (byte) i});
    }

    @Test
    void pauseClosesAClip_andShortBurstsAreDropped() throws Exception {
        VoiceClipStore store = new VoiceClipStore();
        UUID a = UUID.randomUUID();
        speak(store, a, 10);                 // 0.2 s: too short
        Thread.sleep(450);
        store.sweep();
        assertEquals(0, store.clipCount(a));
        speak(store, a, 60);                 // 1.2 s
        Thread.sleep(450);
        store.sweep();
        assertEquals(1, store.clipCount(a));
        List<byte[]> clip = store.randomClip(a);
        assertNotNull(clip);
        assertEquals(60, clip.size());
    }

    @Test
    void saveAndLoadRoundTrip(@TempDir Path dir) throws Exception {
        VoiceClipStore store = new VoiceClipStore();
        UUID a = UUID.randomUUID();
        speak(store, a, 40);
        Thread.sleep(450);
        store.sweep();
        store.save(dir);
        assertTrue(Files.exists(dir.resolve(a + ".clips")));
        assertFalse(Files.exists(dir.resolve(a + ".clips.tmp")));

        VoiceClipStore loaded = new VoiceClipStore();
        loaded.load(dir);
        assertEquals(1, loaded.clipCount(a));
        assertEquals(40, loaded.randomClip(a).size());
    }

    @Test
    void damagedFilesAreSkipped_othersStillLoad(@TempDir Path dir) throws Exception {
        VoiceClipStore store = new VoiceClipStore();
        UUID good = UUID.randomUUID();
        speak(store, good, 40);
        Thread.sleep(450);
        store.sweep();
        store.save(dir);

        // truncated file (crash mid-write)
        UUID truncated = UUID.randomUUID();
        Files.write(dir.resolve(truncated + ".clips"), new byte[]{0, 0, 0, 3, 0, 0});
        // negative count (corruption)
        UUID negative = UUID.randomUUID();
        try (DataOutputStream out = new DataOutputStream(Files.newOutputStream(dir.resolve(negative + ".clips")))) {
            out.writeInt(1);
            out.writeInt(-5);
        }

        VoiceClipStore loaded = assertDoesNotThrow(() -> {
            VoiceClipStore s = new VoiceClipStore();
            s.load(dir);
            return s;
        });
        assertEquals(1, loaded.clipCount(good));
        assertEquals(0, loaded.clipCount(truncated));
        assertEquals(0, loaded.clipCount(negative));
    }

    @Test
    void forgetDeletesTheFile(@TempDir Path dir) throws Exception {
        VoiceClipStore store = new VoiceClipStore();
        UUID a = UUID.randomUUID();
        speak(store, a, 40);
        Thread.sleep(450);
        store.sweep();
        store.save(dir);
        store.forget(a, dir);
        assertEquals(0, store.clipCount(a));
        assertFalse(Files.exists(dir.resolve(a + ".clips")));
    }
}
