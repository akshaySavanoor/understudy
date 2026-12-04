package dev.understudy.director;

import dev.understudy.UnderstudyMod;
import dev.understudy.data.CastMember;
import dev.understudy.data.Danger;
import dev.understudy.data.Intensity;
import dev.understudy.data.PlaybillEntry;
import dev.understudy.data.UnderstudyData;
import dev.understudy.entity.UnderstudyEntity;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSetSubtitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitlesAnimationPacket;
import net.minecraft.network.protocol.game.ClientboundStopSoundPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * The Unmasking: a rare event for a group playing together at night or underground.
 * <p>
 * The lights start to flicker with your heartbeat, the deep dark comes up, and then there is one more of you than
 * there should be. It wears a friend's face and copies them live, and it changes faces in the dark between beats.
 * <ul>
 *   <li>The Spotlight exposes it for a few seconds (true form, glowing, its real name). Only then can swords and
 *       arrows hurt it. Lighting up a real friend blinds them, and it swaps faces.</li>
 *   <li>The dark eats at everyone while it runs, faster the longer nobody exposes it, so hiding doesn't work.
 *       Every exposure pauses the drain and heals everyone a heart.</li>
 *   <li>Nobody dies in the Unmasking. A would-be death is a blackout: you wake up nearby on three hearts, and your
 *       things are in one of three chests close by.</li>
 *   <li>Bring it down: it takes a bow and the lights come back. Run out of time (or everyone blacks out): it walks
 *       away wearing someone's face, and the next Stand-In plays them.</li>
 * </ul>
 * Each player's heartbeat drives everything they see: a sound, a pulse of darkness, and their nearby lights going
 * out on the beat (only on their screen). See {@link Heartbeat} for the numbers.
 */
public final class Unmasking {
    enum Phase { WARNING, ACTIVE, BOW, OVER }

    /** The warning before it appears: 16 s. */
    static final int WARNING_TICKS = 320;
    /** How long a Spotlight hit leaves it exposed: 6 s. */
    static final int EXPOSED_TICKS = 120;
    /** A Spotlight hit burns this much on its own. */
    static final float SPOTLIGHT_DAMAGE = 8;
    /** Each exposure pauses the drain for 20 s and heals everyone a heart. */
    static final int DRAIN_PAUSE_TICKS = 400;
    static final float EXPOSURE_HEAL = 2;
    /** Half a heart per drain. */
    static final float DRAIN = 1;
    /** Health after a blackout: three hearts. */
    static final float BLACKOUT_HEALTH = 6;
    /** The regular drain stops at one heart. Clone attacks can trigger a blackout. */
    static final float SAFE_HEALTH = 2;
    static final int LIGHT_RADIUS = 10;
    static final int MAX_LIGHTS = 24;
    /** Players within this distance of the group when it starts take part. */
    static final double GROUP_RADIUS = 48;

    private final Director director;
    private final ServerLevel level;
    private final RandomSource random = RandomSource.create();
    private final boolean forced;
    final Set<UUID> participants = new LinkedHashSet<>();
    private final Set<UUID> blackedOut = new HashSet<>();
    private final Map<UUID, Long> panicUntil = new HashMap<>();
    private final Map<UUID, Long> nextBeat = new HashMap<>();
    /**
     * Lights dimmed on each viewer's screen: {@link #GUTTERING} (a weak blue soul flame) or {@link #OUT}. A light
     * always passes through guttering on its way out and back, so the dark creeps in rather than switching.
     */
    private final Map<UUID, Map<BlockPos, Integer>> dimmed = new HashMap<>();
    static final int GUTTERING = 1;
    static final int OUT = 2;
    /** Blacked out a second time: they've seen enough. Not hunted, drained or blacked out again. */
    private final Set<UUID> retired = new HashSet<>();
    private long lastBlackout = -1;
    private final Map<UUID, List<BlockPos>> lightsNear = new HashMap<>();
    private final Set<String> witnesses = new LinkedHashSet<>();
    private final List<String> notes = new ArrayList<>();

    private Phase phase = Phase.WARNING;
    private final long startTick;
    private long endTick;
    @Nullable private UnderstudyEntity body;
    private float health;
    private float maxHealth;
    @Nullable private UUID wearing;
    @Nullable private UUID lastWorn;
    private long wearUntil;
    private boolean swapPending;
    private long exposedUntil;
    private int exposures;
    private long lastExposure;
    private long drainPausedUntil;
    private long nextDrain;
    private long nextAttack;
    private long bowStart;
    /** Where the footsteps in the dark come from during the warning (radians around each player). */
    private final double approachAngle = random.nextDouble() * Math.PI * 2;
    @Nullable private Vec3 lastClonePos;

    private Unmasking(Director director, ServerLevel level, List<ServerPlayer> group, boolean forced) {
        this.director = director;
        this.level = level;
        this.forced = forced;
        this.startTick = director.ticks();
        for (ServerPlayer p : group) participants.add(p.getUUID());
    }

    // ---------------------------------------------------------------- when

    /** Chance per 30-second check, once everything else allows it. */
    static double chancePerCheck(Intensity i) {
        return switch (i) {
            case SUBTLE -> 0.01;
            case STANDARD -> 0.03;
            case CREATOR -> 0.10;
        };
    }

    /** Minutes of play needed since the last one. */
    static long minutesBetween(Intensity i) {
        return switch (i) {
            case SUBTLE -> 120;
            case STANDARD -> 90;
            case CREATOR -> 30;
        };
    }

    /** How long it lasts once it has appeared. */
    static long durationTicks(Intensity i) {
        return switch (i) {
            case SUBTLE -> 3 * 1200;
            case STANDARD -> 4 * 1200;
            case CREATOR -> 5 * 1200;
        };
    }

