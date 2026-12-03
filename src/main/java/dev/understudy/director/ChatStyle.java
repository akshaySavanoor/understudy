package dev.understudy.director;

import net.minecraft.util.RandomSource;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * A tiny per-player word chain trained on that player's public chat. No AI and no network:
 * it only recombines words the player actually typed, then copies their casing and punctuation habits.
 */
public final class ChatStyle {
    private static final String END = "\u0000";

    private ChatStyle() {}

    public static String generate(List<String> corpus, RandomSource random) {
        if (corpus.isEmpty()) return "line?";
        Map<String, List<String>> next = new HashMap<>();
        List<String> starts = new ArrayList<>();
        int lowercase = 0, punctuated = 0, totalWords = 0;

        for (String line : corpus) {
            String[] words = line.trim().split("\\s+");
            if (words.length == 0 || words[0].isEmpty()) continue;
            totalWords += words.length;
            if (line.equals(line.toLowerCase(Locale.ROOT))) lowercase++;
            char last = line.charAt(line.length() - 1);
            if (last == '.' || last == '!' || last == '?') punctuated++;
            starts.add(words[0]);
            for (int i = 0; i < words.length; i++) {
                String key = key(words[i]);
                next.computeIfAbsent(key, k -> new ArrayList<>()).add(i + 1 < words.length ? words[i + 1] : END);
            }
        }
        if (starts.isEmpty()) return "line?";

        int avgWords = Math.max(2, totalWords / starts.size());
        int maxWords = Math.max(3, (int) Math.ceil(avgWords * 1.5));

        StringBuilder out = new StringBuilder();
        String word = starts.get(random.nextInt(starts.size()));
        for (int i = 0; i < maxWords && !word.equals(END); i++) {
            if (!out.isEmpty()) out.append(' ');
            out.append(word);
            List<String> options = next.get(key(word));
            if (options == null || options.isEmpty()) break;
            word = options.get(random.nextInt(options.size()));
        }

        String result = out.toString();
        if (lowercase * 10 >= starts.size() * 7) result = result.toLowerCase(Locale.ROOT);
        if (punctuated * 10 < starts.size() * 3) result = result.replaceAll("[.!]+$", "");
        return result.isBlank() ? "line?" : result;
    }

    /**
     * A reply in the player's voice. Mostly reuses their own short lines ("ok", "wait", "brb", "ok da"),
     * which read naturally in any language or slang, and otherwise recombines their words.
     */
    public static String reply(List<String> corpus, RandomSource random) {
        List<String> shortLines = corpus.stream()
                .filter(l -> l.length() <= 24 && l.trim().split("\\s+").length <= 4)
                .toList();
        if (!shortLines.isEmpty() && random.nextFloat() < 0.6F) {
            return shortLines.get(random.nextInt(shortLines.size()));
        }
        return generate(corpus, random);
    }

    private static String key(String word) {
        return word.toLowerCase(Locale.ROOT);
    }
}
