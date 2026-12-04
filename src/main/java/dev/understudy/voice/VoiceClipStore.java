package dev.understudy.voice;

import dev.understudy.speech.LineRole;
import dev.understudy.speech.ReplayPicker;
import dev.understudy.speech.RoleRules;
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
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.random.RandomGenerator;

/**
 * Short clips of consenting players' voices, kept as the Opus frames Simple Voice Chat already sends
 * (20 ms each). A clip is one burst of speech between pauses. Nothing is transcribed or uploaded.
 * Each clip also keeps its role (what was happening when it was said) and its heard ledger (who could hear the
 * original, who got a replay). Stored only in {@code <world>/understudy/voice/<uuid>.clips}.
 */
public final class VoiceClipStore {
    private static final Logger LOG = LoggerFactory.getLogger("Understudy");
    static final int MAX_CLIPS = 16;
    private static final int MIN_FRAMES = 25;    // 0.5 s
    private static final int MAX_FRAMES = 200;   // 4 s
    private static final long PAUSE_MILLIS = 400;
    /** Opus frames bigger than this carry speech; silence and comfort noise are only a few bytes. */
    public static final int VOICED_BYTES = 10;
    /** Quality gate: a clip needs at least this many voiced frames (0.4 s of actual voice). */
    public static final int MIN_VOICED = 20;
    /** File format: legacy files start with the clip count (0-16), versioned ones with this marker. */
    private static final int MAGIC = 0x55535643;  // "USVC"
    private static final int VERSION = 2;
    private static final int MAX_LEDGER = 256;

    /** Works out a new clip's role and audience. Called on the voice thread when a clip starts. */
    @FunctionalInterface
    public interface ContextSource {
        RoleRules.ClipStart start(UUID speaker, long nowMillis);
    }

    /** Told about each clip that passed the quality gate (e.g. to learn whether it works as a call). */
    @FunctionalInterface
    public interface FinishListener {
        void finished(UUID speaker, long clipId, @Nullable Object tag);
    }

    /** One kept clip. Mutable fields are guarded by the owning recorder. */
    public static final class Clip implements ReplayPicker.Candidate {
        final long id;
        final List<byte[]> frames;
        LineRole role;
        final Set<UUID> heard = new HashSet<>();
        final Set<UUID> played = new HashSet<>();

        Clip(long id, List<byte[]> frames, LineRole role) {
            this.id = id;
            this.frames = frames;
            this.role = role;
        }

        @Override public LineRole role() { return role; }
        @Override public boolean heardBy(UUID listener) { return heard.contains(listener); }
        @Override public boolean playedTo(UUID listener) { return played.contains(listener); }
    }

    private final Map<UUID, Recorder> recorders = new ConcurrentHashMap<>();
    private final RandomSource random = RandomSource.createThreadSafe();
    private volatile ContextSource context = (speaker, now) -> RoleRules.ClipStart.UNKNOWN;
    private volatile FinishListener finishListener = (speaker, id, tag) -> {};

    private static final class Recorder {
        final List<Clip> clips = new ArrayList<>();
        List<byte[]> current = new ArrayList<>();
        RoleRules.ClipStart currentStart = RoleRules.ClipStart.UNKNOWN;
        int currentVoiced;
        long lastFrameMillis;
        boolean dirty;
    }

    public void setContextSource(ContextSource source) {
        context = source;
    }

    public void setFinishListener(FinishListener listener) {
        finishListener = listener;
    }

    public static boolean voiced(byte[] opus) {
        return opus != null && opus.length > VOICED_BYTES;
    }

    /** Called from Simple Voice Chat's network thread for every microphone frame of a consenting player. */
    public void onFrame(UUID player, byte[] opus) {
        if (opus == null || opus.length == 0 || opus.length > 0xFFFF) return;
        Recorder r = recorders.computeIfAbsent(player, k -> new Recorder());
        long now = System.currentTimeMillis();
        synchronized (r) {
            if (!r.current.isEmpty() && now - r.lastFrameMillis > PAUSE_MILLIS) finish(r, player);
            if (r.current.isEmpty()) {
                RoleRules.ClipStart start = null;
                try {
                    start = context.start(player, now);
                } catch (RuntimeException e) {
                    LOG.debug("Voice clip context failed", e);
                }
                r.currentStart = start == null ? RoleRules.ClipStart.UNKNOWN : start;
                r.currentVoiced = 0;
            }
            if (r.current.size() < MAX_FRAMES) {
                r.current.add(opus.clone());
                if (voiced(opus)) r.currentVoiced++;
            }
            r.lastFrameMillis = now;
        }
    }

    /** Closes clips whose speaker has gone quiet. Called about once a second. */
    public void sweep() {
        long now = System.currentTimeMillis();
        for (Map.Entry<UUID, Recorder> e : recorders.entrySet()) {
            Recorder r = e.getValue();
            synchronized (r) {
                if (!r.current.isEmpty() && now - r.lastFrameMillis > PAUSE_MILLIS) finish(r, e.getKey());
            }
        }
    }