    /**
     * A group that fits: two or more players who can be hurt, within 32 blocks of each other, at night in the
     * overworld or somewhere dark underground.
     */
    @Nullable
    static List<ServerPlayer> findGroup(Director director) {
        for (ServerPlayer anchor : director.server().getPlayerList().getPlayers()) {
            if (!Stagecraft.vulnerable(anchor)) continue;
            ServerLevel level = (ServerLevel) anchor.level();
            boolean night = level.dimension() == Level.OVERWORLD && level.isDarkOutside();
            boolean dark = Stagecraft.underground(anchor)
                    || level.getMaxLocalRawBrightness(BlockPos.containing(anchor.getEyePosition())) <= 4;
            if (!night && !dark) continue;
            int close = 0;
            for (ServerPlayer o : level.players()) {
                if (o != anchor && Stagecraft.vulnerable(o) && o.distanceTo(anchor) <= 32) close++;
            }
            if (close >= 1) return groupAround(anchor);
        }
        return null;
    }

    /** Everyone who can be hurt within {@link #GROUP_RADIUS} of {@code center}, in its dimension. */
    static List<ServerPlayer> groupAround(ServerPlayer center) {
        List<ServerPlayer> out = new ArrayList<>();
        for (ServerPlayer p : ((ServerLevel) center.level()).players()) {
            if (Stagecraft.vulnerable(p) && p.distanceTo(center) <= GROUP_RADIUS) out.add(p);
        }
        return out;
    }

    /** @return the event, or null if nobody here can take part */
    @Nullable
    static Unmasking start(Director director, List<ServerPlayer> group, boolean forced) {
        List<ServerPlayer> players = group.stream().filter(Stagecraft::vulnerable).toList();
        if (players.isEmpty()) return null;
        Unmasking u = new Unmasking(director, (ServerLevel) players.get(0).level(), players, forced);
        u.begin(players);
        return u;
    }

    private void begin(List<ServerPlayer> players) {
        long now = director.ticks();
        for (ServerPlayer p : players) {
            Stagecraft.stopMusic(p);
            Stagecraft.soundFor(p, SoundEvents.MUSIC_BIOME_DEEP_DARK.value(), SoundSource.MUSIC, p.position(), 1.0F, 1.0F);
            Stagecraft.soundFor(p, SoundEvents.AMBIENT_CAVE.value(), SoundSource.AMBIENT, p.position(), 1.0F, 0.6F);
            Stagecraft.soundFor(p, SoundEvents.AMBIENT_SOUL_SAND_VALLEY_MOOD.value(), SoundSource.AMBIENT, p.position(), 0.8F, 0.7F);
            nextBeat.put(p.getUUID(), now + 20 + random.nextInt(20));
            witnesses.add(p.getGameProfile().name());
            refreshLights(p);
        }
        director.programme().log("The Unmasking begins (" + String.join(", ", witnesses) + ")" + (forced ? " [cued]" : ""));
    }

    // ---------------------------------------------------------------- state

    boolean isClone(UnderstudyEntity e) {
        return body != null && e == body;
    }

    boolean isParticipant(UUID id) {
        return participants.contains(id);
    }

    boolean exposed() {
        return director.ticks() < exposedUntil;
    }

    boolean over() {
        return phase == Phase.OVER;
    }

    private List<ServerPlayer> players() {
        List<ServerPlayer> out = new ArrayList<>();
        for (UUID id : participants) {
            ServerPlayer p = director.server().getPlayerList().getPlayer(id);
            if (p != null && p.level() == level) out.add(p);
        }
        return out;
    }

    /** Participants who can still be hunted: here, alive, not in creative or spectator. */
    private List<ServerPlayer> alive() {
        return players().stream().filter(p -> Stagecraft.vulnerable(p) && !retired.contains(p.getUUID())).toList();
    }

    // ---------------------------------------------------------------- tick

    void tick() {
        if (phase == Phase.OVER) return;
        long now = director.ticks();
        List<ServerPlayer> alive = alive();
        if (alive.isEmpty() && phase != Phase.BOW) {
            end(false, "everyone left");
            return;
        }
        if (body != null && body.isRemoved() && phase != Phase.BOW) {
            end(false, "it vanished");
            return;
        }
        // Everyone has blacked out (one player alone, too): it has won. A moment later, so the blackout lands first.
        if (phase != Phase.BOW && !blackedOut.isEmpty() && now - lastBlackout >= 60) {
            boolean everyone = true;
            for (UUID id : participants) if (!blackedOut.contains(id)) everyone = false;
            if (everyone) {
                end(false, "everyone blacked out");
                return;
            }
        }
        beats(now, alive);
        switch (phase) {
            case WARNING -> {
                approachingSteps(now, alive);
                if (now - startTick >= WARNING_TICKS) appear(alive);
            }
            case ACTIVE -> tickActive(now, alive);
            case BOW -> tickBow(now);
            default -> { }
        }
    }

    /** The last five seconds of the warning: slow footsteps coming closer out of the dark, from one side. */
    private void approachingSteps(long now, List<ServerPlayer> alive) {
        long in = now - startTick;
        long from = WARNING_TICKS - 100;
        if (in < from || (in - from) % 12 != 0) return;
        double f = (in - from) / 100.0;
        double d = 16 - 10 * f;
        Vec3 dir = new Vec3(Math.cos(approachAngle), 0, Math.sin(approachAngle));
        for (ServerPlayer p : alive) {
            Vec3 at = p.position().add(dir.scale(d));
            Stagecraft.soundFor(p, Stagecraft.stepSound(level, at), SoundSource.HOSTILE, at, 0.6F + 0.4F * (float) f, 0.85F);
        }
    }

