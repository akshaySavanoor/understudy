package dev.understudy.director;

import dev.understudy.data.CastMember;
import dev.understudy.data.Intensity;
import dev.understudy.data.Season;
import dev.understudy.data.UnderstudyData;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

/**
 * The tension director. Instead of rolling dice on a timer, it keeps a dread level for every player and paces
 * scares like a horror film: quiet, a build of small wrong things, one real scare that fits where they are,
 * then silence. See {@link Dread} for the pacing and {@link Scare} for what fits when.
 */
final class Tension {
    private final Director director;
    private final Random random = new Random();
    private final RandomSource mcRandom = RandomSource.create();
    private final Map<UUID, Dread> dread = new HashMap<>();
    private final Set<UUID> jumpscared = new HashSet<>();
    private final Set<UUID> mirrored = new HashSet<>();
    private long nextAnyScare;
    /** Players who earned the Understudy's favour: their next big scare is skipped (until the tick stored). */
    private final Map<UUID, Long> favour = new HashMap<>();

    Tension(Director director) {
        this.director = director;
    }

    Dread.Pacing pacing() {
        UnderstudyData data = director.data();
        Intensity i = data.intensity;
        double f = data.season.cooldownFactor();
        return new Dread.Pacing((long) (i.quietTicks * f), (long) (i.buildGapTicks * f), (long) (i.relaxTicks * f),
                i.dreadRate * (1 + 0.25 * data.season.rage));
    }

    private Dread dreadOf(UUID id) {
        return dread.computeIfAbsent(id, k -> new Dread(director.ticks()));
    }

    /** Every second while the story runs and no Stand-In is on stage. */
    void tick() {
        long now = director.ticks();
        if (now % 20 != 0) return;
        Season.Stage stage = director.stage();
        Dread.Pacing pacing = pacing();
        List<ServerPlayer> players = new ArrayList<>(director.server().getPlayerList().getPlayers());
        Collections.shuffle(players, random);
        for (ServerPlayer p : players) {
            if (p.isSpectator() || !p.isAlive()) continue;
            Dread d = dreadOf(p.getUUID());
            Situation s = sense(p, false);
            d.feel(s, pacing.rate());
            if (stage == Season.Stage.REHEARSAL || now < nextAnyScare || director.involved(p.getUUID())) continue;
            Dread.Want want = d.want(now, s, pacing);
            if (want == Dread.Want.NOTHING) continue;
            if (want == Dread.Want.PEAK && favour.getOrDefault(p.getUUID(), 0L) > now) {
                favour.remove(p.getUUID());
                d.rest(now);
                continue;
            }
            fill(p, s, stage);
            Scare.Tier tier = want == Dread.Want.BUILD ? Scare.Tier.BUILD : Scare.Tier.PEAK;
            Scare done = null;
            for (Scare scare : Scare.rank(tier, s, d.lastUsed, d.last, now, random)) {
                if (run(scare, p, false) == null) {
                    done = scare;
                    break;
                }
            }
            d.done(want, done, now, pacing, random);
            if (want == Dread.Want.PEAK && done != null && random.nextFloat() < 0.35F) {
                // The laugh after the scream: something absurd in the quiet that follows.
                UUID id = p.getUUID();
                director.schedule(400 + random.nextInt(300), () -> director.contradictions().comedy(id));
            }
            // A short stagger so two players' scares don't land in the same second. Each player's own pacing does the rest.
            if (done != null) nextAnyScare = now + 100;
        }
    }

    // ---------------------------------------------------------------- sensing

    /** The cheap part of the moment, every second. With {@code rich}, everything (see {@link #fill}). */
    Situation sense(ServerPlayer p, boolean rich) {
        Situation s = new Situation();
        ServerLevel level = (ServerLevel) p.level();
        s.alone = Stagecraft.alone(p);
        for (ServerPlayer o : level.players()) {
            if (o != p && !o.isSpectator() && o.distanceTo(p) < 16) {
                s.friendClose = true;
                CastMember m = director.data().cast.get(o.getUUID());
                if (o.distanceTo(p) < 12 && m != null && m.isCast()) s.companionCast = true;
            }
        }
        s.underground = Stagecraft.underground(p);
        s.dark = level.getMaxLocalRawBrightness(BlockPos.containing(p.getEyePosition())) <= 4;
        s.night = level.dimension() == Level.OVERWORLD && level.isNight();
        s.atBase = Stagecraft.inBaseZone(director.data(), level, p.blockPosition());
        s.lowHealth = p.getHealth() <= 8.0F;
        // Only a monster that's actually a threat holds a scare back: one in sight within 8 blocks, or one hunting
        // this player within 16. A zombie behind the cave wall doesn't count.
        s.hostileNear = !level.getEntitiesOfClass(Mob.class, p.getBoundingBox().inflate(16),
                m -> m instanceof Enemy && m.isAlive() && (m.getTarget() == p
                        || m.distanceToSqr(p) <= 64 && m.hasLineOfSight(p))).isEmpty();
        s.onGround = p.onGround();
        s.inWater = p.isInWater();
        s.sleeping = p.isSleeping();
        if (rich) fill(p, s, director.stage());
        return s;
    }

