package dev.understudy.data;

import java.util.Locale;

/** How often and how early the Understudy performs. */
public enum Intensity {
    //        samples lines cooldownMin chance/check lineTell sceneCooldownMin curtainAfter
    //        rehearsalDays trapDelayDays trapCooldownMin trapsPerSession minPlayMin
    //        quietSec buildGapSec relaxSec dreadRate sleeplessChance bedTheftChance
    SUBTLE(   1200,   20,   120,        0.015,       0.05,    45,              12,
              5,            3,            45,             1,              90,
              900,     150,        1500,    0.6,      0.15,           0.05),
    STANDARD( 600,    10,   40,         0.04,        0.15,    15,              7,
              3,            2,            20,             1,              60,
              420,     90,         720,     1.0,      0.3,            0.12),
    CREATOR(  60,     3,    5,          0.25,        0.25,    2,               3,
              0,            0,            3,              3,              5,
              40,      20,         60,      3.0,      0.85,           0.5);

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
    /** Chance per night that a player's bed goes missing (dangerous stage only). */
    public final double bedTheftChance;

    Intensity(int minSamples, int minLines, int cooldownMinutes, double chancePerCheck, double lineTellChance,
              int sceneCooldownMinutes, int curtainAfter,
              int rehearsalDays, int trapDelayDays, int trapCooldownMinutes, int trapsPerSession, int minPlayMinutes,
              int quietSeconds, int buildGapSeconds, int relaxSeconds, double dreadRate, double sleeplessChance,
              double bedTheftChance) {
        this.minSamples = minSamples;
        this.minLines = minLines;
        this.cooldownMillis = cooldownMinutes * 60_000L;
        this.chancePerCheck = chancePerCheck;
        this.lineTellChance = lineTellChance;
        this.sceneCooldownMillis = sceneCooldownMinutes * 60_000L;
        this.curtainAfter = curtainAfter;
        this.rehearsalDays = rehearsalDays;
        this.trapDelayDays = trapDelayDays;
        this.trapCooldownMillis = trapCooldownMinutes * 60_000L;
        this.trapsPerSession = trapsPerSession;
        this.minPlayTicks = minPlayMinutes * 60L * 20L;
        this.quietTicks = quietSeconds * 20L;
        this.buildGapTicks = buildGapSeconds * 20L;
        this.relaxTicks = relaxSeconds * 20L;
        this.dreadRate = dreadRate;
        this.sleeplessChance = sleeplessChance;
        this.bedTheftChance = bedTheftChance;
    }

    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    public static Intensity parse(String s) {
        return valueOf(s.toUpperCase(Locale.ROOT));
    }
}