    /** It's silent like every body the Understudy wears, except here: you hear it walking in the dark. */
    private void cloneSteps(long now, UnderstudyEntity e, List<ServerPlayer> alive) {
        Vec3 pos = e.position();
        Vec3 last = lastClonePos;
        lastClonePos = pos;
        if (last == null || now % 7 != 0 || !e.onGround()) return;
        double moved = Math.hypot(pos.x - last.x, pos.z - last.z);
        if (moved < 0.03) return;
        for (ServerPlayer p : alive) {
            if (p.distanceTo(e) > 24) continue;
            Stagecraft.soundFor(p, Stagecraft.stepSound(level, pos), SoundSource.HOSTILE, pos, 0.7F, 0.9F);
        }
    }

    private void beats(long now, List<ServerPlayer> alive) {
        for (ServerPlayer p : alive) {
            long due = nextBeat.getOrDefault(p.getUUID(), now);
            if (now < due) continue;
            int bpm = phase == Phase.WARNING
                    ? Heartbeat.warningBpm(now - startTick, WARNING_TICKS)
                    : Heartbeat.bpm(body == null ? Double.MAX_VALUE : p.distanceTo(body), p.getHealth());
            if (now < panicUntil.getOrDefault(p.getUUID(), 0L)) bpm = Heartbeat.PANIC_BPM;
            long gap = Heartbeat.beatTicks(bpm);
            nextBeat.put(p.getUUID(), now + gap);
            if (phase == Phase.BOW) continue;
            beat(p, bpm, gap);
        }
    }

    /** One heartbeat for one player: the sound, a pulse of dark, and their lights out until the next half-beat. */
    private void beat(ServerPlayer p, int bpm, long gap) {
        Stagecraft.soundFor(p, SoundEvents.WARDEN_HEARTBEAT, SoundSource.HOSTILE, p.position(),
                bpm >= 110 ? 1.0F : 0.7F, bpm >= 110 ? 1.2F : 1.0F);
        int pressure = darkPressure(director.ticks());
        keepDark(p);
        if (pressure >= 2) ModEffects.give(p, new MobEffectInstance(MobEffects.SLOWNESS, 25, 0, false, false));
        if (director.ticks() % 100 < gap) refreshLights(p);
        gutter(p, bpm);
        // The dark half of a beat: the only moment it moves or changes faces.
        if (body != null && phase == Phase.ACTIVE && !exposed()) onDarkBeat(p);
    }

    /**
     * One steady darkness, topped up before it runs out. Re-applying it on every beat restarted its fade and made the
     * screen jump; held steady, the game's own slow pulse of the dark plays out naturally.
     */
    private void keepDark(ServerPlayer p) {
        MobEffectInstance cur = p.getEffect(MobEffects.DARKNESS);
        if (cur == null || cur.getDuration() < 60) {
            ModEffects.give(p, new MobEffectInstance(MobEffects.DARKNESS, 200, 0, false, false));
        }
    }

    /**
     * The lights near them gutter with their heart: the faster it beats, the more of them are down. Each beat moves
     * at most a couple of lights one step (lit, guttering blue, out, or back), and now and then a lit one wavers.
     */
    private void gutter(ServerPlayer p, int bpm) {
        UUID id = p.getUUID();
        List<BlockPos> lights = lightsNear.getOrDefault(id, List.of());
        if (lights.isEmpty()) return;
        Map<BlockPos, Integer> state = dimmed.computeIfAbsent(id, k -> new HashMap<>());
        int target = Heartbeat.lightsDown(bpm, lights.size());
        int out = 0;
        for (int v : state.values()) if (v == OUT) out++;
        boolean darker = out < target;
        List<BlockPos> lit = new ArrayList<>();
        List<BlockPos> wavering = new ArrayList<>();
        List<BlockPos> dark = new ArrayList<>();
        for (BlockPos pos : lights) {
            int v = state.getOrDefault(pos, 0);
            (v == 0 ? lit : v == GUTTERING ? wavering : dark).add(pos);
        }
        if (darker) {
            if (!wavering.isEmpty()) setLight(p, state, pick(wavering), OUT);
            if (!lit.isEmpty()) setLight(p, state, pick(lit), GUTTERING);
        } else if (out > target) {
            if (!wavering.isEmpty()) setLight(p, state, pick(wavering), 0);
            if (!dark.isEmpty()) setLight(p, state, pick(dark), GUTTERING);
        } else if (!wavering.isEmpty() && random.nextFloat() < 0.5F) {
            setLight(p, state, pick(wavering), random.nextBoolean() ? 0 : OUT);
        }
        // A lit flame wavers for a moment, then steadies.
        if (!lit.isEmpty() && random.nextFloat() < 0.3F) {
            BlockPos pos = pick(lit);
            if (state.getOrDefault(pos, 0) == 0) {
                setLight(p, state, pos, GUTTERING);
                director.schedule(3 + random.nextInt(4), () -> {
                    Map<BlockPos, Integer> now = dimmed.get(id);
                    ServerPlayer v = director.server().getPlayerList().getPlayer(id);
                    if (now != null && v != null && now.getOrDefault(pos, 0) == GUTTERING && phase != Phase.OVER) {
                        setLight(v, now, pos, 0);
                    }
                });
            }
        }
    }

    private BlockPos pick(List<BlockPos> from) {
        return from.get(random.nextInt(from.size()));
    }

    private void setLight(ServerPlayer p, Map<BlockPos, Integer> state, BlockPos pos, int to) {
        BlockState real = level.getBlockState(pos);
        if (to == 0 || !Stagecraft.isLight(real)) {
            state.remove(pos);
            director.illusions().dispel(p.getUUID(), p, pos);
            return;
        }
        state.put(pos, to);
        BlockState shown = to == OUT ? Blocks.AIR.defaultBlockState() : Stagecraft.guttering(real);
        director.illusions().show(p, pos, shown);
        if (to == OUT) {
            Stagecraft.soundFor(p, SoundEvents.FIRE_EXTINGUISH, SoundSource.BLOCKS, Vec3.atCenterOf(pos), 0.15F, 1.6F);
        }
    }

