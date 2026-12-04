package dev.understudy.speech;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Locale;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

class ChatStyleTest {
    private static final List<String> NAMES = List.of("Sam", "Alex", "Jordan");

    @Test
    void habits() {
        ChatStyle.Habits lower = ChatStyle.habits(List.of("hey sam", "ok cool", "where r u??", "brb", "wait??"), NAMES);
        assertTrue(lower.lowercase());
        assertFalse(lower.punctuates());
        assertEquals("??", lower.question());

        ChatStyle.Habits proper = ChatStyle.habits(List.of("Hello there.", "Sam, come here!", "Where are you?", "Okay."), NAMES);
        assertFalse(proper.lowercase());
        assertTrue(proper.punctuates());
        assertTrue(proper.nameFirst());
    }

    @Test
    void readdressed_keepsTheirCasingOfNames() {
        assertEquals(List.of("alex come here"), ChatStyle.readdressed(List.of("sam come here"), NAMES, "Jordan", "Alex"));
        assertEquals(List.of("ALEX GET OVER HERE"), ChatStyle.readdressed(List.of("SAM GET OVER HERE"), NAMES, "Jordan", "Alex"));
        assertEquals(List.of("Come here Alex!"), ChatStyle.readdressed(List.of("Come here Sam!"), NAMES, "Jordan", "Alex"));
        assertEquals(List.of(), ChatStyle.readdressed(List.of("samurai sword"), NAMES, "Jordan", "Alex"), "whole words only");
        assertEquals(List.of(), ChatStyle.readdressed(List.of("im jordan"), NAMES, "Jordan", "Alex"), "never their own name");
    }

    @Test
    void callTemplates_onlyInShapesTheyAlreadyUse() {
        List<String> lower = List.of("sam come here", "lol", "ok");
        ChatStyle.Habits h = ChatStyle.habits(lower, NAMES);
        List<String> t = ChatStyle.callTemplates(List.of("sam come here"), lower, NAMES, "Jordan", "Alex", h);
        assertTrue(t.contains("alex come here"));
        assertTrue(t.contains("alex?"), "lowercase name, their question mark");

        List<String> noNames = List.of("vaa inga", "ok da");
        ChatStyle.Habits h2 = ChatStyle.habits(noNames, NAMES);
        assertEquals(List.of(), ChatStyle.callTemplates(List.of("vaa inga"), noNames, NAMES, "Jordan", "Alex", h2),
                "they never call anyone by name, so nor does it");

        List<String> mixed = List.of("vaa inga", "sam lol", "ok da");
        ChatStyle.Habits h3 = ChatStyle.habits(mixed, NAMES);
        List<String> t3 = ChatStyle.callTemplates(List.of("vaa inga"), mixed, NAMES, "Jordan", "Alex", h3);
        assertEquals(List.of("alex vaa inga"), t3, "their own call, the name where they put names");
    }

    @Test
    void corruption_onlyFromStage2_andOnlyRepeatsOrNames() {
        ChatStyle.Habits h = ChatStyle.habits(List.of("wait for me"), NAMES);
        Random random = new Random(9);
        for (int i = 0; i < 100; i++) assertEquals("wait for me", ChatStyle.corrupt("wait for me", "Alex", 1, h, random));
        int changed = 0;
        for (int i = 0; i < 400; i++) {
            String out = ChatStyle.corrupt("wait for me", "Alex", 3, h, random);
            if (out.equals("wait for me")) continue;
            changed++;
            boolean named = out.equals("alex wait for me") || out.equals("wait for me alex");
            boolean repeated = out.matches("(wait ){2,}wait for me|wait (for ){2,}for me|wait for (me ){2,}me");
            assertTrue(named || repeated, out);
            assertEquals(out.toLowerCase(Locale.ROOT), out);
        }
        assertTrue(changed > 120 && changed < 280, "stage 3 slips about half the time: " + changed);
        assertEquals("wait wait wait", repeatOnly("wait"));
    }

    private static String repeatOnly(String word) {
        ChatStyle.Habits h = ChatStyle.habits(List.of(word), NAMES);
        Random random = new Random(0);
        for (int i = 0; i < 200; i++) {
            String out = ChatStyle.corrupt(word, null, 3, h, random);
            if (!out.equals(word)) return out;
        }
        return word;
    }
}