    private void fill(ServerPlayer p, Situation s, Season.Stage stage) {
        UnderstudyData data = director.data();
        ServerLevel level = (ServerLevel) p.level();
        BlockPos pos = p.blockPosition();
        s.stage = stage;
        s.danger = director.danger();
        s.torches = Stagecraft.lightsNear(level, pos, 12).size() >= 2;
        s.door = s.atBase && Nightmares.hasDoor(level, pos);
        s.chest = s.atBase && Mischief.findContainer(level, pos, 14, true, mcRandom) != null;
        for (CastMember m : data.cast.values()) {
            if (m.id.equals(p.getUUID()) || !m.isCast()) continue;
            ServerPlayer real = director.server().getPlayerList().getPlayer(m.id);
            boolean far = real == null || real.level() != level || real.distanceTo(p) > 96;
            if (m.chatConsent && m.lines.size() >= data.intensity.minLines) s.friendWithLines = true;
            if (!m.palette.isEmpty() && Director.topSafeBlock(m, level) != null) s.friendWithPalette = true;
            if (far) s.friendFar = true;
            if (real != null && !real.isSpectator()) {
                s.friendOnline = true;
                if (real.level() != level || real.distanceTo(p) > 64) s.friendOnlineFar = true;
                if (real.level() == level) {
                    double d = real.distanceTo(p);
                    if (d >= 6 && d <= 48) s.friendVisible = true;
                }
            }
        }
        CastMember me = data.cast.get(p.getUUID());
        s.isCast = me != null && me.isCast();
        s.notesDue = me != null && me.notesRound != data.season.round;
        s.mirrorLeft = !mirrored.contains(p.getUUID());
        s.jumpscareLeft = !jumpscared.contains(p.getUUID());
        String dim = level.dimension().location().toString();
        long now = director.ticks();
        for (Director.TrailPoint t : director.trail(p.getUUID())) {
            if (t.dimension().equals(dim) && now - t.tick() >= 100 && t.pos().distanceTo(p.position()) >= 14) {
                s.trailLong = true;
                break;
            }
        }
        s.canHaunt = director.traps().canHaunt(p);
        s.trapBudget = director.traps().dangerousBudgetLeft(p);
    }

    // ---------------------------------------------------------------- doing it

    /**
     * Runs one scare on {@code p}. Forced (a stage-manager cue) skips "alone", play time and cooldowns, but never
     * the fairness rules about builds.
     * @return null on success, otherwise why it couldn't happen
     */
    @Nullable
    String run(Scare scare, ServerPlayer p, boolean forced) {
        Nightmares n = director.nightmares();
        Traps traps = director.traps();
        UnderstudyData data = director.data();
        CastMember me = data.cast.get(p.getUUID());
        String error = switch (scare) {
            case STEPS -> n.steps(p);
            case KNOCK -> n.knock(p);
            case CHEST -> n.chest(p);
            case TORCH -> n.torch(p);
            case HISS -> n.hiss(p);
            case TOUCH -> n.touch(p);
            case FUMBLE -> n.fumble(p);
            case WHISPER -> scene(p, SplitCast.Kind.WHISPER, forced);
            case EVIDENCE -> scene(p, SplitCast.Kind.EVIDENCE, forced);
            case WATCH -> scene(p, SplitCast.Kind.WATCH, forced);
            case SPLIT -> director.contradictions().split(p);
            case ADVANCEMENT -> director.contradictions().falseAdvancement(p);
            case COMPASS -> director.contradictions().compass(p);
            case FORGERY -> director.contradictions().forgery(p);
            case FLICKER -> scene(p, SplitCast.Kind.FLICKER, forced);
            case MIRROR -> me == null || !me.isCast() ? p.getGameProfile().getName() + " isn't in the cast, so it has no face of theirs to wear."
                    : director.splitCast().start(p, me, SplitCast.Kind.MIRROR, forced);
            case LEFT_GAME -> {
                CastMember friend = onlineFriend(p, 0);
                yield friend == null ? "No other cast member is online." : n.leftGame(p, friend);
            }
            case FAKE_DEATH -> {
                CastMember friend = onlineFriend(p, forced ? 0 : 64);
                yield friend == null ? "No other cast member is online and out of sight." : n.fakeDeath(p, friend);
            }
            case NOTES -> me == null || !me.isCast() ? p.getGameProfile().getName() + " isn't in the cast." : n.notes(p, me);
            case ECHO -> director.ambience().echo(p, forced);
            case LIGHTS_OUT -> traps.lightsOut(p);
            case BEHIND_YOU -> director.apparitions().behindYou(p);
            case FOLLOWER -> director.apparitions().follower(p);
            case LURE -> director.startLure(p, null, forced);
            case COLLAPSE -> traps.collapse(p, director.lethalTraps(), forced);
            case ORE -> traps.bait(p, director.lethalTraps(), forced, null);
            case SEALED -> {
                String e = traps.seal(p, forced);
                if (e == null) traps.lightsOut(p);
                yield e;
            }
        };
        if (error != null) return error;
        switch (scare) {
            case BEHIND_YOU -> jumpscared.add(p.getUUID());
            case MIRROR -> mirrored.add(p.getUUID());
            case LURE, COLLAPSE, ORE, SEALED -> traps.markHaunted(p.getUUID());
            default -> { }
        }
        return null;
    }