    private void finish(Recorder r, UUID player) {
        List<byte[]> frames = r.current;
        RoleRules.ClipStart start = r.currentStart;
        int voicedFrames = r.currentVoiced;
        r.current = new ArrayList<>();
        r.currentStart = RoleRules.ClipStart.UNKNOWN;
        r.currentVoiced = 0;
        if (frames.size() < MIN_FRAMES || voicedFrames < MIN_VOICED) return;
        if (r.clips.size() >= MAX_CLIPS) r.clips.remove(random.nextInt(r.clips.size()));
        Clip clip = new Clip(random.nextLong(), List.copyOf(frames), start.role());
        clip.heard.addAll(start.heard());
        clip.heard.remove(player);
        r.clips.add(clip);
        r.dirty = true;
        try {
            finishListener.finished(player, clip.id, start.tag());
        } catch (RuntimeException e) {
            LOG.debug("Voice clip listener failed", e);
        }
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
            return r.clips.isEmpty() ? null : List.copyOf(r.clips.get(random.nextInt(r.clips.size())).frames);
        }
    }

    /**
     * Chooses a clip for these listeners (see {@link ReplayPicker}) and records that they got it.
     * @return the clip's frames, or null: nothing they haven't already had replayed (silence beats a repeat)
     */
    @Nullable
    public List<byte[]> pick(UUID speaker, Collection<UUID> listeners, LineRole wanted, RandomGenerator rng) {
        Recorder r = recorders.get(speaker);
        if (r == null || listeners.isEmpty()) return null;
        synchronized (r) {
            Clip c = ReplayPicker.pick(r.clips, listeners, wanted, true, rng);
            if (c == null) return null;
            c.played.addAll(listeners);
            r.dirty = true;
            return c.frames;
        }
    }

    /** @return the clip's role, or null if there is no such clip */
    @Nullable
    public LineRole role(UUID speaker, long clipId) {
        Recorder r = recorders.get(speaker);
        if (r == null) return null;
        synchronized (r) {
            for (Clip c : r.clips) if (c.id == clipId) return c.role;
        }
        return null;
    }

    public void setRole(UUID speaker, long clipId, LineRole role) {
        Recorder r = recorders.get(speaker);
        if (r == null) return;
        synchronized (r) {
            for (Clip c : r.clips) {
                if (c.id == clipId && c.role != role) {
                    c.role = role;
                    r.dirty = true;
                }
            }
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
                recorders.put(id, read(data));
            } catch (Exception e) {
                LOG.warn("Skipping damaged voice clip file {}", f.getFileName(), e);
            }
        }
    }

    private Recorder read(DataInputStream data) throws IOException {
        Recorder r = new Recorder();
        int first = data.readInt();
        boolean versioned = first == MAGIC;
        if (versioned) {
            int version = data.readInt();
            if (version != VERSION) throw new IOException("unknown clip file version " + version);
        }
        int clips = versioned ? data.readInt() : first;
        if (clips < 0 || clips > MAX_CLIPS) throw new IOException("bad clip count " + clips);
        for (int c = 0; c < clips; c++) {
            long clipId = versioned ? data.readLong() : random.nextLong();
            LineRole role = versioned ? LineRole.parse(data.readUTF()) : LineRole.GENERAL;
            Set<UUID> heard = versioned ? readIds(data) : Set.of();
            Set<UUID> played = versioned ? readIds(data) : Set.of();
            int frames = data.readInt();
            if (frames < 0 || frames > MAX_FRAMES) throw new IOException("bad frame count " + frames);
            List<byte[]> clip = new ArrayList<>(frames);
            int voicedFrames = 0;
            for (int i = 0; i < frames; i++) {
                byte[] frame = new byte[data.readUnsignedShort()];
                data.readFully(frame);
                clip.add(frame);
                if (voiced(frame)) voicedFrames++;
            }
            if (voicedFrames < MIN_VOICED) {
                r.dirty = true;   // older clips that don't pass the quality gate are dropped for good
                continue;
            }
            Clip kept = new Clip(clipId, List.copyOf(clip), role);
            kept.heard.addAll(heard);
            kept.played.addAll(played);
            r.clips.add(kept);
        }
        return r;
    }

    private static Set<UUID> readIds(DataInputStream data) throws IOException {
        int n = data.readInt();
        if (n < 0 || n > MAX_LEDGER) throw new IOException("bad ledger size " + n);
        Set<UUID> ids = new HashSet<>();
        for (int i = 0; i < n; i++) ids.add(new UUID(data.readLong(), data.readLong()));
        return ids;
    }

    private static void writeIds(DataOutputStream data, Set<UUID> ids) throws IOException {
        List<UUID> list = new ArrayList<>(ids);
        if (list.size() > MAX_LEDGER) list = list.subList(list.size() - MAX_LEDGER, list.size());
        data.writeInt(list.size());
        for (UUID id : list) {
            data.writeLong(id.getMostSignificantBits());
            data.writeLong(id.getLeastSignificantBits());
        }
    }

    private record Saved(long id, List<byte[]> frames, LineRole role, Set<UUID> heard, Set<UUID> played) {}

    /** Writes changed players only, via a temp file and an atomic move, so a crash can't leave a half-written file. */
    public void save(Path dir) {
        for (Map.Entry<UUID, Recorder> e : recorders.entrySet()) {
            Recorder r = e.getValue();
            List<Saved> snapshot = new ArrayList<>();
            synchronized (r) {
                if (!r.dirty) continue;
                r.dirty = false;
                for (Clip c : r.clips) snapshot.add(new Saved(c.id, c.frames, c.role, Set.copyOf(c.heard), Set.copyOf(c.played)));
            }
            Path target = file(dir, e.getKey());
            Path temp = dir.resolve(e.getKey() + ".clips.tmp");
            try {
                Files.createDirectories(dir);
                try (OutputStream out = Files.newOutputStream(temp); DataOutputStream data = new DataOutputStream(out)) {
                    data.writeInt(MAGIC);
                    data.writeInt(VERSION);
                    data.writeInt(snapshot.size());
                    for (Saved clip : snapshot) {
                        data.writeLong(clip.id());
                        data.writeUTF(clip.role().name());
                        writeIds(data, clip.heard());
                        writeIds(data, clip.played());
                        data.writeInt(clip.frames().size());
                        for (byte[] frame : clip.frames()) {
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
