package dev.understudy.data;

import java.util.Locale;

/** How physically dangerous the Understudy is allowed to be. */
public enum Danger {
    /** Creepy only: no traps, no lures. The Unmasking still comes, but nothing takes you below one heart. */
    OFF,
    /** Traps hurt but never kill. In the Unmasking a would-be death is a blackout (your things go in a chest). */
    HURTS,
    /** Traps can kill once the world has had its first Unmasking. The Unmasking itself still never kills. */
    LETHAL;

    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    public static Danger parse(String s) {
        return valueOf(s.toUpperCase(Locale.ROOT));
    }
}
