package dev.understudy;

import dev.understudy.speech.LineRole;
import dev.understudy.speech.RoleRules;
import dev.understudy.voice.VoiceClipStore;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.DataOutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class VoiceClipStoreTest {
    /** Voiced frames: real speech frames are tens of bytes; silence is only a few. */
    private static void speak(VoiceClipStore store, UUID who, int frames) {
        for (int i = 0; i < frames; i++) {
            byte[] frame = new byte[24];
            frame[0] = (byte) i;
            store.onFrame(who, frame);
        }
    }

    private static void mumble(VoiceClipStore store, UUID who, int frames) {
        for (int i = 0; i < frames; i++) store.onFrame(who, new byte[]{1, 2, 3, (byte) i});
    }

    private static void pause(VoiceClipStore store) throws InterruptedException {
        Thread.sleep(450);
        store.sweep();
    }

    @Test
    void qualityGate_dropsClipsWithTooFewVoicedFrames() throws Exception {
        VoiceClipStore store = new VoiceClipStore();
        UUID a = UUID.randomUUID();
        mumble(store, a, 60);                // long, but only silence-sized frames
        pause(store);
        assertEquals(0, store.clipCount(a));
        mumble(store, a, 40);
        speak(store, a, VoiceClipStore.MIN_VOICED - 1);
        pause(store);
        assertEquals(0, store.clipCount(a));
        mumble(store, a, 20);
        speak(store, a, VoiceClipStore.MIN_VOICED);
        pause(store);
        assertEquals(1, store.clipCount(a));
    }

    @Test
    void roleAndAudienceComeFromTheContextAtClipStart() throws Exception {
        VoiceClipStore store = new VoiceClipStore();
        UUID a = UUID.randomUUID(), friend = UUID.randomUUID();
        store.setContextSource((speaker, now) -> new RoleRules.ClipStart(LineRole.DANGER, Set.of(friend, speaker), null));
        List<Long> ids = new ArrayList<>();
        store.setFinishListener((speaker, id, tag) -> ids.add(id));
        speak(store, a, 40);
        pause(store);
        assertEquals(1, ids.size());
        assertEquals(LineRole.DANGER, store.role(a, ids.get(0)));
        // The friend heard the original, so a DANGER replay to them is a last resort, but still allowed once.
        UUID stranger = UUID.randomUUID();
        assertNotNull(store.pick(a, List.of(stranger), LineRole.DANGER, new Random(1)));
        assertNull(store.pick(a, List.of(stranger), LineRole.DANGER, new Random(1)), "never the same clip twice");
        assertNotNull(store.pick(a, List.of(friend), LineRole.DANGER, new Random(1)));
        assertNull(store.pick(a, List.of(friend), LineRole.GENERAL, new Random(1)));
        store.setRole(a, ids.get(0), LineRole.CALL);
        assertEquals(LineRole.CALL, store.role(a, ids.get(0)));
    }

    @Test
    void ledgerSurvivesSaveAndLoad(@TempDir Path dir) throws Exception {
        VoiceClipStore store = new VoiceClipStore();
        UUID a = UUID.randomUUID(), friend = UUID.randomUUID(), viewer = UUID.randomUUID();
        store.setContextSource((speaker, now) -> new RoleRules.ClipStart(LineRole.GREETING, Set.of(friend), null));
        List<Long> ids = new ArrayList<>();
        store.setFinishListener((speaker, id, tag) -> ids.add(id));
        speak(store, a, 40);
        pause(store);
        assertNotNull(store.pick(a, List.of(viewer), LineRole.GREETING, new Random(2)));
        store.save(dir);

        VoiceClipStore loaded = new VoiceClipStore();
        loaded.load(dir);
        assertEquals(LineRole.GREETING, loaded.role(a, ids.get(0)));
        assertNull(loaded.pick(a, List.of(viewer), LineRole.GREETING, new Random(2)), "played set was saved");
        assertNotNull(loaded.pick(a, List.of(UUID.randomUUID()), LineRole.GREETING, new Random(2)));
    }

    @Test
    void legacyFilesStillLoad(@TempDir Path dir) throws Exception {
        UUID a = UUID.randomUUID();
        try (DataOutputStream out = new DataOutputStream(Files.newOutputStream(dir.resolve(a + ".clips")))) {
            out.writeInt(2);                                  // v0.6 format: clip count, then frames
            for (int voicedBytes : new int[]{24, 3}) {
                out.writeInt(30);
                for (int i = 0; i < 30; i++) {
                    out.writeShort(voicedBytes);
                    out.write(new byte[voicedBytes]);
                }
            }
        }
        VoiceClipStore loaded = new VoiceClipStore();
        loaded.load(dir);
        assertEquals(1, loaded.clipCount(a), "the quiet legacy clip fails the quality gate");
        assertNotNull(loaded.pick(a, List.of(UUID.randomUUID()), LineRole.CALL, new Random(3)), "legacy clips are GENERAL");
        loaded.save(dir);
        VoiceClipStore again = new VoiceClipStore();
        again.load(dir);
        assertEquals(1, again.clipCount(a), "rewritten in the versioned format");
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
