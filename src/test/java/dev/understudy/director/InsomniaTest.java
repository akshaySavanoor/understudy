package dev.understudy.director;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class InsomniaTest {
    @Test
    void aNightIsOneNightFromDuskToDawn() {
        long dusk = 12_542, midnight = 18_000, dawn = 23_460;
        assertEquals(0, Insomnia.night(dusk));
        assertEquals(0, Insomnia.night(midnight), "after midnight it's still the same night");
        assertEquals(0, Insomnia.night(dawn));
        assertEquals(1, Insomnia.night(24_000 + dusk), "the next evening is a new night");
        assertEquals(1, Insomnia.night(24_000 + midnight));
        assertEquals(5, Insomnia.night(5 * 24_000 + dawn));
    }

    @Test
    void theMorningBeforeTheFirstNightIsNotANight() {
        assertEquals(-1, Insomnia.night(0));
        assertEquals(-1, Insomnia.night(6_000));
    }
}
