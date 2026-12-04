package dev.understudy.director;

/** How a finale ended. */
enum Finale {
    /** Danger off: the old ending, a bow and the Curtain. Counts as getting through the round. */
    BOW,
    /** The players beat the hunt with the Spotlight. */
    WIN,
    /** Everyone was recast. */
    LOSS,
    /** The hunt ran out of time (or was cut). */
    DRAW
}
