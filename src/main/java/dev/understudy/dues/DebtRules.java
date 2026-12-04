package dev.understudy.dues;

/** Standard-intensity values. The director supplies its preset's existing dread-rate multiplier. */
public final class DebtRules {
    public static final int CAP = 100, DAY = 1, NIGHT = 2, MISSED = 15, PAID = 30, LATE = 15, STREAK = 20, FREE = 5;
    private static final int[] THRESHOLDS = {0, 20, 45, 70, 90};
    public static final String[] STAGES = {"Calm", "Restless", "Hungry", "Hunting", "Called to stage"};

    private DebtRules() {}

    public static int stage(double debt) {
        int stage = 0;
        while (stage + 1 < THRESHOLDS.length && debt >= THRESHOLDS[stage + 1]) stage++;
        return stage;
    }

    public static double change(double debt, double points, double rate) {
        return Math.clamp(debt + points * rate, 0, CAP);
    }

    public static double missed(int progress, int goal) {
        return MISSED * (1 - Math.clamp((double) progress / goal, 0, 1));
    }

    static boolean newDawn(long lastDay, long currentDay) {
        return lastDay != Long.MIN_VALUE && currentDay > lastDay;
    }

    public static boolean offer(int run, boolean building, double roll) {
        return run <= -2 || run < 2 && roll < (building ? 0.2 : 0.5);
    }
}
