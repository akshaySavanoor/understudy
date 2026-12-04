package dev.understudy.speech;

import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.random.RandomGenerator;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * A player's chat habits (casing, end punctuation, where they put a friend's name) and the few templates built only
 * from their own lines. It never strings words together into new sentences: everything said in a real friend's name is
 * either their own line, or their own line addressed to someone else.
 */
public final class ChatStyle {
    private ChatStyle() {}

    /**
     * @param lowercase they (almost) never use capitals
     * @param uppercase they (almost) always shout
     * @param punctuates they often end lines with . or !
     * @param question how they end a question ("?", "??", ...)
     * @param nameFirst when they address someone, the name usually comes first ("sam come" rather than "come sam")
     */
    public record Habits(boolean lowercase, boolean uppercase, boolean punctuates, String question, boolean nameFirst) {}

    public static Habits habits(Collection<String> lines, Collection<String> knownNames) {
        int withLetters = 0, lower = 0, upper = 0, punctuated = 0, total = 0, nameFirst = 0, nameLater = 0;
        Map<String, Integer> questions = new HashMap<>();
        for (String raw : lines) {
            String line = raw.strip();
            if (line.isEmpty()) continue;
            total++;
            if (line.chars().anyMatch(Character::isLetter)) {
                withLetters++;
                if (line.equals(line.toLowerCase(Locale.ROOT))) lower++;
                else if (line.equals(line.toUpperCase(Locale.ROOT))) upper++;
            }
            char last = line.charAt(line.length() - 1);
            if (last == '.' || last == '!') punctuated++;
            Matcher q = Pattern.compile("\\?+$").matcher(line);
            if (q.find()) questions.merge(q.group(), 1, Integer::sum);
            for (String name : knownNames) {
                Matcher m = namePattern(name).matcher(line);
                if (!m.find()) continue;
                if (m.start() == 0) nameFirst++; else nameLater++;
                break;
            }
        }
        String question = questions.entrySet().stream().max(Map.Entry.comparingByValue()).map(Map.Entry::getKey).orElse("?");
        return new Habits(withLetters > 0 && lower * 10 >= withLetters * 7,
                withLetters > 0 && upper * 10 >= withLetters * 7,
                total > 0 && punctuated * 10 >= total * 3,
                question, nameFirst >= nameLater);
    }

    /** A name written the way this player writes things. */
    public static String styleName(String name, Habits h) {
        if (h.lowercase()) return name.toLowerCase(Locale.ROOT);
        if (h.uppercase()) return name.toUpperCase(Locale.ROOT);
        return name;
    }

    /** Whole-word, any case. Minecraft names are letters, digits and underscores. */
    public static Pattern namePattern(String name) {
        return Pattern.compile("(?<![\\p{L}\\p{N}_])" + Pattern.quote(name) + "(?![\\p{L}\\p{N}_])",
                Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    }

    public static boolean mentions(String line, String name) {
        return namePattern(name).matcher(line).find();
    }

    /**
     * Their own lines that address another player by name, re-addressed to {@code listener}: "sam come here" becomes
     * "alex come here", with the name cased the way they cased it.
     */
    public static List<String> readdressed(Collection<String> sources, Collection<String> knownNames, String selfName,
                                           String listener) {
        Set<String> out = new LinkedHashSet<>();
        for (String line : sources) {
            for (String name : knownNames) {
                if (name.length() < 3 || name.equalsIgnoreCase(selfName) || name.equalsIgnoreCase(listener)) continue;
                Matcher m = namePattern(name).matcher(line);
                if (!m.find()) continue;
                m.reset();
                StringBuilder sb = new StringBuilder();
                while (m.find()) m.appendReplacement(sb, Matcher.quoteReplacement(caseLike(m.group(), listener)));
                m.appendTail(sb);
                out.add(sb.toString());
            }
        }
        return new ArrayList<>(out);
    }

    /**
     * Calls to {@code listener}, only in the shape this player already calls people:
     * <ul>
     *   <li>their own name-addressed calls, re-addressed ("sam come" → "alex come")</li>
     *   <li>"{listener}?" (with their own question mark habit) if they call people by name</li>
     *   <li>their own short nameless call with the listener's name where they usually put names ("alex vaa inga")</li>
     * </ul>
     */
    public static List<String> callTemplates(Collection<String> callLines, Collection<String> allLines,
                                             Collection<String> knownNames, String selfName, String listener, Habits h) {
        Set<String> out = new LinkedHashSet<>(readdressed(callLines, knownNames, selfName, listener));
        boolean callsByName = callLines.stream().anyMatch(l -> mentionsAnyone(l, knownNames, selfName));
        boolean usesNames = callsByName || allLines.stream().anyMatch(l -> mentionsAnyone(l, knownNames, selfName));
        String name = styleName(listener, h);
        if (callsByName) out.add(name + h.question());
        if (usesNames) {
            for (String call : callLines) {
                if (mentionsAnyone(call, knownNames, selfName) || call.strip().split("\\s+").length > 3) continue;
                out.add(h.nameFirst() ? name + " " + call.strip() : withBeforeEnd(call.strip(), " " + name));
            }
        }
        return new ArrayList<>(out);
    }

    /**
     * Story stage 2+: now and then the line slips. It says the listener's own name, or gets stuck on a word
     * ("wait wait wait").
     */
    public static String corrupt(String line, @Nullable String listener, int stage, Habits h, RandomGenerator random) {
        if (stage < 2 || line.isBlank()) return line;
        if (random.nextFloat() >= (stage >= 3 ? 0.5F : 0.3F)) return line;
        if (listener != null && !mentions(line, listener) && random.nextBoolean()) {
            String name = styleName(listener, h);
            return random.nextBoolean() ? name + " " + line : withBeforeEnd(line, " " + name);
        }
        String[] words = line.strip().split("\\s+");
        List<Integer> shortWords = new ArrayList<>();
        for (int i = 0; i < words.length; i++) {
            if (words[i].length() <= 6 && words[i].chars().anyMatch(Character::isLetterOrDigit)) shortWords.add(i);
        }
        int at = shortWords.isEmpty() ? random.nextInt(words.length) : shortWords.get(random.nextInt(shortWords.size()));
        String word = words[at].replaceAll("[.!?,]+$", "");
        if (word.isEmpty()) return line;
        int times = stage >= 3 ? 3 : 2 + random.nextInt(2);
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < words.length; i++) {
            if (!out.isEmpty()) out.append(' ');
            if (i == at) {
                for (int k = 1; k < times; k++) out.append(word).append(' ');
            }
            out.append(words[i]);
        }
        return out.toString();
    }

    private static boolean mentionsAnyone(String line, Collection<String> knownNames, String selfName) {
        for (String n : knownNames) {
            if (n.length() >= 3 && !n.equalsIgnoreCase(selfName) && mentions(line, n)) return true;
        }
        return false;
    }

    /** Appends {@code suffix} before any end punctuation: ("come here!", " alex") → "come here alex!". */
    private static String withBeforeEnd(String line, String suffix) {
        Matcher m = Pattern.compile("[.!?]+$").matcher(line);
        if (m.find()) return line.substring(0, m.start()) + suffix + m.group();
        return line + suffix;
    }

    private static String caseLike(String original, String name) {
        boolean hasLetters = original.chars().anyMatch(Character::isLetter);
        if (hasLetters && original.equals(original.toLowerCase(Locale.ROOT))) return name.toLowerCase(Locale.ROOT);
        if (hasLetters && original.length() > 1 && original.equals(original.toUpperCase(Locale.ROOT))) {
            return name.toUpperCase(Locale.ROOT);
        }
        return name;
    }
}
