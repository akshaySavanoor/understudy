package dev.understudy.data;

import java.util.Locale;

/** How physically dangerous the Understudy is allowed to be. */
public enum Danger {
    /** Creepy only: no traps, no lures, and the finale ends in a bow instead of a hunt. */
    OFF,
    /** Traps and the hunt hurt, but never take a player below one heart. Being caught in the hunt = recast. */
    HURTS,
    /** Traps can kill from round 2 (or when it's angry), and the finale hunt can always kill. */
    LETHAL;

    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    public static Danger parse(String s) {
        return valueOf(s.toUpperCase(Locale.ROOT));
    }
}
