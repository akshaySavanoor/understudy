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
        m.voiceConsent = true;
        m.addLine("ok da");
        m.addLine("ನಾನು ಬರ್ತೀನಿ");
        for (int i = 0; i < 5; i++) m.addSample("minecraft:overworld", new BlockPos(10, 64, 10));
        m.addSample("minecraft:overworld", new BlockPos(100, 70, -40));
        m.addPlacement("minecraft:oak_planks", "minecraft:overworld", new BlockPos(12, 64, 12));

        CastMember copy = CastMember.load(m.save());
        assertEquals("Sam", copy.name);
        assertTrue(copy.chatConsent && copy.habitsConsent && copy.voiceConsent);
        assertEquals(List.of("ok da", "ನಾನು ಬರ್ತೀನಿ"), copy.lines);
        assertEquals(6, copy.samples);
        assertEquals(2, copy.cells.get("minecraft:overworld").size());
        assertEquals(1, copy.palette.get("minecraft:oak_planks"));
        assertEquals(1, copy.buildSites.size());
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
