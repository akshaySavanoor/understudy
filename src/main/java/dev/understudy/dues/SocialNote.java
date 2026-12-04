package dev.understudy.dues;

/** Presence rules shared by the note, debt clock and reroll command. */
final class SocialNote {
    static final long FREE_SWAP_MILLIS = 600_000;

    enum Dawn { NORMAL, DEFER_CHARGE, CUT }

    private SocialNote() {}

    static long offlineSince(long previous, boolean online, long now) {
        if (online) return 0;
        return previous == 0 ? now : previous;
    }

    static boolean freeSwap(long since, long now) {
        return since > 0 && now - since >= FREE_SWAP_MILLIS;
    }

    static Dawn dawn(boolean late, boolean online, boolean reachable) {
        if (late && !online) return Dawn.CUT;
        return reachable ? Dawn.NORMAL : Dawn.DEFER_CHARGE;
    }
}
