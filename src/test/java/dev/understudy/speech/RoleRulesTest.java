package dev.understudy.speech;

import dev.understudy.data.Season;
import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.UUID;

import static dev.understudy.speech.RoleRules.NEVER;
import static org.junit.jupiter.api.Assertions.*;

class RoleRulesTest {
    private static final long NOW = 1_000_000;

    private static LineRole chat(long joinedAgo, long otherSpokeAgo, long hurtAgo, boolean hostile, float health) {
        return RoleRules.infer(new RoleRules.Moment(NOW, ago(joinedAgo), ago(otherSpokeAgo), ago(hurtAgo), hostile, health), false);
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
    void chatAnswerWithin6s_voiceAnswerWithin2s() {
        assertEquals(LineRole.ANSWER, chat(-1, 6_000, -1, false, 20));
        assertEquals(LineRole.GENERAL, chat(-1, 6_001, -1, false, 20));
        assertEquals(LineRole.ANSWER, RoleRules.infer(new RoleRules.Moment(NOW, NEVER, NOW - 2_000, NEVER, false, 20), true));
        assertEquals(LineRole.GENERAL, RoleRules.infer(new RoleRules.Moment(NOW, NEVER, NOW - 2_001, NEVER, false, 20), true));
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
    void clipStart_heardByPlayersInRangeAndDimension_answerFromNearbyVoice() {
        UUID me = UUID.randomUUID(), near = UUID.randomUUID(), far = UUID.randomUUID(), nether = UUID.randomUUID();
        Map<UUID, Presence> snapshot = Map.of(
                me, new Presence(me, "overworld", 0, 64, 0, NEVER, NEVER, false, 20),
                near, new Presence(near, "overworld", 40, 64, 0, NEVER, NEVER, false, 20),
                far, new Presence(far, "overworld", 60, 64, 0, NEVER, NEVER, false, 20),
                nether, new Presence(nether, "nether", 1, 64, 0, NEVER, NEVER, false, 20));
        RoleRules.ClipStart quiet = RoleRules.clipStart(me, NOW, snapshot, Map.of());
        assertEquals(java.util.Set.of(near), quiet.heard());
        assertEquals(LineRole.GENERAL, quiet.role());

        assertEquals(LineRole.ANSWER, RoleRules.clipStart(me, NOW, snapshot, Map.of(near, NOW - 1_500)).role());
        assertEquals(LineRole.GENERAL, RoleRules.clipStart(me, NOW, snapshot, Map.of(far, NOW - 500)).role(),
                "someone out of earshot isn't being answered");
        assertEquals(LineRole.GENERAL, RoleRules.clipStart(me, NOW, snapshot, Map.of(me, NOW - 100)).role(),
                "your own voice isn't someone else's");
        assertSame(RoleRules.ClipStart.UNKNOWN, RoleRules.clipStart(UUID.randomUUID(), NOW, snapshot, Map.of()));
    }

    @Test
    void storyStages() {
        assertEquals(0, RoleRules.storyStage(Season.Stage.REHEARSAL, 0, false));
        assertEquals(0, RoleRules.storyStage(Season.Stage.PERFORMING, 0, false));
        assertEquals(1, RoleRules.storyStage(Season.Stage.DANGEROUS, 0, false));
        assertEquals(2, RoleRules.storyStage(Season.Stage.PERFORMING, 1, false));
        assertEquals(3, RoleRules.storyStage(Season.Stage.DANGEROUS, 2, false));
        assertEquals(3, RoleRules.storyStage(Season.Stage.PERFORMING, 0, true));
    }
}
