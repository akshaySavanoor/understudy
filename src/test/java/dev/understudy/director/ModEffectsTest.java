package dev.understudy.director;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

class ModEffectsTest {
    @Test void theModsOwnEffectIsTakenBack() {
        assertTrue(ModEffects.ownedByMod(60, 60));
        assertTrue(ModEffects.ownedByMod(61, 60), "a tick of slack");
        assertTrue(ModEffects.ownedByMod(10, 60));
    }

    @Test void aLongerRealEffectIsLeftAlone() {
        assertFalse(ModEffects.ownedByMod(900, 60), "a cave spider's or a potion's poison is not the mod's");
        assertFalse(ModEffects.ownedByMod(5, -1), "the mod's effect already ended: anything now is someone else's");
    }
}