    private void lightsBack(UUID id) {
        Map<BlockPos, Integer> state = dimmed.remove(id);
        if (state == null) return;
        ServerPlayer p = director.server().getPlayerList().getPlayer(id);
        for (BlockPos pos : state.keySet()) director.illusions().dispel(id, p, pos);
    }

    private void refreshLights(ServerPlayer p) {
        List<BlockPos> lights = Stagecraft.lightsNear(level, p.blockPosition(), LIGHT_RADIUS);
        lights.sort(java.util.Comparator.comparingDouble(pos -> pos.distSqr(p.blockPosition())));
        List<BlockPos> near = new ArrayList<>(lights.subList(0, Math.min(MAX_LIGHTS, lights.size())));
        lightsNear.put(p.getUUID(), near);
        // Lights they've walked away from come back.
        Map<BlockPos, Integer> state = dimmed.get(p.getUUID());
        if (state != null) {
            for (BlockPos pos : new ArrayList<>(state.keySet())) {
                if (!near.contains(pos)) {
                    state.remove(pos);
                    director.illusions().dispel(p.getUUID(), p, pos);
                }
            }
        }
    }

    // ---------------------------------------------------------------- it appears

    private void appear(List<ServerPlayer> alive) {
        Vec3 center = Vec3.ZERO;
        for (ServerPlayer p : alive) center = center.add(p.position());
        center = center.scale(1.0 / alive.size());
        BlockPos spot = hiddenSpot(BlockPos.containing(center), alive, 12, 24);
        if (spot == null) spot = spot(BlockPos.containing(center), 6, 24, false);
        if (spot == null) {
            end(false, "it found nowhere to stand");
            return;
        }
        UnderstudyEntity e = UnderstudyMod.UNDERSTUDY.create(level, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
        if (e == null) {
            end(false, "could not create it");
            return;
        }
        ServerPlayer face = pickFace(alive, null);
        if (face != null) {
            e.setCast(face.getUUID(), face.getGameProfile().name());
            wearing = face.getUUID();
            lastWorn = wearing;
        } else {
            e.revealTrueForm();
        }
        e.snapTo(spot.getX() + 0.5, spot.getY(), spot.getZ() + 0.5, random.nextFloat() * 360F, 0F);
        e.finalizeSpawn(level, level.getCurrentDifficultyAt(spot), EntitySpawnReason.COMMAND, null);
        var speed = e.getAttribute(Attributes.MOVEMENT_SPEED);
        if (speed != null) speed.setBaseValue(0.30);
        var damage = e.getAttribute(Attributes.ATTACK_DAMAGE);
        if (damage != null) damage.setBaseValue(4.0);
        level.addFreshEntity(e);
        body = e;
        maxHealth = Heartbeat.cloneHealth(alive.size());
        health = maxHealth;
        long now = director.ticks();
        phase = Phase.ACTIVE;
        lastExposure = now;
        wearUntil = now + 200 + random.nextInt(100);
        nextDrain = now + Heartbeat.drainInterval(0);
        endTick = now + durationTicks(director.data().intensity);
        for (ServerPlayer p : alive) {
            p.connection.send(new ClientboundSetTitlesAnimationPacket(5, 60, 20));
            p.connection.send(new ClientboundSetTitleTextPacket(Component.literal("THE UNMASKING").withStyle(ChatFormatting.DARK_RED)));
            p.connection.send(new ClientboundSetSubtitleTextPacket(Component.literal("One of you isn't real. Light it up.")
                    .withStyle(ChatFormatting.GRAY)));
            if (!p.getInventory().contains(s -> s.is(UnderstudyMod.SPOTLIGHT))) {
                ItemStack light = new ItemStack(UnderstudyMod.SPOTLIGHT);
                if (!p.getInventory().add(light)) p.drop(light, false);
                p.sendSystemMessage(Component.literal("A stagehand pressed a Spotlight into your hands.")
                        .withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC));
            }
        }
    }

    @Nullable
    private ServerPlayer pickFace(List<ServerPlayer> alive, @Nullable UUID not) {
        List<ServerPlayer> faces = new ArrayList<>();
        for (ServerPlayer p : alive) {
            CastMember m = director.data().cast.get(p.getUUID());
            if (m != null && m.isCast() && !p.getUUID().equals(not)) faces.add(p);
        }
        if (faces.isEmpty() && not != null) return pickFace(alive, null);
        return faces.isEmpty() ? null : faces.get(random.nextInt(faces.size()));
    }

    // ---------------------------------------------------------------- the fight

    private void tickActive(long now, List<ServerPlayer> alive) {
        UnderstudyEntity e = body;
        if (e == null) return;
        if (now >= endTick) {
            if (director.danger() == Danger.OFF) {
                for (ServerPlayer p : alive) if (!blackedOut.contains(p.getUUID())) blackout(p);
            }
            end(false, "time ran out");
            return;
        }
        if (exposedUntil > 0 && now >= exposedUntil) {
            exposedUntil = 0;
            e.setGlowingTag(false);
            swapPending = true;
        }
        if (now % 20 == 0) {
            for (ServerPlayer p : alive) if (p.hasLineOfSight(e)) witnesses.add(p.getGameProfile().name());
        }
        copyWorn(now);
        tickDrain(now, alive);
        if (!exposed()) cloneSteps(now, e, alive);

        ServerPlayer target = nearest(alive, e);
        if (exposed() || target == null) {
            e.getNavigation().stop();
            return;
        }
        if (now % 10 == 0) {
            double speed = darkPressure(now) >= 3 ? 1.55 : 1.1;
            e.getNavigation().moveTo(target, speed);
        }
        e.getLookControl().setLookAt(target, 30F, 30F);
        if (e.distanceTo(target) <= 2.3 && now >= nextAttack) {
            nextAttack = now + 24;
            e.swing(InteractionHand.MAIN_HAND);
            if (director.danger() == Danger.OFF) {
                ModEffects.give(target, new MobEffectInstance(MobEffects.BLINDNESS, 24, 0, false, false));
                panicUntil.put(target.getUUID(), now + 40);
                nextBeat.put(target.getUUID(), now);
            } else e.doHurtTarget(level, target);
        }
    }

