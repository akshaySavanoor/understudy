package dev.understudy.director;

import dev.understudy.data.Danger;
import dev.understudy.data.Season;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;

/**
 * Everything the tension director can do to one player, and when each thing makes sense.
 * <p>
 * BUILD scares make you uneasy and unsure (a knock, steps, a whisper, a friend "leaving the game").
 * PEAK scares are the payoff (a jumpscare, a trap, something following you). Every scare has a weight that
 * depends on the moment, so what happens fits where you are and what you're doing: knocking only when you're home
 * at night, lights out only where there are lights, traps only when you're alone.
 */
enum Scare {
    // ---- build: unease, suspicion, confusion
    STEPS(Tier.BUILD, Season.Stage.PERFORMING, false),
    KNOCK(Tier.BUILD, Season.Stage.PERFORMING, false),
    CHEST(Tier.BUILD, Season.Stage.PERFORMING, false),
    TORCH(Tier.BUILD, Season.Stage.PERFORMING, false),
    WHISPER(Tier.BUILD, Season.Stage.PERFORMING, false),
    EVIDENCE(Tier.BUILD, Season.Stage.PERFORMING, false),
    VOICE(Tier.BUILD, Season.Stage.PERFORMING, false),
    LEFT_GAME(Tier.BUILD, Season.Stage.PERFORMING, false),
    NOTES(Tier.BUILD, Season.Stage.PERFORMING, false),
    ECHO(Tier.BUILD, Season.Stage.DANGEROUS, false),
    HISS(Tier.BUILD, Season.Stage.DANGEROUS, false),
    TOUCH(Tier.BUILD, Season.Stage.DANGEROUS, false),
    FAKE_DEATH(Tier.BUILD, Season.Stage.DANGEROUS, false),
    FUMBLE(Tier.BUILD, Season.Stage.DANGEROUS, true),
    ADVANCEMENT(Tier.BUILD, Season.Stage.PERFORMING, false),
    COMPASS(Tier.BUILD, Season.Stage.PERFORMING, false),
    FORGERY(Tier.BUILD, Season.Stage.PERFORMING, false),
    // ---- peak: fear
    WATCH(Tier.PEAK, Season.Stage.PERFORMING, false),
    SPLIT(Tier.PEAK, Season.Stage.PERFORMING, false),
    FLICKER(Tier.PEAK, Season.Stage.PERFORMING, false),
    MIRROR(Tier.PEAK, Season.Stage.PERFORMING, false),
    LIGHTS_OUT(Tier.PEAK, Season.Stage.PERFORMING, false),
    BEHIND_YOU(Tier.PEAK, Season.Stage.DANGEROUS, false),
    FOLLOWER(Tier.PEAK, Season.Stage.DANGEROUS, false),
    LURE(Tier.PEAK, Season.Stage.DANGEROUS, true),
    COLLAPSE(Tier.PEAK, Season.Stage.DANGEROUS, true),
    ORE(Tier.PEAK, Season.Stage.DANGEROUS, true),
    SEALED(Tier.PEAK, Season.Stage.DANGEROUS, true);

    enum Tier { BUILD, PEAK }

    /** Used less for this long after it last happened to the same player. */
    static final long FRESH_TICKS = 20L * 60 * 15;

    final Tier tier;
    final Season.Stage from;
    /** Needs danger hurts or lethal: it can hurt, or it messes with your things. */
    final boolean needsDanger;

    Scare(Tier tier, Season.Stage from, boolean needsDanger) {
        this.tier = tier;
        this.from = from;
        this.needsDanger = needsDanger;
    }

    String id() {
        return name().toLowerCase(Locale.ROOT).replace('_', '-');
    }

    static Scare parse(String id) {
        return valueOf(id.toUpperCase(Locale.ROOT).replace('-', '_'));
    }

    /** How well this scare fits the moment. 0 means it can't happen now. */
    double weight(Situation s) {
        if (s.stage.ordinal() < from.ordinal()) return 0;
        if (needsDanger && s.danger == Danger.OFF) return 0;
        if (s.sleeping) return 0;
        return switch (this) {
            case STEPS -> s.alone && s.onGround ? (s.underground || s.dark ? 4 : 2) : 0;
            case KNOCK -> s.night && s.atBase && s.door ? 4 : 0;
            case CHEST -> s.atBase && s.chest ? (s.alone ? 3 : 1) : 0;
            case TORCH -> s.torches ? 2 : 0;
            case WHISPER -> s.friendWithLines ? 3 : 0;
            case EVIDENCE -> s.friendWithPalette ? 2 : 0;
            case VOICE -> s.friendVoiceFar ? 3 : 0;
            case LEFT_GAME -> s.friendOnline ? 2 : 0;
            case NOTES -> s.isCast && s.notesDue ? 2 : 0;
            case ECHO -> s.underground && s.alone ? 3 : 0;
            case HISS -> s.alone && !s.hostileNear && !s.lowHealth ? 1 : 0;
            case TOUCH -> s.alone && !s.hostileNear ? 2 : 0;
            case FAKE_DEATH -> s.friendOnlineFar ? 1 : 0;
            case FUMBLE -> s.alone && s.onGround && !s.inWater && !s.hostileNear && !s.lowHealth ? 1 : 0;
            case WATCH -> s.friendFar ? 3 : 0;
            case SPLIT -> s.companionCast ? 5 : 0;
            case ADVANCEMENT -> s.friendOnline ? 2 : 0;
            case COMPASS -> s.friendWithLines && !s.atBase ? 1 : 0;
            case FORGERY -> s.friendWithLines ? 2 : 0;
            case FLICKER -> s.friendVisible ? 5 : 0;
            case MIRROR -> s.isCast && s.mirrorLeft ? 2 : 0;
            case LIGHTS_OUT -> s.torches ? (s.underground || s.night ? 4 : 2) : 0;
            case BEHIND_YOU -> s.jumpscareLeft && !s.lowHealth && !s.hostileNear ? (s.dark || s.underground ? 4 : 2) : 0;
            case FOLLOWER -> s.alone && s.trailLong ? 3 : 0;
            case LURE -> s.canHaunt && s.friendFar ? 4 : 0;
            case COLLAPSE -> s.canHaunt && s.trapBudget && s.onGround && !s.lowHealth ? 2 : 0;
            case ORE -> s.canHaunt && s.trapBudget && s.underground && !s.lowHealth ? 3 : 0;
            case SEALED -> s.canHaunt && s.underground ? 3 : 0;
        };
    }

    /**
     * Every scare of {@code tier} that fits, in the order to try them: a weighted shuffle, so the best fit usually
     * comes first but not always. Never the same scare twice in a row, and recent ones are much less likely.
     */
    static List<Scare> rank(Tier tier, Situation s, Map<Scare, Long> lastUsed, Scare last, long now, Random random) {
        List<Scare> pool = new ArrayList<>();
        List<Double> weights = new ArrayList<>();
        for (Scare scare : values()) {
            if (scare.tier != tier || scare == last) continue;
            double w = scare.weight(s);
            Long used = lastUsed.get(scare);
            if (used != null && now - used < FRESH_TICKS) w *= 0.2;
            if (w <= 0) continue;
            pool.add(scare);
            weights.add(w);
        }
        List<Scare> order = new ArrayList<>();
        while (!pool.isEmpty()) {
            double total = 0;
            for (double w : weights) total += w;
            double pick = random.nextDouble() * total;
            int i = 0;
            while (i < pool.size() - 1 && (pick -= weights.get(i)) >= 0) i++;
            order.add(pool.remove(i));
            weights.remove(i);
        }
        return order;
    }
}