    /** A private scene for {@code p}, with whichever friend fits it. */
    @Nullable
    private String scene(ServerPlayer p, SplitCast.Kind kind, boolean forced) {
        List<CastMember> friends = new ArrayList<>(director.data().cast.values().stream()
                .filter(m -> m.isCast() && !m.id.equals(p.getUUID())).toList());
        if (friends.isEmpty()) return "No other cast member to play.";
        Collections.shuffle(friends, random);
        String error = null;
        for (CastMember m : friends) {
            error = director.splitCast().start(p, m, kind, forced);
            if (error == null) return null;
        }
        return error;
    }

    @Nullable
    private CastMember onlineFriend(ServerPlayer p, double minDistance) {
        List<ServerPlayer> online = new ArrayList<>(director.server().getPlayerList().getPlayers());
        Collections.shuffle(online, random);
        for (ServerPlayer o : online) {
            if (o == p || o.isSpectator()) continue;
            if (minDistance > 0 && o.level() == p.level() && o.distanceTo(p) < minDistance) continue;
            CastMember m = director.data().cast.get(o.getUUID());
            if (m != null && m.isCast()) return m;
        }
        return null;
    }

    // ---------------------------------------------------------------- reactions

    /** Someone put a real friend in the spotlight: everyone's next scare comes sooner. */
    void applause() {
        Dread.Pacing p = pacing();
        for (Dread d : dread.values()) d.applause(director.ticks(), p);
    }

    /** A cue card's reward: the next big scare passes them by (for up to a day). */
    void grantFavour(UUID id) {
        favour.put(id, director.ticks() + 24000L);
    }

    /** "Director's choice": the Understudy goes after this player next. */
    void huntNext(UUID id) {
        Dread d = dreadOf(id);
        d.level = 100;
        if (d.phase == Dread.Phase.QUIET || d.phase == Dread.Phase.RELAX) {
            d.phase = Dread.Phase.BUILD;
            d.phaseStart = director.ticks();
            d.builds = Dread.MAX_BUILDS;
            d.nextScare = director.ticks();
        }
        favour.remove(id);
    }

    /** A blown cue: the Understudy takes the part. They're its next target, sooner. */
    void punish(UUID id) {
        Dread d = dreadOf(id);
        d.level = Math.min(100, d.level + 30);
        if (d.phase == Dread.Phase.QUIET) d.phaseStart -= pacing().quietTicks() / 2;
        if (d.phase == Dread.Phase.RELAX) d.phaseStart -= pacing().relaxTicks() / 2;
        favour.remove(id);
    }

    /** {@code id} caught it: they've earned a rest. */
    void rest(UUID id) {
        Dread d = dread.get(id);
        if (d != null) d.rest(director.ticks());
    }

    void onPlayerLeft(UUID id) {
        dread.remove(id);
    }

    void reset() {
        dread.clear();
        jumpscared.clear();
        mirrored.clear();
        nextAnyScare = 0;
    }

    String describe(ServerPlayer p) {
        Situation s = sense(p, false);
        List<String> mood = new ArrayList<>();
        if (s.alone) mood.add("alone");
        if (s.friendClose) mood.add("with friends");
        if (s.underground) mood.add("underground");
        if (s.dark) mood.add("in the dark");
        if (s.night) mood.add("night");
        if (s.atBase) mood.add("at base");
        if (s.lowHealth) mood.add("low health");
        if (s.hostileNear) mood.add("monsters near");
        return p.getGameProfile().getName() + ": " + dreadOf(p.getUUID()).describe(director.ticks(), pacing())
                + (mood.isEmpty() ? "" : " [" + String.join(", ", mood) + "]");
    }
}
