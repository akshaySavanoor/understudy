package dev.understudy.director;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class HeartbeatTest {
    @Test void nonDamagingPressureStepsUpAndCaps() {
        assertEquals(0, Heartbeat.pressureLevel(599));
        assertEquals(1, Heartbeat.pressureLevel(600));
        assertEquals(2, Heartbeat.pressureLevel(1200));
        assertEquals(3, Heartbeat.pressureLevel(1800));
        assertEquals(3, Heartbeat.pressureLevel(8000));
    }

    @Test
    void calmFarAwayAndHealthy() {
        assertEquals(Heartbeat.CALM_BPM, Heartbeat.bpm(Double.MAX_VALUE, 20));
        assertEquals(Heartbeat.CALM_BPM, Heartbeat.bpm(40, 20));
    }

    @Test
    void panicsWhenItIsCloseOrHealthIsLow() {
        assertEquals(Heartbeat.PANIC_BPM, Heartbeat.bpm(8, 20));
        assertEquals(Heartbeat.PANIC_BPM, Heartbeat.bpm(2, 20));
        assertEquals(Heartbeat.PANIC_BPM, Heartbeat.bpm(100, 6));
        int mid = Heartbeat.bpm(20, 20);
        assertTrue(mid > Heartbeat.CALM_BPM && mid < Heartbeat.PANIC_BPM, "halfway: " + mid);
        assertTrue(Heartbeat.bpm(10, 20) > Heartbeat.bpm(20, 20), "closer is faster");
    }

    @Test
    void beatGapFollowsTheRate() {
        assertEquals(20, Heartbeat.beatTicks(60), "60 bpm = one beat a second");
        assertEquals(9, Heartbeat.beatTicks(140));
        assertTrue(Heartbeat.beatTicks(10_000) >= 4, "never faster than every 4 ticks");
    }

    @Test
    void warningSpeedsUp() {
        assertEquals(45, Heartbeat.warningBpm(0, 320));
        assertEquals(80, Heartbeat.warningBpm(320, 320));
        assertEquals(80, Heartbeat.warningBpm(999, 320));
    }

    @Test
    void drainGetsFasterTheLongerNobodyExposesIt() {
        assertEquals(200, Heartbeat.drainInterval(0), "every 10 s at first");
        assertEquals(60, Heartbeat.drainInterval(2400), "every 3 s after two minutes");
        assertEquals(60, Heartbeat.drainInterval(100_000));
        assertTrue(Heartbeat.drainInterval(1200) < 200 && Heartbeat.drainInterval(1200) > 60);
    }

    @Test
    void cloneHealthScalesWithPlayers() {
        assertEquals(45, Heartbeat.cloneHealth(1));
        assertEquals(60, Heartbeat.cloneHealth(2));
        assertEquals(90, Heartbeat.cloneHealth(4));
        assertEquals(45, Heartbeat.cloneHealth(0));
    }

    @Test
    void lightsGoDownWithTheHeartRate() {
        assertEquals(0, Heartbeat.lightsDown(45, 8));
        assertEquals(0, Heartbeat.lightsDown(50, 8));
        assertEquals(3, Heartbeat.lightsDown(80, 8));
        assertEquals(8, Heartbeat.lightsDown(140, 8));
        assertEquals(0, Heartbeat.lightsDown(140, 0));
    }
}
