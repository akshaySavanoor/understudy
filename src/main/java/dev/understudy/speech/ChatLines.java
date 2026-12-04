package dev.understudy.speech;

import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.random.RandomGenerator;

/**
 * Picks what a cast member "says" in fake chat: their own unheard lines first, then a template addressed to a
 * listener, then (last resort) a line some listener saw before but never got replayed. Null means stay silent.
 */
public final class ChatLines {
    private ChatLines() {}

    /** One distinct learned line and its ledger. */
    public record Line(String text, HeardRecord ledger) implements ReplayPicker.Candidate {
        @Override public LineRole role() { return ledger.role; }
        @Override public boolean heardBy(UUID listener) { return ledger.heardBy(listener); }
        @Override public boolean playedTo(UUID listener) { return ledger.playedTo(listener); }
    }

    /**
     * @param verbatim true if {@code text} is a learned line (ledger keyed by text); false for a template
     * @param addressed the listener this is aimed at, for templates and chat corruption
     */
    public record Choice(String text, boolean verbatim, @Nullable String addressed) {}

    @FunctionalInterface
    public interface TemplateLedger {
        boolean playedTo(String text, UUID listener);
    }

    /**
     * @param listeners who will see it (id → name), never including the speaker
     * @param knownNames every player name the server knows (to spot "sam come here" style lines)
     */
    @Nullable
    public static Choice choose(List<Line> lines, Map<UUID, String> listeners, LineRole wanted,
                                Collection<String> knownNames, String selfName, TemplateLedger templates,
                                RandomGenerator random) {
        if (listeners.isEmpty() || lines.isEmpty()) return null;
        List<UUID> ids = new ArrayList<>(listeners.keySet());
        String addressed = listeners.get(ids.get(random.nextInt(ids.size())));

        Line strict = ReplayPicker.pick(lines, ids, wanted, false, random);
        if (strict != null) return new Choice(strict.text(), true, addressed);

        Set<String> verbatim = new HashSet<>();
        List<String> all = new ArrayList<>();
        List<String> calls = new ArrayList<>();
        List<String> roleLines = new ArrayList<>();
        List<String> general = new ArrayList<>();
        for (Line l : lines) {
            verbatim.add(l.text());
            all.add(l.text());
            if (l.role() == LineRole.CALL) calls.add(l.text());
            if (l.role() == wanted) roleLines.add(l.text());
            if (l.role() == LineRole.GENERAL) general.add(l.text());
        }
        ChatStyle.Habits habits = ChatStyle.habits(all, knownNames);
        List<String> options = wanted == LineRole.CALL
                ? ChatStyle.callTemplates(calls, all, knownNames, selfName, addressed, habits)
                : ChatStyle.readdressed(roleLines, knownNames, selfName, addressed);
        if (options.isEmpty() && wanted != LineRole.GENERAL && wanted != LineRole.CALL) {
            options = ChatStyle.readdressed(general, knownNames, selfName, addressed);
        }
        List<String> fresh = new ArrayList<>();
        for (String t : options) {
            if (verbatim.contains(t)) continue;
            boolean played = false;
            for (UUID id : ids) if (templates.playedTo(t, id)) played = true;
            if (!played) fresh.add(t);
        }
        if (!fresh.isEmpty()) return new Choice(fresh.get(random.nextInt(fresh.size())), false, addressed);

        Line relaxed = ReplayPicker.pick(lines, ids, wanted, true, random);
        return relaxed == null ? null : new Choice(relaxed.text(), true, addressed);
    }
}
