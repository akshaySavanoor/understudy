package dev.understudy;

import dev.understudy.data.CastMember;
import dev.understudy.data.PlaybillEntry;
import dev.understudy.data.UnderstudyData;
import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class DataTest {
    @Test
    void castMemberSurvivesSaveAndLoad() {
        CastMember m = new CastMember(UUID.randomUUID(), "Sam");
        m.consentAsked = true;
        m.chatConsent = true;
        m.habitsConsent = true;
        m.addLine("ok da");
        m.addLine("ನಾನು ಬರ್ತೀನಿ");
        for (int i = 0; i < 5; i++) m.addSample("minecraft:overworld", new BlockPos(10, 64, 10));
        m.addSample("minecraft:overworld", new BlockPos(100, 70, -40));
        m.addPlacement("minecraft:oak_planks", "minecraft:overworld", new BlockPos(12, 64, 12));

        CastMember copy = CastMember.load(m.save());
        assertEquals("Sam", copy.name);
        assertTrue(copy.chatConsent && copy.habitsConsent);
        assertEquals(List.of("ok da", "ನಾನು ಬರ್ತೀನಿ"), copy.lines);
        assertEquals(6, copy.samples);
        assertEquals(2, copy.cells.get("minecraft:overworld").size());
        assertEquals(1, copy.palette.get("minecraft:oak_planks"));
        assertEquals(1, copy.buildSites.size());
    }

    @Test
    void newFieldsSurviveSaveAndLoad() {
        CastMember m = new CastMember(UUID.randomUUID(), "Sam");
        m.habitsConsent = true;
        m.playTicks = 72_000;
        m.notesRound = 2;
        assertTrue(m.addCallLine("bro come"));
        assertFalse(m.addCallLine("bro come"), "no duplicates");
        for (int i = 0; i < 40; i++) m.addCallLine("call " + i);
        assertEquals(CastMember.MAX_CALL_LINES, m.callLines.size(), "call lines are capped");

        CastMember copy = CastMember.load(m.save());
        assertEquals(72_000, copy.playTicks);
        assertEquals(2, copy.notesRound);
        assertEquals(m.callLines, copy.callLines);

        copy.forgetLearned();
        assertTrue(copy.callLines.isEmpty(), "forget me also forgets call lines");
    }

    @Test
    void worldSettingsSurviveSaveAndLoad() {
        UnderstudyData data = new UnderstudyData();
        data.danger = dev.understudy.data.Danger.HURTS;
        data.rounds = 5;
        data.endless = true;
        data.season.loss();
        UUID target = UUID.randomUUID();
        data.markLureUsed(target, "vaa inga");
        UUID recast = UUID.randomUUID();
        data.recast.put(recast, new UnderstudyData.Recast("survival", "minecraft:overworld", 1.5, 64, -3));

        net.minecraft.nbt.CompoundTag tag = data.save(new net.minecraft.nbt.CompoundTag(), null);
        UnderstudyData copy = loadData(tag);
        assertEquals(dev.understudy.data.Danger.HURTS, copy.danger);
        assertEquals(5, copy.rounds);
        assertTrue(copy.endless);
        assertEquals(1, copy.season.rage);
        assertTrue(copy.lureUsed(target, "vaa inga"));
        assertFalse(copy.lureUsed(UUID.randomUUID(), "vaa inga"), "used per target, not globally");
        assertEquals(new UnderstudyData.Recast("survival", "minecraft:overworld", 1.5, 64, -3), copy.recast.get(recast));
    }

    @Test
    void basesCoverEveryBuildAndSurviveSaving() {
        dev.understudy.data.Bases b = new dev.understudy.data.Bases();
        String ow = "minecraft:overworld";
        net.minecraft.core.BlockPos home = new net.minecraft.core.BlockPos(100, 64, 100);
        b.add(ow, home, false);
        assertFalse(b.near(ow, home), "one stray block isn't a base");
        b.add(ow, home.east(), false);
        b.add(ow, home.east(2), false);
        b.add(ow, home.east(3), false);
        assertTrue(b.near(ow, home.offset(20, 0, 0)), "a neighbouring chunk is protected too");
        assertFalse(b.near(ow, home.offset(200, 0, 0)));
        assertFalse(b.near("minecraft:the_nether", home));
        net.minecraft.core.BlockPos bed = new net.minecraft.core.BlockPos(-500, 70, 900);
        b.add(ow, bed, true);
        assertTrue(b.near(ow, bed), "one bed or chest is enough");
        dev.understudy.data.Bases copy = dev.understudy.data.Bases.load(b.save());
        assertTrue(copy.near(ow, home));
        assertTrue(copy.near(ow, bed));
        assertEquals(b.size(), copy.size());
    }

    @Test
    void oldWorldsGetSafeDefaults() {
        UnderstudyData copy = loadData(new net.minecraft.nbt.CompoundTag());
        assertEquals(dev.understudy.data.Danger.HURTS, copy.danger);
        assertEquals(3, copy.rounds);
        assertFalse(copy.endless);
        assertEquals(1, copy.season.round);
    }

    /** UnderstudyData.load is private (it's the SavedData factory); reach it the way the game does. */
    private static UnderstudyData loadData(net.minecraft.nbt.CompoundTag tag) {
        try {
            var m = UnderstudyData.class.getDeclaredMethod("load", net.minecraft.nbt.CompoundTag.class,
                    net.minecraft.core.HolderLookup.Provider.class);
            m.setAccessible(true);
            return (UnderstudyData) m.invoke(null, tag, null);
        } catch (ReflectiveOperationException e) {
            throw new AssertionError(e);
        }
    }

    @Test
    void cellsStayCapped() {
        CastMember m = new CastMember(UUID.randomUUID(), "Sam");
        for (int i = 0; i < 2000; i++) m.addSample("minecraft:overworld", new BlockPos(i * 8, 64, 0));
        assertTrue(m.cells.get("minecraft:overworld").size() <= CastMember.MAX_CELLS_PER_DIMENSION);
    }

    @Test
    void anonymiseRemovesNameAndWords() {
        UnderstudyData data = new UnderstudyData();
        CastMember sam = data.member(UUID.randomUUID(), "Sam");
        data.pendingPlaybill.add(sam.id);
        data.addPlaybill(new PlaybillEntry(1, "Sam", List.of("Alex"), List.of("ok da"), 2, "exit"));
        data.addPlaybill(new PlaybillEntry(2, "Alex", List.of("Sam"), List.of("brb"), 0, "approached by Sam"));
        data.addPlaybill(new PlaybillEntry(3, "Jordan", List.of("Alex"), List.of("hi"), 0, "exit"), false);

        data.anonymise(sam);

        String all = data.playbill.toString();
        assertFalse(all.contains("Sam"), all);
        assertFalse(all.contains("ok da"), "Sam's own words must go");
        assertTrue(all.contains("brb"), "other players' lines stay");
        assertFalse(data.pendingPlaybill.contains(sam.id));
        assertEquals(2, data.performancesSinceCurtain, "a non-counting entry must not bring the finale closer");
    }
}
