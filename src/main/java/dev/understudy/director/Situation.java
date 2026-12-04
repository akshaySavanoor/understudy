package dev.understudy.director;

import dev.understudy.data.Danger;
import dev.understudy.data.Season;

/**
 * One player's moment, as the tension director sees it. Plain data, so the rules that read it can be tested
 * without a server. The first group is cheap and is sensed every second. The rest is only looked up when it's
 * time to choose a scare.
 */
final class Situation {
    // ---- sensed every second
    /** Nobody within 48 blocks: nobody can confirm what they saw. */
    boolean alone;
    /** Someone within 16 blocks. */
    boolean friendClose;
    /** Another cast member is right here with them (within 12 blocks): one of two can be shown something. */
    boolean companionCast;
    boolean underground;
    /** Hardly any light where their eyes are. */
    boolean dark;
    boolean night;
    /** Near anything a cast member built. */
    boolean atBase;
    boolean lowHealth;
    /** A real monster is close: they're busy, and a fake scare would only confuse the fight. */
    boolean hostileNear;
    boolean onGround;
    boolean inWater;
    boolean sleeping;

    // ---- looked up when choosing
    Season.Stage stage = Season.Stage.REHEARSAL;
    Danger danger = Danger.OFF;
    /** Two or more torches or lanterns around them. */
    boolean torches;
    boolean door;
    boolean chest;
    /** Another cast member with learned chat lines. */
    boolean friendWithLines;
    /** Another cast member with a building palette. */
    boolean friendWithPalette;
    /** Another cast member whose real self is offline, in another dimension, or far away. */
    boolean friendFar;
    /** ...and who has voice clips. */
    boolean friendVoiceFar;
    /** The real friend is online, 6-48 blocks away, in the same dimension. */
    boolean friendVisible;
    /** A cast friend is online. */
    boolean friendOnline;
    /** A cast friend is online but out of sight (64+ blocks or another dimension). */
    boolean friendOnlineFar;
    /** The player is in the cast themselves (their own face and habits can be used). */
    boolean isCast;
    /** They haven't found their rehearsal notes this round. */
    boolean notesDue;
    boolean mirrorLeft;
    boolean jumpscareLeft;
    /** They've walked far enough in the last 20 seconds for something to follow their path. */
    boolean trailLong;
    /** Alone, played long enough, away from spawn, trap cooldown over (see Traps.canHaunt). */
    boolean canHaunt;
    /** Dangerous traps left this session. */
    boolean trapBudget;
}
