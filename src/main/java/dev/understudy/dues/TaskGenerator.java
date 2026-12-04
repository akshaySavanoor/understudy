package dev.understudy.dues;

import java.util.*;
import java.util.random.RandomGenerator;

/** The adapter offers witnessed opportunities; no registry objects or world queries enter the draw. */
public final class TaskGenerator {
    public enum Twist {
        ANY(""),
        NIGHT("at night"),
        AWAKE("without sleeping tonight"),
        DARK("without placing torches"),
        BARE("without armour"),
        ALONE("with nobody within 48 blocks"),
        WOOD("using wooden tools"),
        UNSEEN("out of your friends' sight"),
        RAIN("in the rain"),
        DAY("before dusk"),
        LIFE("in one life"),
        BELOW("underground"),
        FAST("without eating"),
        WATCH("while it watches");
        public final String words;
        Twist(String words) {
            this.words = words;
        }
    }

    public record Opportunity(String action, String target, String label, String dimension, long place, int available,
        double perMinute, int affinity, Set<Twist> twists) {}
    public record Task(
        String action, String target, String label, String dimension, long place, int amount, Twist twist) {
        public boolean social() { return target.startsWith("friend/"); }
        public String identity() {
            return action + "|" + target + "|" + amount + "|" + twist;
        }
        public String note() {
            return label.replace("{n}", Integer.toString(amount)) + (twist == Twist.ANY ? "" : " " + twist.words) + ".";
        }
    }

    public static final class Memory {
        public transient Set<String> exact = new HashSet<>();
        final List<String> actions = new ArrayList<>();
        final Map<String, Long> targets = new HashMap<>();
        public void remember(Task t, long day) {
            exact.add(t.identity());
            actions.add(t.action);
            if (actions.size() > 2)
                actions.removeFirst();
            targets.entrySet().removeIf(e -> e.getValue() <= day - 7);
            targets.put(t.target, day);
        }
    }

    static double rate(double fallback, int previousActions, double minutesPlayed) {
        if (previousActions == 0 || minutesPlayed < 10)
            return fallback;
        return Math.clamp(3 * previousActions / minutesPlayed, fallback * 0.6, fallback * 1.6);
    }

    static int affinity(
        boolean newAdvancement, boolean suitsStage, boolean groupAlreadyDoing, int armour, boolean combat) {
        return (newAdvancement ? 2 : 0) + (suitsStage ? 1 : 0) - (groupAlreadyDoing ? 2 : 0)
            + (combat && armour >= 10 ? 1 : 0);
    }

    private record Choice(Task task, double score) {}

    public static Optional<Task> draw(Collection<Opportunity> options, Memory memory, long day, RandomGenerator rng) {
        PriorityQueue<Choice> best = new PriorityQueue<>(Comparator.comparingDouble(Choice::score));
        for (Opportunity o : options) {
            if (o.available < 1 || memory.actions.contains(o.action)
                || memory.targets.getOrDefault(o.target, Long.MIN_VALUE) > day - 7)
                continue;
            int min = Math.clamp(Math.round(10 * o.perMinute), 1, o.available);
            int max = Math.clamp(Math.round(25 * o.perMinute), min, o.available);
            List<Twist> twists = List.copyOf(o.twists);
            int sizes = max - min + 1, combinations = sizes * twists.size();
            if (combinations == 0)
                continue;
            int start = rng.nextInt(combinations);
            // Each opportunity gets one ticket, regardless of how many achievable quantities it has.
            for (int offset = 0; offset < combinations; offset++) {
                int k = (start + offset) % combinations;
                Task t =
                    new Task(o.action, o.target, o.label, o.dimension, o.place, min + k % sizes, twists.get(k / sizes));
                if (memory.exact.contains(t.identity()))
                    continue;
                Choice c = new Choice(t, o.affinity + rng.nextDouble(8));
                if (best.size() < 8)
                    best.add(c);
                else if (c.score > best.peek().score) {
                    best.poll();
                    best.add(c);
                }
                break;
            }
        }
        if (best.isEmpty())
            return Optional.empty();
        List<Choice> choices = List.copyOf(best);
        double ticket = rng.nextDouble(choices.stream().mapToDouble(c -> Math.max(1, c.score)).sum());
        for (Choice c : choices)
            if ((ticket -= Math.max(1, c.score)) <= 0)
                return Optional.of(c.task);
        return Optional.of(choices.getLast().task);
    }
}
