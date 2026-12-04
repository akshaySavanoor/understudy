package dev.understudy.speech;

import dev.understudy.data.CastMember;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class ChatLinesTest {
    private static final List<String> NAMES = List.of("Sam", "Alex", "Jordan");
    private final UUID alex = UUID.randomUUID(), jordan = UUID.randomUUID();

    private ChatLines.Choice choose(CastMember m, Map<UUID, String> listeners, LineRole role, Random random) {
        ChatLines.Choice c = ChatLines.choose(m.chatLines(), listeners, role, NAMES, m.name, m::templatePlayedTo, random);
        if (c != null) m.markPlayed(c.text(), listeners.keySet());
        return c;
    }

    @Test
    void unheardVerbatimFirst_thenTemplates_thenHeard_thenSilence() {
        CastMember sam = new CastMember(UUID.randomUUID(), "Sam");
        sam.addLine("jordan come here", LineRole.GENERAL, Set.of(alex));   // Alex saw this one
        sam.addLine("ok", LineRole.GENERAL, Set.of());                     // said while Alex was offline
        sam.addCallLine("jordan come here");
        Map<UUID, String> toAlex = Map.of(alex, "Alex");
        Random random = new Random(1);

        ChatLines.Choice first = choose(sam, toAlex, LineRole.GENERAL, random);
        assertEquals(new ChatLines.Choice("ok", true, "Alex"), first);

        ChatLines.Choice call = choose(sam, toAlex, LineRole.CALL, random);
        assertNotNull(call);
        assertFalse(call.verbatim(), "Alex saw the real call, so it re-addresses it instead");
        assertTrue(Set.of("alex come here", "alex?").contains(call.text()), call.text());

        Set<String> said = new HashSet<>(Set.of(call.text()));
        ChatLines.Choice c;
        while ((c = choose(sam, toAlex, LineRole.CALL, random)) != null) assertTrue(said.add(c.text()), "repeat: " + c.text());
        assertTrue(said.contains("jordan come here"), "the heard original is the very last resort");
        assertNull(choose(sam, toAlex, LineRole.CALL, random), "silence beats a repeat");
        assertNotNull(choose(sam, Map.of(jordan, "Jordan"), LineRole.CALL, random), "Jordan hasn't had any of these");
    }

    @Test
    void roleLinesBeforeGeneral() {
        CastMember sam = new CastMember(UUID.randomUUID(), "Sam");
        sam.addLine("lol", LineRole.GENERAL, Set.of());
        sam.addLine("RUN", LineRole.DANGER, Set.of());
        Random random = new Random(2);
        assertEquals("RUN", choose(sam, Map.of(alex, "Alex"), LineRole.DANGER, random).text());
        assertEquals("lol", choose(sam, Map.of(alex, "Alex"), LineRole.DANGER, random).text());
        assertNull(choose(sam, Map.of(alex, "Alex"), LineRole.DANGER, random));
    }

    @Test
    void ledgerAndTemplatesSurviveNbt_andOldSavesStillLoad() {
        CastMember sam = new CastMember(UUID.randomUUID(), "Sam");
        sam.chatConsent = true;
        sam.voiceSelfOnly = true;
        sam.addLine("hi all", LineRole.GREETING, Set.of(alex));
        sam.addLine("plain");
        sam.addCallLine("jordan come");
        sam.markPlayed("hi all", Set.of(jordan));
        sam.markPlayed("alex come", Set.of(jordan));

        CastMember copy = CastMember.load(sam.save());
        assertTrue(copy.voiceSelfOnly);
        assertEquals(List.of("hi all", "plain"), copy.lines);
        assertEquals(LineRole.GREETING, copy.lineLedger.get("hi all").role);
        assertTrue(copy.lineLedger.get("hi all").heard.contains(alex));
        assertTrue(copy.lineLedger.get("hi all").played.contains(jordan));
        assertEquals(LineRole.CALL, copy.lineLedger.get("jordan come").role);
        assertTrue(copy.templatePlayedTo("alex come", jordan));

        var old = sam.save();
        old.remove("lineLedger");
        old.remove("templatePlays");
        old.remove("voiceSelf");
        CastMember legacy = CastMember.load(old);
        assertEquals(List.of("hi all", "plain"), legacy.lines);
        assertFalse(legacy.voiceSelfOnly);
        for (ChatLines.Line l : legacy.chatLines()) {
            assertEquals(l.text().equals("jordan come") ? LineRole.CALL : LineRole.GENERAL, l.role());
            assertFalse(l.heardBy(alex));
        }
    }

    @Test
    void trimmedLinesLoseTheirLedger() {
        CastMember sam = new CastMember(UUID.randomUUID(), "Sam");
        sam.addLine("first", LineRole.DANGER, Set.of(alex));
        for (int i = 0; i < CastMember.MAX_LINES; i++) sam.addLine("line " + i, LineRole.GENERAL, Set.of());
        assertFalse(sam.lines.contains("first"));
        assertFalse(sam.lineLedger.containsKey("first"));
    }
}
