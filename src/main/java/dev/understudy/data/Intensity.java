package dev.understudy.data;

import java.util.Locale;

/** How often and how early the Understudy performs. */
public enum Intensity {
    //        samples lines cooldownMin chance/check lineTell sceneCooldownMin curtainAfter
    //        rehearsalMin dangerMin trapCooldownMin trapsPerSession minPlayMin
    //        quietSec buildGapSec relaxSec dreadRate sleeplessChance groupPeakGapSec
    //
    // Standard, first session: a small sign at ~10-15 min, the first sighting at ~25-40, the first real scare at ~45-60.
    SUBTLE(   1200,   20,   120,        0.015,       0.05,    45,              12,
              40,           120,       45,             1,              90,
              900,     150,        1500,    0.6,      0.15,           600),
    STANDARD( 600,    10,   40,         0.04,        0.15,    15,              7,
              20,           45,        20,             1,              45,
              420,     90,         720,     1.0,      0.3,            240),
    CREATOR(  60,     3,    5,          0.25,        0.25,    2,               3,
              3,            10,        3,              3,              5,
              90,      30,         240,     2.0,      0.6,            150);

    /** Movement samples (one every 2 s) needed before a cast member can be played. */
    public final int minSamples;
    /** Public chat lines needed before the stand-in talks in the member's style. */
    public final int minLines;
    public final long cooldownMillis;
    /** Chance per 30-second check that a stand-in starts when everything else allows it. */
    public final double chancePerCheck;
    /** Chance the stand-in answers a question with its signature tell, "line?". */
    public final double lineTellChance;
    /** How long a caught scene keeps the Understudy away. */
    public final long sceneCooldownMillis;
    /** Performances (Stand-Ins and scenes) before the next Stand-In becomes the finale. */
    public final int curtainAfter;
    /** Minutes of play at the start of round 1 with only small signs (steps, a knock, a torch going out). */
    public final int rehearsalMinutes;
    /** Minutes of play from the start of round 1 before traps, lures and the worst scares unlock. */
    public final int dangerMinutes;
    /** Minimum gap between traps/lures on the same player. */
    public final long trapCooldownMillis;
    /** Dangerous traps (floor collapses) per player per play session. */
    public final int trapsPerSession;
    /** A player must have played this long on the world before anything can hurt them. */
    public final long minPlayTicks;
    /** Tension director: the shortest quiet stretch before small things start happening. */
    public final long quietTicks;
    /** Tension director: time between small scares while tension builds. */
    public final long buildGapTicks;
    /** Tension director: the silence after a big scare. */
    public final long relaxTicks;
    /** How fast dread rises when you're alone, in the dark, underground... */
    public final double dreadRate;
    /** Chance a player can't sleep on a given night (from round 1, after rehearsal). */
    public final double sleeplessChance;
    /** At most one big scare for the whole group in this long, so four players don't get four in a row. */
    public final long groupPeakGapTicks;

    Intensity(int minSamples, int minLines, int cooldownMinutes, double chancePerCheck, double lineTellChance,
              int sceneCooldownMinutes, int curtainAfter,
              int rehearsalMinutes, int dangerMinutes, int trapCooldownMinutes, int trapsPerSession, int minPlayMinutes,
              int quietSeconds, int buildGapSeconds, int relaxSeconds, double dreadRate, double sleeplessChance,
              int groupPeakGapSeconds) {
        this.minSamples = minSamples;
        this.minLines = minLines;
        this.cooldownMillis = cooldownMinutes * 60_000L;
        this.chancePerCheck = chancePerCheck;
        this.lineTellChance = lineTellChance;
        this.sceneCooldownMillis = sceneCooldownMinutes * 60_000L;
        this.curtainAfter = curtainAfter;
        this.rehearsalMinutes = rehearsalMinutes;
        this.dangerMinutes = dangerMinutes;
        this.trapCooldownMillis = trapCooldownMinutes * 60_000L;
        this.trapsPerSession = trapsPerSession;
        this.minPlayTicks = minPlayMinutes * 60L * 20L;
        this.quietTicks = quietSeconds * 20L;
        this.buildGapTicks = buildGapSeconds * 20L;
        this.relaxTicks = relaxSeconds * 20L;
        this.dreadRate = dreadRate;
        this.sleeplessChance = sleeplessChance;
        this.groupPeakGapTicks = groupPeakGapSeconds * 20L;
    }

    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    public static Intensity parse(String s) {
        return valueOf(s.toUpperCase(Locale.ROOT));
    }
}
