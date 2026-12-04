package dev.understudy.speech;

import dev.understudy.data.Season;
import org.junit.jupiter.api.Test;


import static dev.understudy.speech.RoleRules.NEVER;
import static org.junit.jupiter.api.Assertions.*;

class RoleRulesTest {
    private static final long NOW = 1_000_000;

    private static LineRole chat(long joinedAgo, long otherSpokeAgo, long hurtAgo, boolean hostile, float health) {
        return RoleRules.infer(new RoleRules.Moment(NOW, ago(joinedAgo), ago(otherSpokeAgo), ago(hurtAgo), hostile, health));
    }

    private static long ago(long millis) {
        return millis < 0 ? NEVER : NOW - millis;
    }

    @Test
    void greetingWithin30sOfJoining() {
        assertEquals(LineRole.GREETING, chat(30_000, -1, -1, false, 20));
        assertEquals(LineRole.GENERAL, chat(30_001, -1, -1, false, 20));
    }

    @Test
    void chatAnswerWithin6s() {
        assertEquals(LineRole.ANSWER, chat(-1, 6_000, -1, false, 20));
        assertEquals(LineRole.GENERAL, chat(-1, 6_001, -1, false, 20));
    }

    @Test
    void dangerFromHurtHostilesOrLowHealth_andItWins() {
        assertEquals(LineRole.DANGER, chat(-1, -1, 5_000, false, 20));
        assertEquals(LineRole.GENERAL, chat(-1, -1, 5_001, false, 20));
        assertEquals(LineRole.DANGER, chat(-1, -1, -1, true, 20));
        assertEquals(LineRole.DANGER, chat(-1, -1, -1, false, 6));
        assertEquals(LineRole.GENERAL, chat(-1, -1, -1, false, 6.5F));
        assertEquals(LineRole.DANGER, chat(1_000, 1_000, -1, true, 20), "danger beats greeting and answer");
        assertEquals(LineRole.GREETING, chat(1_000, 1_000, -1, false, 20), "greeting beats answer");
    }

    @Test
    void futureTimesDontCount() {
        assertFalse(RoleRules.within(NOW, NOW + 10, 6_000));
        assertFalse(RoleRules.within(NOW, NEVER, Long.MAX_VALUE));
    }

    @Test
    void storyStages() {
        assertEquals(0, RoleRules.storyStage(Season.Stage.REHEARSAL, 0, false));
        assertEquals(0, RoleRules.storyStage(Season.Stage.PERFORMING, 0, false));
        assertEquals(1, RoleRules.storyStage(Season.Stage.DANGEROUS, 0, false));
        assertEquals(2, RoleRules.storyStage(Season.Stage.DANGEROUS, 1, false), "after one Unmasking");
        assertEquals(3, RoleRules.storyStage(Season.Stage.DANGEROUS, 2, false), "after two");
        assertEquals(3, RoleRules.storyStage(Season.Stage.PERFORMING, 0, true), "during one");
    }
}
