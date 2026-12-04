package dev.understudy.voice;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.random.RandomGenerator;

/**
 * Makes a replayed voice slightly wrong, more so as the story goes on. Works on 48 kHz mono 16-bit PCM (what Simple
 * Voice Chat's Opus decoder gives). Kept subtle on purpose: a human voice that is a little off is eerier than a
 * robotic one.
 * <ul>
 *   <li>0: untouched</li>
 *   <li>1: slowed to ~0.92 (a touch lower) and gently muffled</li>
 *   <li>2: also cut off 50-80% of the way through, mid-word</li>
 *   <li>3: slower and lower (~0.85), more muffled, and stutters on a ~120 ms chunk</li>
 * </ul>
 * Pure Java, no Minecraft or Simple Voice Chat types.
 */
public final class VoiceDsp {
    public static final int SAMPLE_RATE = 48_000;
    /** One Opus frame: 20 ms. */
    public static final int FRAME = 960;
    private static final int FADE = SAMPLE_RATE * 4 / 1000;   // 4 ms, so a cut doesn't click
    private static final int STUTTER = SAMPLE_RATE * 120 / 1000;

    private VoiceDsp() {}

    public static short[] corrupt(short[] pcm, int stage, RandomGenerator random) {
        if (stage <= 0 || pcm.length == 0) return pcm;
        float[] x = toFloat(pcm);
        x = resample(x, stage >= 3 ? 0.85 : 0.92);
        lowPass(x, stage >= 3 ? 2400 : 3200);
        if (stage >= 3) lowPass(x, 2400);
        if (stage >= 2) {
            int cut = (int) (x.length * (0.5 + 0.3 * random.nextDouble()));
            x = Arrays.copyOf(x, Math.max(FRAME, cut));
            fadeOut(x);
        }
        if (stage >= 3 && x.length > STUTTER * 3) {
            int at = (int) (x.length * (0.2 + 0.25 * random.nextDouble()));
            at = Math.min(at, x.length - STUTTER);
            x = stutter(x, at, STUTTER, 2 + random.nextInt(2));
        }
        return padToFrames(toShort(x));
    }

    /** Splits into whole 20 ms frames (the last one zero-padded). */
    public static List<short[]> frames(short[] pcm) {
        List<short[]> out = new ArrayList<>();
        for (int i = 0; i < pcm.length; i += FRAME) out.add(Arrays.copyOfRange(pcm, i, i + FRAME));
        return out;
    }

    /** Plays back at {@code speed} (below 1 = slower and lower), by linear interpolation. */
    static float[] resample(float[] in, double speed) {
        int n = (int) Math.ceil(in.length / speed);
        float[] out = new float[n];
        for (int i = 0; i < n; i++) {
            double pos = i * speed;
            int a = (int) pos;
            if (a >= in.length - 1) {
                out[i] = in[in.length - 1];
                continue;
            }
            float t = (float) (pos - a);
            out[i] = in[a] * (1 - t) + in[a + 1] * t;
        }
        return out;
    }

    /** One-pole low-pass: a gentle 6 dB/octave muffle. Never overshoots, so it can't clip. */
    static void lowPass(float[] x, double cutoffHz) {
        double rc = 1.0 / (2 * Math.PI * cutoffHz);
        double dt = 1.0 / SAMPLE_RATE;
        float alpha = (float) (dt / (rc + dt));
        float y = 0;
        for (int i = 0; i < x.length; i++) {
            y += alpha * (x[i] - y);
            x[i] = y;
        }
    }

    /** Repeats {@code [at, at+len)} so it is heard {@code times} times in a row, with tiny crossfades. */
    static float[] stutter(float[] x, int at, int len, int times) {
        float[] chunk = Arrays.copyOfRange(x, at, at + len);
        int fade = Math.min(FADE, len / 4);
        for (int i = 0; i < fade; i++) {
            float g = i / (float) fade;
            chunk[i] *= g;
            chunk[len - 1 - i] *= g;
        }
        int extra = times - 1;
        float[] out = new float[x.length + extra * len];
        System.arraycopy(x, 0, out, 0, at + len);
        for (int k = 0; k < extra; k++) System.arraycopy(chunk, 0, out, at + len + k * len, len);
        System.arraycopy(x, at + len, out, at + len + extra * len, x.length - at - len);
        return out;
    }

    private static void fadeOut(float[] x) {
        int fade = Math.min(FADE, x.length);
        for (int i = 0; i < fade; i++) x[x.length - 1 - i] *= i / (float) fade;
    }

    private static short[] padToFrames(short[] pcm) {
        int frames = Math.max(1, (pcm.length + FRAME - 1) / FRAME);
        return pcm.length == frames * FRAME ? pcm : Arrays.copyOf(pcm, frames * FRAME);
    }

    private static float[] toFloat(short[] pcm) {
        float[] out = new float[pcm.length];
        for (int i = 0; i < pcm.length; i++) out[i] = pcm[i];
        return out;
    }

    private static short[] toShort(float[] x) {
        short[] out = new short[x.length];
        for (int i = 0; i < x.length; i++) {
            out[i] = (short) Math.max(Short.MIN_VALUE, Math.min(Short.MAX_VALUE, Math.round(x[i])));
        }
        return out;
    }
}
