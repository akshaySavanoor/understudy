package dev.understudy;

import dev.understudy.voice.VoiceDsp;
import org.junit.jupiter.api.Test;

import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

class VoiceDspTest {
    private static short[] sine(int frames, double hz, double amplitude) {
        short[] pcm = new short[frames * VoiceDsp.FRAME];
        for (int i = 0; i < pcm.length; i++) {
            pcm[i] = (short) Math.round(amplitude * Math.sin(2 * Math.PI * hz * i / VoiceDsp.SAMPLE_RATE));
        }
        return pcm;
    }

    private static int peak(short[] pcm) {
        int p = 0;
        for (short s : pcm) p = Math.max(p, Math.abs((int) s));
        return p;
    }

    @Test
    void stage0_untouched() {
        short[] in = sine(50, 220, 12000);
        assertSame(in, VoiceDsp.corrupt(in, 0, new Random(0)));
    }

    @Test
    void stage1_slowerByAbout8Percent_frameAligned_noClipping() {
        short[] in = sine(100, 220, 32767);           // full scale: any overshoot would clip
        short[] out = VoiceDsp.corrupt(in, 1, new Random(1));
        assertEquals(0, out.length % VoiceDsp.FRAME);
        double ratio = out.length / (double) in.length;
        assertTrue(ratio > 1.08 && ratio < 1.10, "ratio " + ratio);
        assertTrue(peak(out) <= 32767);
        assertTrue(peak(out) > 30000, "a low voice tone survives the muffle: " + peak(out));
        assertTrue(peak(out) <= peak(in), "never louder than the original");
    }

    @Test
    void lowPass_muffleTakesTheTopOff() {
        short[] high = sine(50, 9000, 16000);
        short[] out = VoiceDsp.corrupt(high, 1, new Random(1));
        assertTrue(peak(out) < peak(high) * 0.5, "9 kHz is muffled: " + peak(out));
    }

    @Test
    void stage2_cutOffBetweenHalfAndFourFifths() {
        short[] in = sine(100, 220, 20000);
        int slowed = VoiceDsp.corrupt(in, 1, new Random(2)).length;
        for (int seed = 0; seed < 30; seed++) {
            short[] out = VoiceDsp.corrupt(in, 2, new Random(seed));
            assertEquals(0, out.length % VoiceDsp.FRAME);
            assertTrue(out.length >= slowed * 0.5 - VoiceDsp.FRAME && out.length <= slowed * 0.8 + VoiceDsp.FRAME,
                    out.length + " of " + slowed);
            assertTrue(peak(out) <= peak(in));
            assertEquals(0, out[out.length - 1], "fades out instead of clicking");
        }
    }

    @Test
    void stage3_stutterAddsTwoOrThreeRepeatsOf120ms() {
        short[] in = sine(150, 180, 32767);
        int chunk = VoiceDsp.SAMPLE_RATE * 120 / 1000;
        for (int seed = 0; seed < 30; seed++) {
            short[] out = VoiceDsp.corrupt(in, 3, new Random(seed));
            assertEquals(0, out.length % VoiceDsp.FRAME);
            double slowed = in.length / 0.85;
            assertTrue(out.length >= slowed * 0.5 + chunk - VoiceDsp.FRAME, "has the cut and the stutter");
            assertTrue(out.length <= slowed * 0.8 + 2 * chunk + VoiceDsp.FRAME);
            assertTrue(peak(out) <= 32767 && peak(out) <= peak(in));
        }
    }

    @Test
    void framesSplitIntoWhole20msFrames() {
        assertEquals(3, VoiceDsp.frames(new short[VoiceDsp.FRAME * 2 + 1]).size());
        assertEquals(VoiceDsp.FRAME, VoiceDsp.frames(new short[10]).get(0).length);
    }
}
