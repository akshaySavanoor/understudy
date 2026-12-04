package dev.understudy.dues;

import static org.junit.jupiter.api.Assertions.*;

import java.util.*;
import org.junit.jupiter.api.Test;

class DuesTest {
    @Test void offlinePartnerCannotChargeAtDawnAndIsCutAtTheLateDeadline() {
        assertEquals(SocialNote.Dawn.DEFER_CHARGE, SocialNote.dawn(false, false, false));
        assertEquals(SocialNote.Dawn.CUT, SocialNote.dawn(true, false, false));
    }

    @Test void aReturningPartnerClearsTheAbsenceWithoutCuttingTheNote() {
        long since = SocialNote.offlineSince(0, false, 1000);
        assertEquals(1000, SocialNote.offlineSince(since, false, 3000));
        assertEquals(0, SocialNote.offlineSince(since, true, 4000));
        assertEquals(SocialNote.Dawn.NORMAL, SocialNote.dawn(true, true, true));
        assertEquals(SocialNote.Dawn.DEFER_CHARGE, SocialNote.dawn(false, true, false));
    }

    @Test void freeSwapOpensAtTenRealMinutesAndEndsWhenThePartnerReturns() {
        long since = 12_000;
        assertFalse(SocialNote.freeSwap(since, since + 599_999));
        assertTrue(SocialNote.freeSwap(since, since + 600_000));
        assertFalse(SocialNote.freeSwap(SocialNote.offlineSince(since, true, 700_000), 700_000));
    }

    @Test void dawnDoesNotRepeatAfterAnOperatorRewindsTime() {
        assertFalse(DebtRules.newDawn(Long.MIN_VALUE, 0));
        assertFalse(DebtRules.newDawn(2, 0));
        assertFalse(DebtRules.newDawn(2, 2));
        assertTrue(DebtRules.newDawn(2, 3));
        assertTrue(DebtRules.newDawn(2, 12));
    }

    @Test
    void twoThousandRealCombinationsWithoutRepeatingAnInstruction() {
        Random random = new Random(2814);
        var memory = new TaskGenerator.Memory();
        Set<String> instructions = new HashSet<>(), kinds = new HashSet<>();
        Map<String, Integer> last = new HashMap<>();
        List<String> actions = new ArrayList<>();
        String[] verbs = {
            "mine", "plant", "craft", "smelt", "collect", "cook", "breed", "kill", "fish", "trade", "survive", "ride"};
        for (int day = 0; day < 2000; day++) {
            List<TaskGenerator.Opportunity> context = new ArrayList<>();
            for (int i = 0; i < verbs.length; i++)
                for (int resource = 0; resource < 5; resource++) {
                    if ((day / 7 + i + resource) % 4 == 0)
                        continue;
                    String target = "resource-" + i + "-" + resource;
                    context.add(new TaskGenerator.Opportunity(verbs[i], target, verbs[i] + " {n} " + target,
                        "overworld", 0, 32, 1.0, i % 3, EnumSet.allOf(TaskGenerator.Twist.class)));
                }
            var t = TaskGenerator.draw(context, memory, day, random).orElseThrow();
            assertTrue(instructions.add(t.note()));
            assertTrue(day - last.getOrDefault(t.target(), -10) >= 7);
            assertFalse(actions.subList(Math.max(0, actions.size() - 2), actions.size()).contains(t.action()));
            assertTrue(t.amount() >= 10 && t.amount() <= 25);
            last.put(t.target(), day);
            actions.add(t.action());
            kinds.add(t.action());
            memory.remember(t, day);
        }
        assertTrue(kinds.size() >= 10);
    }
    @Test
    void exhaustedContextYieldsNoImpossibleOrRepeatedTask() {
        var o = new TaskGenerator.Opportunity(
            "reach", "hill", "Reach the hill", "overworld", 12, 1, 1, 0, Set.of(TaskGenerator.Twist.ANY));
        var memory = new TaskGenerator.Memory();
        var rng = new Random(2);
        var t = TaskGenerator.draw(List.of(o), memory, 0, rng).orElseThrow();
        memory.remember(t, 0);
        assertTrue(TaskGenerator.draw(List.of(o), memory, 30, rng).isEmpty());
        assertTrue(TaskGenerator.draw(List.of(), memory, 31, rng).isEmpty());
    }
    @Test
    void debtAndAssignmentBoundaries() {
        assertFalse(DebtRules.offer(2, false, 0));
        assertTrue(DebtRules.offer(-2, true, 0.99));
        assertTrue(DebtRules.offer(0, false, 0.49));
        assertFalse(DebtRules.offer(0, true, 0.20));
        assertEquals(7.5, DebtRules.missed(2, 4));
        assertEquals(100, DebtRules.change(99, 15, 2));
        assertEquals(0, DebtRules.change(10, -15, 1));
        assertEquals(84, DebtRules.change(90, -10, 0.6));
        for (int i = 0; i < 5; i++) assertEquals(i, DebtRules.stage(new int[] {0, 20, 45, 70, 90}[i]));
    }
    @Test
    void oldWorldDefaultsAndNonRepeatingHistoryRoundTrip() {
        var empty = DuesData.load(new net.minecraft.nbt.CompoundTag());
        assertTrue(empty.enabled);
        assertFalse(empty.betrayal);
        var id = UUID.randomUUID();
        var l = empty.of(id);
        l.debt = 81;
        l.bed = true;
        l.chestDim = "minecraft:overworld";
        l.memory.exact.add("old task");
        l.rerolled = true;
        var saved = DuesData.load(empty.save()).of(id);
        assertTrue(saved.memory.exact.contains("old task"));
        assertEquals(81, saved.debt);
        assertTrue(saved.bed && saved.rerolled);
        assertEquals(l.chestDim, saved.chestDim);
    }
}