    private int darkPressure(long now) {
        if (director.danger() != Danger.OFF || phase != Phase.ACTIVE || now < drainPausedUntil) return 0;
        return Heartbeat.pressureLevel(now - Math.max(lastExposure, drainPausedUntil));
    }

    private void tickDrain(long now, List<ServerPlayer> alive) {
        if (director.danger() == Danger.OFF || now < drainPausedUntil || now < nextDrain) return;
        nextDrain = now + Heartbeat.drainInterval(now - lastExposure);
        for (ServerPlayer p : alive) {
            if (p.getHealth() - DRAIN < SAFE_HEALTH) continue;
            p.hurt(p.damageSources().magic(), DRAIN);
        }
    }

    @Nullable
    private ServerPlayer nearest(List<ServerPlayer> alive, UnderstudyEntity e) {
        ServerPlayer best = null;
        double bestD = Double.MAX_VALUE;
        for (ServerPlayer p : alive) {
            // It doesn't chase the friend whose face it's wearing (unless they're the only one left).
            if (alive.size() > 1 && p.getUUID().equals(wearing)) continue;
            double d = p.distanceToSqr(e);
            if (d < bestD) {
                bestD = d;
                best = p;
            }
        }
        return best;
    }

    /** It copies the friend it's wearing, live: crouches, jumps, what they hold. */
    private void copyWorn(long now) {
        UnderstudyEntity e = body;
        if (e == null || wearing == null || exposed()) return;
        ServerPlayer real = director.server().getPlayerList().getPlayer(wearing);
        if (real == null) return;
        e.setShiftKeyDown(real.isShiftKeyDown());
        e.setPose(real.isShiftKeyDown() ? Pose.CROUCHING : Pose.STANDING);
        if (now % 10 == 0) e.setItemSlot(EquipmentSlot.MAINHAND, real.getMainHandItem().copy());
        if (!real.onGround() && real.getDeltaMovement().y > 0.2 && e.onGround()) {
            director.schedule(8, () -> {
                if (!e.isRemoved() && e.onGround()) e.getJumpControl().jump();
            });
        }
    }

    /** A beat went dark for {@code p}: if it's time, it changes faces or slips somewhere else. */
    private void onDarkBeat(ServerPlayer p) {
        UnderstudyEntity e = body;
        if (e == null) return;
        long now = director.ticks();
        List<ServerPlayer> alive = alive();
        if (swapPending || now >= wearUntil) {
            swapPending = false;
            wearUntil = now + 200 + random.nextInt(100);
            ServerPlayer face = pickFace(alive, wearing);
            if (face != null) {
                wearing = face.getUUID();
                lastWorn = wearing;
                e.wearCostume(face.getUUID(), face.getGameProfile().name());
            }
        }
        // Lost or far behind: it steps out of the dark behind someone.
        ServerPlayer target = nearest(alive, e);
        if (target != null && (e.distanceTo(target) > 28 || (e.getNavigation().isDone() && e.distanceTo(target) > 6))
                && random.nextFloat() < 0.5F) {
            BlockPos behind = spotBehind(target);
            if (behind != null) e.teleportTo(behind.getX() + 0.5, behind.getY(), behind.getZ() + 0.5);
        }
    }

    // ---------------------------------------------------------------- the Spotlight

    void onSpotlight(ServerPlayer accuser) {
        UnderstudyEntity e = body;
        if (e == null || phase != Phase.ACTIVE || !participants.contains(accuser.getUUID())) return;
        long now = director.ticks();
        boolean fresh = !exposed();
        exposedUntil = now + EXPOSED_TICKS;
        lastExposure = now;
        drainPausedUntil = now + DRAIN_PAUSE_TICKS;
        nextDrain = drainPausedUntil + Heartbeat.drainInterval(0);
        witnesses.add(accuser.getGameProfile().name());
        if (fresh) {
            exposures++;
            wearing = null;
            e.setShiftKeyDown(false);
            e.setPose(Pose.STANDING);
            e.revealTrueForm();
            e.setCustomName(Component.literal("The Understudy").withStyle(ChatFormatting.DARK_RED));
            e.setCustomNameVisible(true);
            e.setGlowingTag(true);
            level.playSound(null, e.blockPosition(), SoundEvents.WARDEN_ROAR, SoundSource.HOSTILE, 2.0F, 1.6F);
            for (ServerPlayer p : players()) {
                if (Stagecraft.vulnerable(p) && director.danger() != Danger.OFF) p.heal(EXPOSURE_HEAL);
                p.sendOverlayMessage(Component.literal("EXPOSED. Hit it now!").withStyle(ChatFormatting.GOLD));
            }
        }
        damage(SPOTLIGHT_DAMAGE, null);
    }

    /** The light on a real friend: they're blinded, and it changes faces on the next dark beat. */
    void onWrongSpotlight(ServerPlayer accuser, ServerPlayer accused) {
        if (!participants.contains(accuser.getUUID()) || !participants.contains(accused.getUUID())) return;
        ModEffects.give(accused, new MobEffectInstance(MobEffects.BLINDNESS, 40, 0, false, false));
        swapPending = true;
        accuser.sendOverlayMessage(Component.literal("That was the real " + accused.getGameProfile().name() + ".")
                .withStyle(ChatFormatting.DARK_RED));
        notes.add(accuser.getGameProfile().name() + " lit up the real " + accused.getGameProfile().name());
    }

