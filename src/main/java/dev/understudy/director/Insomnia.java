package dev.understudy.director;

import dev.understudy.UnderstudyMod;
import dev.understudy.data.CastMember;
import dev.understudy.data.Danger;
import dev.understudy.data.PlaybillEntry;
import dev.understudy.data.Season;
import dev.understudy.entity.UnderstudyEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Container;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Nights are not for sleeping.
 * <ul>
 *   <li><b>Occupied</b>: someone is already in your bed. It's wearing your face. Look away and it's gone; try
 *       again and you can sleep.</li>
 *   <li><b>Wake</b>: you fall asleep, and wake up a moment later with it standing at the foot of the bed. You can
 *       go back to sleep.</li>
 * </ul>
 * At most one player on the server gets one of these per night, and it never stops the night being skipped: the
 * refusal only lasts one try.
 */
final class Insomnia {
    enum Kind {
        OCCUPIED, WAKE;

        String id() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    private static final int VISION_MAX_TICKS = 200;

    private final Director director;
    private final RandomSource random = RandomSource.create();
    /** The night each player's sleep was last decided, so it's rolled once per night. */
    private final Map<UUID, Long> decided = new HashMap<>();
    private final Map<UUID, Kind> armed = new HashMap<>();
    private final Map<UUID, Long> wakeAt = new HashMap<>();
    /** The last night anyone on the server got a bed scare: at most one per night. */
    private long lastScareNight = Long.MIN_VALUE;
    @Nullable private Vision vision;

    private static final class Vision {
        final UUID viewerId;
        final ServerLevel level;
        final UnderstudyEntity body;
        final long start;
        final int maxTicks;
        boolean seen;
        long risenAt = -1;

        Vision(UUID viewerId, ServerLevel level, UnderstudyEntity body, long start, int maxTicks) {
            this.viewerId = viewerId;
            this.level = level;
            this.body = body;
            this.start = start;
            this.maxTicks = maxTicks;
        }
    }

    Insomnia(Director director) {
        this.director = director;
    }

    boolean busy() {
        return vision != null;
    }

    boolean owns(UnderstudyEntity body) {
        return vision != null && vision.body == body;
    }

    /** Touched or caught in the spotlight: it's gone (the bed stays "occupied" though). */
    void dismiss(UnderstudyEntity body) {
        if (owns(body)) endVision();
    }

    /**
     * Which night it is. A night belongs to the day it started on, so 1 a.m. is still the same night: night N runs
     * from noon of day N to noon of day N+1 (sleeping is only possible from dusk, ~12542, to dawn, ~23460).
     */
    static long night(long dayTime) {
        return Math.floorDiv(dayTime - 12000L, 24000L);
    }

    private long night() {
        return night(director.server().overworld().getDayTime());
    }

    /** Stage-manager cue: the next time {@code p} tries to sleep, this happens. */
    void arm(ServerPlayer p, Kind kind) {
        armed.put(p.getUUID(), kind);
    }

    // ---------------------------------------------------------------- trying to sleep

    /** @return a reason they can't sleep, or null to let vanilla decide */
    @Nullable
    Player.BedSleepingProblem allowSleep(ServerPlayer p, BlockPos head) {
        // Clicking a bed by day only sets the spawn point: nothing to do with sleep. Too far away: vanilla says so.
        if (!p.level().isNight() && !p.level().isThundering()) return null;
        if (p.position().distanceTo(Vec3.atBottomCenterOf(head)) > 3.5) return null;
        long night = night();
        // A stage-manager cue always wins.
        Kind kind = armed.remove(p.getUUID());
        if (kind == null) kind = roll(p, night);
        if (kind == null) return null;
        decided.put(p.getUUID(), night);
        lastScareNight = night;
        switch (kind) {
            case OCCUPIED -> {
                if (!showInBed(p, head)) return null;
                note(p, "someone was asleep in their bed, wearing their face");
                // Only this one try: the next click sleeps normally, so the night can still be skipped.
                return refuse(p, head);
            }
            case WAKE -> {
                wakeAt.put(p.getUUID(), director.ticks() + 50 + random.nextInt(30));
                return null;
            }
            default -> {
                return null;
            }
        }
    }

