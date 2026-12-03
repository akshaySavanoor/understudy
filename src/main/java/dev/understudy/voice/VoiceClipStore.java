package dev.understudy.voice;

import net.minecraft.util.RandomSource;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Short clips of consenting players' voices, kept as the Opus frames Simple Voice Chat already sends
 * (20 ms each). A clip is one burst of speech between pauses. Nothing is decoded, transcribed or uploaded.
 * Stored only in {@code <world>/understudy/voice/<uuid>.clips}.
 */
public final class VoiceClipStore {
    private static final Logger LOG = LoggerFactory.getLogger("Understudy");
    static final int MAX_CLIPS = 16;
    private static final int MIN_FRAMES = 25;    // 0.5 s
    private static final int MAX_FRAMES = 200;   // 4 s
    private static final long PAUSE_MILLIS = 400;

    private final Map<UUID, Recorder> recorders = new ConcurrentHashMap<>();
    private final RandomSource random = RandomSource.createThreadSafe();

    private static final class Recorder {
        final List<List<byte[]>> clips = new ArrayList<>();
        List<byte[]> current = new ArrayList<>();
        long lastFrameMillis;
        boolean dirty;
    }

    /** Called from Simple Voice Chat's network thread for every microphone frame of a consenting player. */
    public void onFrame(UUID player, byte[] opus) {
        if (opus == null || opus.length == 0 || opus.length > 0xFFFF) return;
        Recorder r = recorders.computeIfAbsent(player, k -> new Recorder());
        long now = System.currentTimeMillis();
        synchronized (r) {
            if (!r.current.isEmpty() && now - r.lastFrameMillis > PAUSE_MILLIS) finish(r);
            if (r.current.size() < MAX_FRAMES) r.current.add(opus.clone());
            r.lastFrameMillis = now;
        }
    }

    /** Closes clips whose speaker has gone quiet. Called about once a second. */
    public void sweep() {
        long now = System.currentTimeMillis();
        for (Recorder r : recorders.values()) {
            synchronized (r) {
                if (!r.current.isEmpty() && now - r.lastFrameMillis > PAUSE_MILLIS) finish(r);
            }
        }
    }

    private void finish(Recorder r) {
        List<byte[]> clip = r.current;
        r.current = new ArrayList<>();
        if (clip.size() < MIN_FRAMES) return;
        if (r.clips.size() >= MAX_CLIPS) r.clips.remove(random.nextInt(r.clips.size()));
        r.clips.add(clip);
        r.dirty = true;
    }

    public int clipCount(UUID player) {
        Recorder r = recorders.get(player);
        if (r == null) return 0;
        synchronized (r) {
            return r.clips.size();
        }
    }

    @Nullable
    public List<byte[]> randomClip(UUID player) {
        Recorder r = recorders.get(player);
        if (r == null) return null;
        synchronized (r) {
            return r.clips.isEmpty() ? null : List.copyOf(r.clips.get(random.nextInt(r.clips.size())));
        }
    }

    public void forget(UUID player, Path dir) {
        recorders.remove(player);
        try {
            Files.deleteIfExists(file(dir, player));
        } catch (IOException e) {
            LOG.warn("Could not delete voice clips for {}", player, e);
        }
    }

    public void clear() {
        recorders.clear();
    }

    public void load(Path dir) {
        recorders.clear();
        if (!Files.isDirectory(dir)) return;
        List<Path> files;
        try (var list = Files.list(dir)) {
            files = list.filter(p -> p.toString().endsWith(".clips")).toList();
        } catch (IOException e) {
            LOG.warn("Could not list voice clips", e);
            return;
        }
        for (Path f : files) {
            String name = f.getFileName().toString();
            UUID id;
            try {
                id = UUID.fromString(name.substring(0, name.length() - ".clips".length()));
            } catch (IllegalArgumentException e) {
                continue;
            }
            // Each file on its own: one damaged file never stops the others (or the world) from loading.
            try (InputStream in = Files.newInputStream(f); DataInputStream data = new DataInputStream(in)) {
                Recorder r = new Recorder();
                int clips = data.readInt();
                if (clips < 0 || clips > MAX_CLIPS) throw new IOException("bad clip count " + clips);
                for (int c = 0; c < clips; c++) {
                    int frames = data.readInt();
                    if (frames < 0 || frames > MAX_FRAMES) throw new IOException("bad frame count " + frames);
                    List<byte[]> clip = new ArrayList<>(frames);
                    for (int i = 0; i < frames; i++) {
                        byte[] frame = new byte[data.readUnsignedShort()];
                        data.readFully(frame);
                        clip.add(frame);
                    }
                    r.clips.add(clip);
                }
                recorders.put(id, r);
            } catch (Exception e) {
                LOG.warn("Skipping damaged voice clip file {}", f.getFileName(), e);
            }
        }
    }

    /** Writes changed players only, via a temp file and an atomic move, so a crash can't leave a half-written file. */
    public void save(Path dir) {
        for (Map.Entry<UUID, Recorder> e : recorders.entrySet()) {
            Recorder r = e.getValue();
            List<List<byte[]>> snapshot;
            synchronized (r) {
                if (!r.dirty) continue;
                r.dirty = false;
                snapshot = new ArrayList<>(r.clips);
            }
            Path target = file(dir, e.getKey());
            Path temp = dir.resolve(e.getKey() + ".clips.tmp");
            try {
                Files.createDirectories(dir);
                try (OutputStream out = Files.newOutputStream(temp); DataOutputStream data = new DataOutputStream(out)) {
                    data.writeInt(snapshot.size());
                    for (List<byte[]> clip : snapshot) {
                        data.writeInt(clip.size());
                        for (byte[] frame : clip) {
                            data.writeShort(frame.length);
                            data.write(frame);
                        }
                    }
                }
                try {
                    Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
                } catch (AtomicMoveNotSupportedException ex) {
                    Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING);
                }
            } catch (IOException ex) {
                synchronized (r) {
                    r.dirty = true;
                }
                LOG.warn("Could not save voice clips for {}", e.getKey(), ex);
            }
        }
    }

    private static Path file(Path dir, UUID player) {
        return dir.resolve(player + ".clips");
    }
}
