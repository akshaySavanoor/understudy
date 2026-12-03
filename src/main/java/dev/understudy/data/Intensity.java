package dev.understudy.data;

import java.util.Locale;

/** How often and how early the Understudy performs. */
public enum Intensity {
    //        samples lines cooldownMin chance/check lineTell sceneCooldownMin sceneChance curtainAfter
    SUBTLE(   1200,   20,   120,        0.015,       0.05,    45,              0.03,       12),
    STANDARD( 600,    10,   40,         0.04,        0.15,    15,              0.08,       7),
    CREATOR(  60,     3,    5,          0.25,        0.25,    2,               0.35,       3);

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
    /** Performances (Stand-Ins and scenes) before the next Stand-In becomes the Act IV finale. */
    public final int curtainAfter;

    Intensity(int minSamples, int minLines, int cooldownMinutes, double chancePerCheck, double lineTellChance,
              int sceneCooldownMinutes, double sceneChance, int curtainAfter) {
        this.minSamples = minSamples;
        this.minLines = minLines;
        this.cooldownMillis = cooldownMinutes * 60_000L;
        this.chancePerCheck = chancePerCheck;
        this.lineTellChance = lineTellChance;
        this.sceneCooldownMillis = sceneCooldownMinutes * 60_000L;
        this.sceneChance = sceneChance;
        this.curtainAfter = curtainAfter;
    }

    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    public static Intensity parse(String s) {
        return valueOf(s.toUpperCase(Locale.ROOT));
    }
}
