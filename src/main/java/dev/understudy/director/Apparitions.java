package dev.understudy.director;

import dev.understudy.UnderstudyMod;
import dev.understudy.data.CastMember;
import dev.understudy.data.PlaybillEntry;
import dev.understudy.entity.UnderstudyEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.game.ClientboundHurtAnimationPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.UUID;

/**
 * The two things that are only ever there when you're not looking. Both are visible to one player only.
 * <ul>
 *   <li><b>Behind you</b>: it stands right behind you, breathing. Turn around and it's in your face.
 *       If you never turn around, the Playbill tells you how long it stood there.</li>
 *   <li><b>The follower</b>: it walks your exact path, a few seconds behind. Look at it and it stops.
 *       Look away and it's closer. If it reaches you, you feel it.</li>
 * </ul>
 */
final class Apparitions {
    private static final int BEHIND_MAX_TICKS = 400;
    private static final int FOLLOW_MAX_TICKS = 1200;

    private final Director director;
    @Nullable private Apparition current;

    private enum Kind { BEHIND, FOLLOWER }

    private static final class Apparition {
        final Kind kind;
        final UUID viewerId;
        final String viewerName;
        final ServerLevel level;
        final UnderstudyEntity body;
        final long start;
        @Nullable final String castName;
        long trailTick;
        int seenTicks;
        boolean struck;
        int hops;

        Apparition(Kind kind, ServerPlayer viewer, UnderstudyEntity body, long start, @Nullable String castName) {
            this.kind = kind;
            this.viewerId = viewer.getUUID();
            this.viewerName = viewer.getGameProfile().name();
            this.level = (ServerLevel) viewer.level();
            this.body = body;
            this.start = start;
            this.castName = castName;
        }
    }

    Apparitions(Director director) {
        this.director = director;
    }

    boolean busy() {
        return current != null;
    }

    boolean involves(UUID id) {
        return current != null && current.viewerId.equals(id);
    }

    boolean owns(UnderstudyEntity body) {
        return current != null && current.body == body;
    }

    // ---------------------------------------------------------------- behind you

    @Nullable
    String behindYou(ServerPlayer viewer) {
        if (current != null) return "Something else is already following someone.";
        ServerLevel level = (ServerLevel) viewer.level();
        BlockPos spot = spotBehind(level, viewer);
        if (spot == null) return "No room behind " + viewer.getGameProfile().name()
                + ": they need 2 free blocks of air somewhere behind or beside them. Step away from the wall and cue it again.";
        UnderstudyEntity body = trueForm(level, viewer);
        if (body == null) return "Could not create the body.";
        place(body, spot, viewer);
        body.setNoAi(true);
        level.addFreshEntity(body);
        current = new Apparition(Kind.BEHIND, viewer, body, director.ticks(), null);
        Stagecraft.stopMusic(viewer);
        UUID id = viewer.getUUID();
        director.schedule(30, () -> {
            ServerPlayer v = director.server().getPlayerList().getPlayer(id);
            if (v != null && current != null && current.body == body) {
                Stagecraft.soundFor(v, SoundEvents.PLAYER_BREATH, SoundSource.HOSTILE, body.getEyePosition(), 1.0F, 0.6F);
            }
        });
        return null;
    }

    /**
     * A spot to stand just behind them, out of view. Straight behind first, then behind-left and behind-right, and
     * as far round as their side (still outside their field of view), so a wall at their back doesn't stop it.
     */
    @Nullable
    private static BlockPos spotBehind(ServerLevel level, ServerPlayer viewer) {
        Vec3 back = Stagecraft.flatLook(viewer).scale(-1);
        for (int angle : new int[]{0, 30, -30, 55, -55, 80, -80}) {
            double r = Math.toRadians(angle);
            Vec3 dir = new Vec3(back.x * Math.cos(r) - back.z * Math.sin(r), 0, back.x * Math.sin(r) + back.z * Math.cos(r));
            for (double dist : new double[]{1.8, 2.4, 1.4, 3.0}) {
                BlockPos base = BlockPos.containing(viewer.position().add(dir.scale(dist)));
                for (int dy : new int[]{0, -1, 1}) {
                    BlockPos p = base.above(dy);
                    if (Director.standable(level, p) && clearBetween(level, viewer, p)) return p;
                }
            }
        }
        return null;
    }

    /** Nothing solid between them and the spot: it's really behind them, not on the other side of a wall. */
    private static boolean clearBetween(ServerLevel level, ServerPlayer viewer, BlockPos p) {
        Vec3 head = Vec3.atBottomCenterOf(p).add(0, 1.5, 0);
        return level.clip(new net.minecraft.world.level.ClipContext(viewer.getEyePosition(), head,
                net.minecraft.world.level.ClipContext.Block.COLLIDER, net.minecraft.world.level.ClipContext.Fluid.NONE,
                net.minecraft.world.phys.shapes.CollisionContext.empty())).getType() == net.minecraft.world.phys.HitResult.Type.MISS;
    }

