package dev.understudy;

import dev.understudy.director.ChatStyle;
import net.minecraft.util.RandomSource;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class ChatStyleTest {
    private static Set<String> vocabulary(List<String> corpus) {
        Set<String> words = new HashSet<>();
        for (String line : corpus) words.addAll(Arrays.asList(line.toLowerCase(Locale.ROOT).trim().split("\\s+")));
        return words;
    }

    @Test
    void onlyUsesThePlayersOwnWords_anyLanguage() {
        List<String> corpus = List.of(
                "bro nanu barthini wait", "ok da", "kya kar raha hai", "wru", "brb food",
                "ನಾನು ಬರ್ತೀನಿ", "ಏನು ಮಾಡ್ತಿದ್ದೀಯ", "nanu base alli idini", "wait bro", "lol ok");
        Set<String> vocab = vocabulary(corpus);
        RandomSource random = RandomSource.create(42);
        for (int i = 0; i < 500; i++) {
            String out = ChatStyle.generate(corpus, random);
            for (String word : out.split("\\s+")) {
                assertTrue(vocab.contains(word.toLowerCase(Locale.ROOT)), "invented word '" + word + "' in: " + out);
            }
        }
    }

    @Test
    void keepsLowercaseHabit() {
        List<String> corpus = List.of("hey whats up", "ok cool", "wait for me", "where r u", "brb");
        RandomSource random = RandomSource.create(1);
        for (int i = 0; i < 200; i++) {
            String out = ChatStyle.generate(corpus, random);
            assertEquals(out.toLowerCase(Locale.ROOT), out);
        }
    }

    @Test
    void repliesMostlyReuseShortLines() {
        List<String> corpus = List.of("ok da", "wait", "this is a much longer sentence about the base", "brb", "another long line here ok");
        RandomSource random = RandomSource.create(7);
        int verbatimShort = 0;
        for (int i = 0; i < 1000; i++) {
            String out = ChatStyle.reply(corpus, random);
            if (out.equals("ok da") || out.equals("wait") || out.equals("brb")) verbatimShort++;
        }
        assertTrue(verbatimShort > 450, "short-line replies: " + verbatimShort);
    }

    @Test
    void emptyCorpusGivesTheTell() {
        assertEquals("line?", ChatStyle.generate(List.of(), RandomSource.create(0)));
        assertEquals("line?", ChatStyle.reply(List.of(), RandomSource.create(0)));
    }
}