    /**
     * Something hit the clone. Only while it's exposed does it hurt.
     * @return true if it took the damage
     */
    boolean onHit(DamageSource source, float amount) {
        UnderstudyEntity e = body;
        if (e == null || phase != Phase.ACTIVE || !(source.getEntity() instanceof ServerPlayer attacker)
                || !Stagecraft.vulnerable(attacker) || !participants.contains(attacker.getUUID())) return false;
        if (!exposed()) {
            level.playSound(null, e.blockPosition(), SoundEvents.SHIELD_BLOCK.value(), SoundSource.HOSTILE, 0.6F, 0.5F);
            return false;
        }
        damage(amount, source);
        return true;
    }

    private void damage(float amount, @Nullable DamageSource source) {
        UnderstudyEntity e = body;
        if (e == null) return;
        health = Math.max(0, health - amount);
        if (source != null) level.broadcastDamageEvent(e, source);
        level.playSound(null, e.blockPosition(), SoundEvents.PLAYER_HURT, SoundSource.HOSTILE, 1.0F, 0.6F);
        for (ServerPlayer p : players()) {
            p.sendOverlayMessage(Component.literal("It's breaking: " + Math.round(100 * health / maxHealth) + "%")
                    .withStyle(ChatFormatting.GOLD));
        }
        if (health <= 0) {
            phase = Phase.BOW;
            bowStart = director.ticks();
            e.getNavigation().stop();
            restoreAll();
            director.server().getPlayerList().broadcastSystemMessage(Component.literal("The Understudy takes a bow.")
                    .withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC), false);
        }
    }

    private void tickBow(long now) {
        UnderstudyEntity e = body;
        long t = now - bowStart;
        if (e != null && !e.isRemoved()) {
            e.getNavigation().stop();
            e.setPose((t >= 10 && t < 30) || (t >= 45 && t < 65) ? Pose.CROUCHING : Pose.STANDING);
        }
        if (t >= 80) {
            if (e != null) {
                level.sendParticles(ParticleTypes.SOUL, e.getX(), e.getY() + 1, e.getZ(), 30, 0.4, 0.8, 0.4, 0.02);
                level.playSound(null, e.blockPosition(), SoundEvents.SOUL_ESCAPE.value(), SoundSource.HOSTILE, 2.0F, 0.8F);
            }
            end(true, "brought down by the Spotlight");
        }
    }

    // ---------------------------------------------------------------- blackouts

    /**
     * In damaging modes a participant’s would-be death becomes a blackout. Danger off leaves vanilla damage alone.
     * @return false to cancel the damage
     */
    boolean allowDamage(ServerPlayer p, float amount) {
        if (phase == Phase.OVER || p.level() != level || !Stagecraft.vulnerable(p)
                || !participants.contains(p.getUUID())) return true;
        if (director.danger() == Danger.OFF) return true;
        if (p.getHealth() - amount > 0) return true;
        if (blackedOut.contains(p.getUUID())) retire(p);
        else blackout(p);
        return false;
    }

    /** A second blackout: no more chests. They wake up away from it and sit out the rest. */
    private void retire(ServerPlayer p) {
        UUID id = p.getUUID();
        retired.add(id);
        lastBlackout = director.ticks();
        p.setHealth(BLACKOUT_HEALTH);
        p.clearFire();
        lightsBack(id);
        removeEffects(p);
        ModEffects.give(p, new MobEffectInstance(MobEffects.BLINDNESS, 60, 0, false, false));
        BlockPos wake = spot(p.blockPosition(), 12, 28, true);
        if (wake != null) director.schedule(1, () -> {
            ServerPlayer now = director.server().getPlayerList().getPlayer(id);
            if (now != null && now.level() == level && now.isAlive()) {
                dev.understudy.Mc.teleport(now, level, wake.getX() + 0.5, wake.getY(), wake.getZ() + 0.5, now.getYRot(), now.getXRot());
            }
        });
        p.connection.send(new ClientboundSetTitlesAnimationPacket(5, 50, 20));
        p.connection.send(new ClientboundSetTitleTextPacket(Component.literal("OUT OF THE SHOW").withStyle(ChatFormatting.DARK_RED)));
        p.connection.send(new ClientboundSetSubtitleTextPacket(Component.literal("It's up to the others now.")
                .withStyle(ChatFormatting.GRAY)));
        notes.add(p.getGameProfile().name() + " blacked out twice and sat out the rest");
        director.programme().log("Unmasking: " + p.getGameProfile().name() + " blacked out again and is out of the show");
    }

    private void blackout(ServerPlayer p) {
        UUID id = p.getUUID();
        blackedOut.add(id);
        lastBlackout = director.ticks();
        String name = p.getGameProfile().name();
        if (director.danger() != Danger.OFF) {
            p.setHealth(BLACKOUT_HEALTH);
            p.getFoodData().setSaturation(0);
            p.getFoodData().setFoodLevel(Math.min(p.getFoodData().getFoodLevel(), 14));
            p.clearFire();
        }
        ModEffects.give(p, new MobEffectInstance(MobEffects.BLINDNESS, 80, 0, false, false));
        ModEffects.give(p, new MobEffectInstance(MobEffects.SLOWNESS, 80, 1, false, false));
        Stagecraft.soundFor(p, SoundEvents.WARDEN_HEARTBEAT, SoundSource.HOSTILE, p.position(), 1.0F, 0.6F);

        BlockPos from = p.blockPosition();
        List<BlockPos> chests = new ArrayList<>();
        for (int i = 0; i < 3; i++) {
            BlockPos c = chestSpot(from, chests);
            if (c != null) chests.add(c);
        }
        String where;
        if (chests.isEmpty()) {
            where = "kept their things (nowhere to hide them)";
        } else {
            int real = random.nextInt(chests.size());
            for (int i = 0; i < chests.size(); i++) {
                BlockPos c = chests.get(i);
                level.setBlock(c, Blocks.CHEST.defaultBlockState().setValue(ChestBlock.FACING, Direction.NORTH)
                        .setValue(ChestBlock.TYPE, ChestType.SINGLE), 3);
                if (i == real) {
                    packInto(p, c);
                } else if (level.getBlockEntity(c) instanceof ChestBlockEntity decoy && random.nextBoolean()) {
                    ItemStack note = new ItemStack(Items.PAPER);
                    note.set(DataComponents.CUSTOM_NAME, Component.literal("a torn page: \"line?\""));
                    decoy.setItem(random.nextInt(27), note);
                }
            }
            where = "their things went into one of " + chests.size() + " chests near " + from.toShortString()
                    + " (the real one at " + chests.get(real).toShortString() + ")";
        }
        BlockPos wake = spot(from, 10, 25, true);
        // Not from inside the damage event: a tick later, so the client takes the teleport cleanly.
        if (wake != null) director.schedule(1, () -> {
            ServerPlayer now = director.server().getPlayerList().getPlayer(id);
            if (now != null && now.level() == level && now.isAlive()) {
                dev.understudy.Mc.teleport(now, level, wake.getX() + 0.5, wake.getY(), wake.getZ() + 0.5, now.getYRot(), now.getXRot());
            }
        });
        p.connection.send(new ClientboundSetTitlesAnimationPacket(5, 50, 20));
        p.connection.send(new ClientboundSetTitleTextPacket(Component.literal("BLACKOUT").withStyle(ChatFormatting.DARK_RED)));
        p.connection.send(new ClientboundSetSubtitleTextPacket(Component.literal("You wake up somewhere else.")
                .withStyle(ChatFormatting.GRAY)));
        if (!chests.isEmpty()) {
            p.sendSystemMessage(Component.literal("Your things are in one of the chests nearby.")
                    .withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC));
        }
        notes.add(name + " blacked out; " + where);
        director.programme().log("Unmasking: " + name + " blacked out; " + where);
    }

    /** Everything they carry (armour and off hand too) into the chest. Anything that doesn't fit stays with them. */
    private void packInto(ServerPlayer p, BlockPos at) {
        if (!(level.getBlockEntity(at) instanceof ChestBlockEntity chest)) return;
        Inventory inv = p.getInventory();
        List<ItemStack> moving = new ArrayList<>();
        int room = chest.getContainerSize();
        for (int i = 0; i < inv.getContainerSize() && moving.size() < room; i++) {
            if (!inv.getItem(i).isEmpty()) moving.add(inv.getItem(i).copy());
        }
        // Written to disk before anything moves, so a crash mid-blackout can't lose it.
        Safekeeping.before(director, p.getUUID(), "blackout", level, at.asLong(), dev.understudy.data.Custody.NO_POS,
                moving);
        int slot = 0;
        for (int i = 0; i < inv.getContainerSize() && slot < chest.getContainerSize(); i++) {
            ItemStack s = inv.getItem(i);
            if (s.isEmpty()) continue;
            chest.setItem(slot++, inv.removeItemNoUpdate(i));
        }
        chest.setChanged();
        p.inventoryMenu.broadcastChanges();
    }

    // ---------------------------------------------------------------- places

    /** A natural, empty spot on natural ground, outside anyone's base, 6-20 blocks from {@code from}. */
    @Nullable
    private BlockPos chestSpot(BlockPos from, List<BlockPos> taken) {
        for (int attempt = 0; attempt < 80; attempt++) {
            BlockPos c = ring(from, 6, 20);
            for (int dy = 6; dy >= -6; dy--) {
                BlockPos at = c.above(dy);
                if (!Director.standable(level, at)) continue;
                BlockState here = level.getBlockState(at);
                if (!here.isAir()) continue;
                if (!Stagecraft.isNatural(level.getBlockState(at.below()))) continue;
                if (Stagecraft.protectedBuild(director.data(), level, at) || Stagecraft.nearSpawn(level, at)) continue;
                if (!level.getEntities(null, new net.minecraft.world.phys.AABB(at)).isEmpty()) continue;
                boolean besideChest = false;
                for (Direction dir : Direction.Plane.HORIZONTAL) {
                    BlockPos beside = at.relative(dir);
                    if (!level.isLoaded(beside) || level.getBlockState(beside).getBlock() instanceof ChestBlock) besideChest = true;
                }
                if (besideChest) continue;
                boolean free = true;
                for (BlockPos t : taken) if (t.closerThan(at, 3)) free = false;
                if (free) return at.immutable();
                break;
            }
        }
        return null;
    }

    /** Somewhere to stand, {@code min}-{@code max} blocks away (optionally out of the clone's sight). */
    @Nullable
    private BlockPos spot(BlockPos from, int min, int max, boolean awayFromClone) {
        BlockPos fallback = null;
        for (int attempt = 0; attempt < 60; attempt++) {
            BlockPos c = ring(from, min, max);
            for (int dy = 6; dy >= -6; dy--) {
                BlockPos at = c.above(dy);
                if (!Director.standable(level, at) || !level.getBlockState(at).getFluidState().isEmpty()) continue;
                if (!awayFromClone || body == null || !seenFrom(body.getEyePosition(), at)) return at.immutable();
                if (fallback == null) fallback = at.immutable();
                break;
            }
        }
        return fallback;
    }

    /** {@code min}-{@code max} blocks from the group where none of them can see. */
    @Nullable
    private BlockPos hiddenSpot(BlockPos from, List<ServerPlayer> alive, int min, int max) {
        for (int attempt = 0; attempt < 80; attempt++) {
            BlockPos c = ring(from, min, max);
            for (int dy = 6; dy >= -6; dy--) {
                BlockPos at = c.above(dy);
                if (!Director.standable(level, at)) continue;
                boolean seen = false;
                for (ServerPlayer p : alive) if (seenFrom(p.getEyePosition(), at)) seen = true;
                if (!seen) return at.immutable();
                break;
            }
        }
        return null;
    }

    @Nullable
    private BlockPos spotBehind(ServerPlayer target) {
        Vec3 back = Stagecraft.flatLook(target).scale(-1);
        for (int d = 6; d >= 3; d--) {
            BlockPos c = BlockPos.containing(target.position().add(back.scale(d)));
            for (int dy = 2; dy >= -2; dy--) {
                if (Director.standable(level, c.above(dy))) return c.above(dy).immutable();
            }
        }
        return null;
    }

    private boolean seenFrom(Vec3 eye, BlockPos at) {
        Vec3 head = Vec3.atBottomCenterOf(at).add(0, 1.6, 0);
        return level.clip(new ClipContext(eye, head, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE,
                net.minecraft.world.phys.shapes.CollisionContext.empty())).getType() == HitResult.Type.MISS;
    }

    private BlockPos ring(BlockPos from, int min, int max) {
        double angle = random.nextDouble() * Math.PI * 2;
        double d = min + random.nextDouble() * (max - min);
        return from.offset((int) Math.round(Math.cos(angle) * d), 0, (int) Math.round(Math.sin(angle) * d));
    }

    // ---------------------------------------------------------------- the end

    void onPlayerLeft(ServerPlayer p) {
        UUID id = p.getUUID();
        if (!participants.remove(id)) return;
        dimmed.remove(id);
        lightsNear.remove(id);
        nextBeat.remove(id);
        panicUntil.remove(id);
        removeEffects(p);
    }

    /** Lights back, heartbeat and music off, the dark lifted. */
    private void restoreAll() {
        for (UUID id : new ArrayList<>(dimmed.keySet())) lightsBack(id);
        for (ServerPlayer p : players()) {
            removeEffects(p);
        }
    }

    private void removeEffects(ServerPlayer p) {
        if (director.danger() == Danger.OFF) p.removeEffect(MobEffects.SLOWNESS);
        p.connection.send(new ClientboundStopSoundPacket(SoundEvents.MUSIC_BIOME_DEEP_DARK.value().location(), SoundSource.MUSIC));
        p.connection.send(new ClientboundStopSoundPacket(SoundEvents.AMBIENT_CAVE.value().location(), SoundSource.AMBIENT));
        p.connection.send(new ClientboundStopSoundPacket(SoundEvents.AMBIENT_SOUL_SAND_VALLEY_MOOD.value().location(), SoundSource.AMBIENT));
        p.removeEffect(MobEffects.DARKNESS);
        p.removeEffect(MobEffects.BLINDNESS);
    }

    /** Ends it without a result (server stopping, story reset, cut by the stage manager). */
    void cut(String why) {
        if (phase == Phase.OVER) return;
        phase = Phase.OVER;
        restoreAll();
        if (body != null && !body.isRemoved()) body.discard();
        director.programme().log("The Unmasking was cut: " + why);
    }

    private void end(boolean won, String why) {
        if (phase == Phase.OVER) return;
        phase = Phase.OVER;
        restoreAll();
        UnderstudyEntity e = body;
        if (e != null && !e.isRemoved()) e.discard();
        if (body == null) {
            // It never appeared: nothing to remember.
            director.programme().log("The Unmasking faded before it began: " + why);
            return;
        }
        UnderstudyData data = director.data();
        data.season.recordUnmasking(won);
        CastMember worn = lastWorn == null ? null : data.cast.get(lastWorn);
        String title;
        String subtitle;
        String summary;
        if (won) {
            title = "THE LIGHTS COME BACK";
            subtitle = "You saw through it. This time.";
            summary = "The Unmasking: seen through after " + exposures + " exposure(s) (" + why + ").";
        } else {
            String face = worn == null ? "nobody's face" : worn.name + "'s face";
            title = "IT WALKED AWAY";
            subtitle = "Wearing " + face + ".";
            summary = "The Unmasking: it walked away wearing " + face + " (" + why + ").";
            if (worn != null && worn.isCast()) data.nextRole = worn.id;
        }
        if (!notes.isEmpty()) summary += " " + String.join("; ", notes) + ".";
        data.addPlaybill(new PlaybillEntry(System.currentTimeMillis(), worn == null ? "The Understudy" : worn.name,
                List.copyOf(witnesses), List.of(), 0, summary));
        for (ServerPlayer p : players()) {
            p.connection.send(new ClientboundSetTitlesAnimationPacket(10, 80, 30));
            p.connection.send(new ClientboundSetTitleTextPacket(Component.literal(title).withStyle(ChatFormatting.DARK_RED)));
            p.connection.send(new ClientboundSetSubtitleTextPacket(Component.literal(subtitle).withStyle(ChatFormatting.GRAY)));
        }
        data.setDirty();
    }

    String describe() {
        long now = director.ticks();
        return switch (phase) {
            case WARNING -> "warning: it appears in ~" + Math.max(0, (WARNING_TICKS - (now - startTick)) / 20) + "s";
            case ACTIVE -> String.format(java.util.Locale.ROOT, "active: clone %.0f/%.0f, %s, %ds left, %d blackout(s)",
                    health, maxHealth, exposed() ? "EXPOSED" : "hidden", Math.max(0, (endTick - now) / 20), blackedOut.size());
            case BOW -> "taking a bow";
            case OVER -> "over";
        };
    }
}