    @Nullable
    private Kind roll(ServerPlayer p, long night) {
        Long last = decided.get(p.getUUID());
        if (last != null && last == night) return null;
        decided.put(p.getUUID(), night);
        if (lastScareNight == night) return null;
        if (!director.running()) return null;
        Season.Stage stage = director.stage();
        if (stage == Season.Stage.REHEARSAL || director.huntActive()) return null;
        double chance = director.data().intensity.sleeplessChance * (1 + 0.25 * director.data().season.rage);
        if (random.nextDouble() > chance) return null;
        if (stage == Season.Stage.DANGEROUS && random.nextBoolean()) return Kind.WAKE;
        return Kind.OCCUPIED;
    }

    /**
     * Fabric asks before vanilla sets the spawn point, so a refused night would otherwise not make this their bed.
     * Set it the way vanilla does ("Respawn point set"), then refuse.
     */
    private static Player.BedSleepingProblem refuse(ServerPlayer p, BlockPos head) {
        p.setRespawnPosition(p.level().dimension(), head, p.getYRot(), false, true);
        p.displayClientMessage(Component.translatable("block.minecraft.bed.occupied"), true);
        return Player.BedSleepingProblem.OTHER_PROBLEM;
    }

    /** Puts a body in the bed, wearing the player's own face (or its true form, if they aren't in the cast). */
    private boolean showInBed(ServerPlayer p, BlockPos head) {
        if (vision != null) return false;
        ServerLevel level = (ServerLevel) p.level();
        BlockState bed = level.getBlockState(head);
        if (!(bed.getBlock() instanceof BedBlock)) return false;
        UnderstudyEntity body = UnderstudyMod.UNDERSTUDY.create(level);
        if (body == null) return false;
        body.setOnlyVisibleTo(p.getUUID());
        body.setCast(p.getUUID(), p.getGameProfile().getName());
        CastMember me = director.data().cast.get(p.getUUID());
        if (me == null || !me.isCast()) body.revealTrueForm();
        body.setCustomNameVisible(false);
        body.setNoAi(true);
        body.moveTo(head.getX() + 0.5, head.getY() + 0.6875, head.getZ() + 0.5, 0F, 0F);
        body.setSleepingPos(head);
        body.setPose(Pose.SLEEPING);
        level.addFreshEntity(body);
        vision = new Vision(p.getUUID(), level, body, director.ticks(), VISION_MAX_TICKS);
        Stagecraft.stopMusic(p);
        return true;
    }

    // ---------------------------------------------------------------- waking up

    void tick() {
        tickVision();
        if (wakeAt.isEmpty()) return;
        long now = director.ticks();
        var it = wakeAt.entrySet().iterator();
        while (it.hasNext()) {
            var e = it.next();
            if (now < e.getValue()) continue;
            it.remove();
            ServerPlayer p = director.server().getPlayerList().getPlayer(e.getKey());
            if (p == null || !p.isSleeping()) continue;
            wake(p);
        }
    }