    private void tickBehind(Apparition a, ServerPlayer viewer, long now) {
        UnderstudyEntity body = a.body;
        if (a.struck) return;
        Vec3 toBody = body.getEyePosition().subtract(viewer.getEyePosition());
        double dot = viewer.getViewVector(1.0F).dot(toBody.normalize());
        if (dot > 0.8 && viewer.hasLineOfSight(body)) {
            strike(a, viewer, "turned around. It was right there");
            return;
        }
        // Stay behind them while they move, but never jump into view.
        if (dot < 0.1 && body.position().distanceTo(viewer.position()) > 4) {
            BlockPos spot = spotBehind(a.level, viewer);
            if (spot != null) place(body, spot, viewer);
        }
        face(body, viewer);
        if (now - a.start > BEHIND_MAX_TICKS) {
            end("stood right behind them for " + (BEHIND_MAX_TICKS / 20) + " seconds. They never turned around");
        }
    }

    // ---------------------------------------------------------------- the follower

    @Nullable
    String follower(ServerPlayer viewer) {
        if (current != null) return "Something else is already following someone.";
        ServerLevel level = (ServerLevel) viewer.level();
        String dim = level.dimension().identifier().toString();
        long now = director.ticks();
        Director.TrailPoint start = null;
        for (Director.TrailPoint t : director.trail(viewer.getUUID())) {
            if (!t.dimension().equals(dim) || now - t.tick() < 100) continue;
            if (t.pos().distanceTo(viewer.position()) >= 14) start = t;   // newest-first: keeps the oldest far one
        }
        if (start == null) return viewer.getGameProfile().name() + " hasn't walked far enough in the last 20 seconds.";
        BlockPos spot = BlockPos.containing(start.pos());
        if (!Director.standable(level, spot)) return "Their path behind them isn't solid ground.";

        CastMember face = farFriend(viewer);
        UnderstudyEntity body = UnderstudyMod.UNDERSTUDY.create(level, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
        if (body == null) return "Could not create the body.";
        body.setOnlyVisibleTo(viewer.getUUID());
        if (face != null) {
            body.setCast(face.id, face.name);
        } else {
            body.setCast(viewer.getUUID(), viewer.getGameProfile().name());
            body.revealTrueForm();
        }
        body.finalizeSpawn(level, level.getCurrentDifficultyAt(spot), EntitySpawnReason.COMMAND, null);
        body.setNoAi(true);   // it never walks: it's simply further along your path whenever you look away
        place(body, spot, viewer);
        level.addFreshEntity(body);
        Apparition a = new Apparition(Kind.FOLLOWER, viewer, body, now, face == null ? null : face.name);
        a.trailTick = start.tick();
        current = a;
        return null;
    }

    /** An online friend whose real self is far away: it can wear their face. */
    @Nullable
    private CastMember farFriend(ServerPlayer viewer) {
        for (ServerPlayer p : director.server().getPlayerList().getPlayers()) {
            if (p == viewer || p.isSpectator()) continue;
            if (p.level() == viewer.level() && p.distanceTo(viewer) < 96) continue;
            CastMember m = director.data().cast.get(p.getUUID());
            if (m != null && m.isCast()) return m;
        }
        return null;
    }

    private void tickFollower(Apparition a, ServerPlayer viewer, long now) {
        UnderstudyEntity body = a.body;
        if (a.struck) return;
        if (now - a.start > FOLLOW_MAX_TICKS) {
            end("followed their path for a minute" + (a.hops > 0 ? ", " + a.hops + " steps closer" : ""));
            return;
        }
        if (now % 10 != 0) return;
        Vec3 toBody = body.getEyePosition().subtract(viewer.getEyePosition());
        boolean seen = viewer.hasLineOfSight(body) && viewer.getViewVector(1.0F).dot(toBody.normalize()) > 0.5;
        if (seen) {
            face(body, viewer);
            a.seenTicks += 10;
            if (a.seenTicks >= 100) end("was stared at until it stepped out of sight");
            return;
        }
        double d = body.distanceTo(viewer);
        if (d < 4) {
            strike(a, viewer, "followed their exact path and caught up");
            return;
        }
        // Unseen: it's a little further along their path.
        String dim = a.level.dimension().identifier().toString();
        Director.TrailPoint next = null;
        for (Director.TrailPoint t : director.trail(viewer.getUUID())) {
            if (!t.dimension().equals(dim) || t.tick() <= a.trailTick + 20) continue;
            next = t;   // newest-first: ends on the oldest point that is newer than where it stands
        }
        if (next == null) return;
        BlockPos spot = BlockPos.containing(next.pos());
        if (!Director.standable(a.level, spot)) {
            a.trailTick = next.tick();
            return;
        }
        a.trailTick = next.tick();
        place(body, spot, viewer);
        a.hops++;
        Stagecraft.soundFor(viewer, Stagecraft.stepSound(a.level, body.position()), SoundSource.HOSTILE, body.position(), 0.25F, 0.8F);
    }

    // ---------------------------------------------------------------- shared

    /** The jumpscare: a scream, darkness, and it's in your face for a moment. Never any damage. */
    private void strike(Apparition a, ServerPlayer viewer, String outcome) {
        a.struck = true;
        UnderstudyEntity body = a.body;
        Vec3 face = viewer.getEyePosition().add(viewer.getViewVector(1.0F).scale(0.9));
        body.setNoAi(true);
        body.snapTo(face.x, face.y - body.getEyeHeight(), face.z, body.getYRot(), 0F);
        face(body, viewer);
        Stagecraft.stopMusic(viewer);
        Stagecraft.soundFor(viewer, SoundEvents.GHAST_SCREAM, SoundSource.HOSTILE, body.getEyePosition(), 1.0F, 0.5F);
        Stagecraft.soundFor(viewer, SoundEvents.BELL_RESONATE, SoundSource.HOSTILE, body.getEyePosition(), 1.0F, 0.5F);
        viewer.addEffect(new MobEffectInstance(MobEffects.DARKNESS, 50, 0, false, false));
        if (a.kind == Kind.FOLLOWER) viewer.connection.send(new ClientboundHurtAnimationPacket(viewer.getId(), 180F));
        director.schedule(8, () -> {
            if (current == a) end(outcome);
        });
    }

    private static void place(UnderstudyEntity body, BlockPos spot, ServerPlayer viewer) {
        Vec3 to = viewer.position().subtract(Vec3.atBottomCenterOf(spot));
        float yaw = (float) (Mth.atan2(to.z, to.x) * Mth.RAD_TO_DEG) - 90F;
        body.snapTo(spot.getX() + 0.5, spot.getY(), spot.getZ() + 0.5, yaw, 0F);
        body.setYHeadRot(yaw);
        body.setYBodyRot(yaw);
    }

    private static void face(UnderstudyEntity body, ServerPlayer viewer) {
        Vec3 to = viewer.position().subtract(body.position());
        float yaw = (float) (Mth.atan2(to.z, to.x) * Mth.RAD_TO_DEG) - 90F;
        body.setYRot(yaw);
        body.setYHeadRot(yaw);
        body.setYBodyRot(yaw);
    }

    @Nullable
    private static UnderstudyEntity trueForm(ServerLevel level, ServerPlayer viewer) {
        UnderstudyEntity body = UnderstudyMod.UNDERSTUDY.create(level, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
        if (body == null) return null;
        body.setOnlyVisibleTo(viewer.getUUID());
        body.setCast(viewer.getUUID(), viewer.getGameProfile().name());
        body.revealTrueForm();
        return body;
    }

    void tick() {
        Apparition a = current;
        if (a == null) return;
        ServerPlayer viewer = director.server().getPlayerList().getPlayer(a.viewerId);
        if (viewer == null || viewer.level() != a.level || a.body.isRemoved() || !viewer.isAlive()) {
            end("they left");
            return;
        }
        long now = director.ticks();
        if (a.kind == Kind.BEHIND) tickBehind(a, viewer, now);
        else tickFollower(a, viewer, now);
    }

    /** Spotlight on it: gone, with a bell. */
    void onSpotlight(UnderstudyEntity body) {
        if (!owns(body)) return;
        ServerPlayer v = director.server().getPlayerList().getPlayer(current.viewerId);
        if (v != null) Stagecraft.soundFor(v, SoundEvents.BELL_RESONATE, SoundSource.HOSTILE, body.position(), 1.0F, 0.5F);
        end("was caught in the spotlight");
    }

    void onTouched(UnderstudyEntity body) {
        if (owns(body) && !current.struck) end("vanished when touched");
    }

    void onPlayerLeft(UUID id) {
        if (current != null && current.viewerId.equals(id)) end("they left");
    }

    void end(String outcome) {
        Apparition a = current;
        if (a == null) return;
        current = null;
        if (!a.body.isRemoved()) a.body.discard();
        if (outcome.equals("they left") || outcome.equals("cut")) return;
        String what = a.kind == Kind.BEHIND ? "(behind you)" : "(follower)";
        director.data().addPlaybill(new PlaybillEntry(System.currentTimeMillis(), a.castName == null ? "nobody" : a.castName,
                List.of(a.viewerName), List.of(), 0, "only " + a.viewerName + " " + what + ": it " + outcome));
    }
}
