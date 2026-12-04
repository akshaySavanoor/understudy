package dev.understudy.data;

import java.util.Locale;

/** How often and how early the Understudy performs. */
public enum Intensity {
    //        samples lines cooldownMin chance/check lineTell sceneCooldownMin sceneChance curtainAfter
    //        rehearsalDays trapDelayDays trapCooldownMin trapsPerSession minPlayMin hauntChance
    SUBTLE(   1200,   20,   120,        0.015,       0.05,    45,              0.03,       12,
              5,            3,            45,             1,              90,        0.04),
    STANDARD( 600,    10,   40,         0.04,        0.15,    15,              0.08,       7,
              3,            2,            20,             1,              60,        0.08),
    CREATOR(  60,     3,    5,          0.25,        0.25,    2,               0.35,       3,
              0,            0,            3,              3,              5,         0.35);

    /** Movement samples (one every 2 s) needed before a cast member can be played. */
    public final int minSamples;
    /** Public chat lines needed before the stand-in talks in the member's style. */
    public final int minLines;
    public final long cooldownMillis;
    /** Chance per 30-second check that a stand-in starts when everything else allows it. */
    public final double chancePerCheck;
    /** Chance the stand-in answers a question with its signature tell, "line?". */
    public final double lineTellChance;
    /** Minimum gap between per-viewer scenes (Act III). */
    public final long sceneCooldownMillis;
    /** Chance per 30-second check that a per-viewer scene starts. */
    public final double sceneChance;
    /** Performances (Stand-Ins and scenes) before the next Stand-In becomes the finale. */
    public final int curtainAfter;
    /** In-game days at the start of round 1 where it only learns (like From The Fog's 3-day start). */
    public final int rehearsalDays;
    /** Extra days after rehearsal before traps and lures unlock (round 1 only). */
    public final int trapDelayDays;
    /** Minimum gap between traps/lures on the same player. */
    public final long trapCooldownMillis;
    /** Dangerous traps (floor collapses) per player per play session. */
    public final int trapsPerSession;
    /** A player must have played this long on the world before anything can hurt them. */
    public final long minPlayTicks;
    /** Chance per 30-second check that a trap, lure or echo starts for a lone player. */
    public final double hauntChance;

    Intensity(int minSamples, int minLines, int cooldownMinutes, double chancePerCheck, double lineTellChance,
              int sceneCooldownMinutes, double sceneChance, int curtainAfter,
              int rehearsalDays, int trapDelayDays, int trapCooldownMinutes, int trapsPerSession, int minPlayMinutes,
              double hauntChance) {
        this.minSamples = minSamples;
        this.minLines = minLines;
        this.cooldownMillis = cooldownMinutes * 60_000L;
        this.chancePerCheck = chancePerCheck;
        this.lineTellChance = lineTellChance;
        this.sceneCooldownMillis = sceneCooldownMinutes * 60_000L;
        this.sceneChance = sceneChance;
        this.curtainAfter = curtainAfter;
        this.rehearsalDays = rehearsalDays;
        this.trapDelayDays = trapDelayDays;
        this.trapCooldownMillis = trapCooldownMinutes * 60_000L;
        this.trapsPerSession = trapsPerSession;
        this.minPlayTicks = minPlayMinutes * 60L * 20L;
        this.hauntChance = hauntChance;
    }

    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    public static Intensity parse(String s) {
        return valueOf(s.toUpperCase(Locale.ROOT));
    }
}