    /** They wake with a start. It's standing at the foot of the bed, staring. */
    private void wake(ServerPlayer p) {
        BlockPos head = p.getSleepingPos().orElse(null);
        p.stopSleepInBed(true, true);
        Stagecraft.stopMusic(p);
        Stagecraft.soundFor(p, SoundEvents.BELL_RESONATE, SoundSource.HOSTILE, p.getEyePosition(), 1.0F, 0.5F);
        p.addEffect(new MobEffectInstance(MobEffects.DARKNESS, 60, 0, false, false));
        note(p, "woke up in the night. It was standing at the foot of the bed");
        if (head == null || vision != null) return;
        ServerLevel level = (ServerLevel) p.level();
        BlockState bed = level.getBlockState(head);
        if (!(bed.getBlock() instanceof BedBlock)) return;
        Direction facing = bed.getValue(BedBlock.FACING);
        // Two blocks past the foot of the bed.
        BlockPos stand = head.relative(facing.getOpposite(), 2);
        if (!Director.standable(level, stand)) stand = head.relative(facing.getOpposite(), 3);
        if (!Director.standable(level, stand)) return;
        UnderstudyEntity body = UnderstudyMod.UNDERSTUDY.create(level);
        if (body == null) return;
        body.setOnlyVisibleTo(p.getUUID());
        body.setCast(p.getUUID(), p.getGameProfile().getName());
        body.revealTrueForm();
        body.setNoAi(true);
        Vec3 to = p.position().subtract(Vec3.atBottomCenterOf(stand));
        float yaw = (float) (Mth.atan2(to.z, to.x) * Mth.RAD_TO_DEG) - 90F;
        body.moveTo(stand.getX() + 0.5, stand.getY(), stand.getZ() + 0.5, yaw, 0F);
        body.setYHeadRot(yaw);
        body.setYBodyRot(yaw);
        level.addFreshEntity(body);
        vision = new Vision(p.getUUID(), level, body, director.ticks(), 30);
    }

    private void tickVision() {
        Vision v = vision;
        if (v == null) return;
        ServerPlayer viewer = director.server().getPlayerList().getPlayer(v.viewerId);
        long age = director.ticks() - v.start;
        if (viewer == null || viewer.level() != v.level || v.body.isRemoved() || age > v.maxTicks
                || viewer.distanceTo(v.body) > 10) {
            endVision();
            return;
        }
        if (v.risenAt >= 0) {
            // It sat up: it stares at them for a moment, then it's gone.
            v.body.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES, viewer.getEyePosition());
            if (director.ticks() - v.risenAt > 30) {
                Stagecraft.soundFor(viewer, SoundEvents.ALLAY_ITEM_TAKEN, SoundSource.HOSTILE, v.body.position(), 0.6F, 0.4F);
                endVision();
            }
            return;
        }
        BlockPos bed = v.body.getSleepingPos().orElse(null);
        if (bed == null || !v.level.isLoaded(bed) || !(v.level.getBlockState(bed).getBlock() instanceof BedBlock)) {
            // The bed was broken (or pushed, burnt, blown up) under it.
            rise(v, viewer);
            return;
        }
        boolean looking = SplitCast.isLookingAt(viewer, v.body)
                || viewer.getViewVector(1.0F).dot(v.body.position().subtract(viewer.getEyePosition()).normalize()) > 0.6;
        if (looking) v.seen = true;
        else if (v.seen && age > 20) endVision();   // looked away: gone
    }

    private void rise(Vision v, ServerPlayer viewer) {
        v.risenAt = director.ticks();
        BlockPos at = v.body.getSleepingPos().orElse(v.body.blockPosition());
        v.body.stopSleeping();
        v.body.setPose(Pose.STANDING);
        v.body.moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5);
        v.body.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES, viewer.getEyePosition());
        Stagecraft.stopMusic(viewer);
        Stagecraft.soundFor(viewer, SoundEvents.WOOL_BREAK, SoundSource.HOSTILE, v.body.position(), 0.8F, 0.5F);
        note(viewer, "broke the bed it was sleeping in. It sat up and looked at them");
    }

    private void endVision() {
        Vision v = vision;
        vision = null;
        if (v != null && !v.body.isRemoved()) v.body.discard();
    }

    // ---------------------------------------------------------------- the stolen bed

    void onPlayerLeft(UUID id) {
        wakeAt.remove(id);
        if (vision != null && vision.viewerId.equals(id)) endVision();
    }

    void end() {
        endVision();
        wakeAt.clear();
    }

    void reset() {
        end();
        decided.clear();
        armed.clear();
        lastScareNight = Long.MIN_VALUE;
    }

    private void note(ServerPlayer p, String what) {
        String name = p.getGameProfile().getName();
        director.data().addPlaybill(new PlaybillEntry(System.currentTimeMillis(), "nobody", List.of(name), List.of(), 0,
                "only " + name + " (night): " + what), false);
    }
}
