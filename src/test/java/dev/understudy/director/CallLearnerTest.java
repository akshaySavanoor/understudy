package dev.understudy.director;

import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class CallLearnerTest {
    private final UUID sam = UUID.randomUUID();
    private final UUID alex = UUID.randomUUID();
    private final Vec3 cave = new Vec3(100, 40, 100);

    @Test
    void aLineThatBringsSomeoneOverIsLearnedInAnyLanguage() {
        CallLearner learner = new CallLearner();
        learner.onChat(sam, "vaa inga seekiram", "minecraft:overworld", cave, 0, Map.of(alex, new Vec3(160, 64, 100)));
        Map<UUID, Vec3> where = new HashMap<>(Map.of(alex, new Vec3(150, 60, 100)));
        assertTrue(learner.tick(100, CallLearner.ignoringDimension(where::get)).isEmpty(), "still far away");
        where.put(alex, new Vec3(104, 40, 101));
        List<CallLearner.Learned> learned = learner.tick(400, CallLearner.ignoringDimension(where::get));
        assertEquals(List.of(new CallLearner.Learned(sam, "vaa inga seekiram")), learned);
        assertEquals(0, learner.pendingCount(), "learned once, then dropped");
    }

    @Test
    void ordinaryChatIsNotACall() {
        CallLearner learner = new CallLearner();
        learner.onChat(sam, "lol", "minecraft:overworld", cave, 0, Map.of(alex, new Vec3(160, 64, 100)));
        // Alex never comes over.
        assertTrue(learner.tick(600, CallLearner.ignoringDimension(id -> new Vec3(170, 64, 100))).isEmpty());
        // A minute later it expires.
        assertTrue(learner.tick(1300, CallLearner.ignoringDimension(id -> cave)).isEmpty(), "too late to count");
        assertEquals(0, learner.pendingCount());
    }

    @Test
    void someoneAlreadyStandingThereProvesNothing() {
        CallLearner learner = new CallLearner();
        learner.onChat(sam, "ok", "minecraft:overworld", cave, 0, Map.of(alex, new Vec3(103, 40, 100)));
        assertEquals(0, learner.pendingCount(), "nobody was far enough away to be called");
    }

    @Test
    void commandsAndLongMessagesAreIgnored() {
        CallLearner learner = new CallLearner();
        Map<UUID, Vec3> far = Map.of(alex, new Vec3(200, 64, 100));
        learner.onChat(sam, "/tp me", "minecraft:overworld", cave, 0, far);
        learner.onChat(sam, "x".repeat(CallLearner.MAX_LINE_LENGTH + 1), "minecraft:overworld", cave, 0, far);
        assertEquals(0, learner.pendingCount());
    }

    @Test
    void forgettingAPlayerDropsTheirPendingLines() {
        CallLearner learner = new CallLearner();
        learner.onChat(sam, "come", "minecraft:overworld", cave, 0, Map.of(alex, new Vec3(200, 64, 100)));
        learner.forget(sam);
        assertEquals(0, learner.pendingCount());
    }
}
