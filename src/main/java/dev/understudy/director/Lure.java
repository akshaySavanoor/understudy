package dev.understudy.director;

import dev.understudy.UnderstudyMod;
import dev.understudy.data.CastMember;
import dev.understudy.data.PlaybillEntry;
import dev.understudy.entity.UnderstudyEntity;
import dev.understudy.voice.Voice;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.game.ClientboundPlayerInfoRemovePacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.util.DefaultRandomPos;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * A friend calls you over. Never the same bait twice, and never a fixed message:
 * <ol>
 *   <li><b>The call</b>: one of the friend's own lines that once really made someone walk over (any language),
 *       or their recorded voice from that direction, plus the sound of someone mining over there.</li>
 *   <li><b>The beckon</b>: as you get close, the friend stands at the spot (only you can see them), crouch-spams
 *       "come here" the way players do, and walks off out of sight.</li>
 *   <li><b>The ambush</b>: diamonds in the wall over a hollow floor, or the way back sealed, the lights going out,
 *       and something running at you that nobody else can see.</li>
 * </ol>
 * The spot is always somewhere the friend really goes.
 */
final class Lure {
    private static final int MAX_TICKS = 3600;
    private static final int FIGURE_MAX_TICKS = 700;
    private static final int RUSH_MAX_TICKS = 220;

    private final Director director;
    private final RandomSource random = RandomSource.create();
    final UUID targetId;
    final String targetName;
    final CastMember member;
    final ServerLevel level;
    final BlockPos dest;
    private final long startTick;
    private final double startDistance;
    private final String how;
    private double closest;
    private int noisesLeft = 3;
    private long nextNoiseTick;
    private boolean ambushed;

    @Nullable private UnderstudyEntity figure;
    private boolean figureDone;
    private boolean hiddenRow;
    private long figureStart;
    private long beckonStart = -1;
    private boolean leaving;
    private long unseenSince = -1;

    @Nullable private UnderstudyEntity rush;
    private long rushStart;
    private final List<String> outcome = new ArrayList<>();

    private Lure(Director director, ServerPlayer target, CastMember member, BlockPos dest, String how) {
        this.director = director;
        this.targetId = target.getUUID();
        this.targetName = target.getGameProfile().getName();
        this.member = member;
        this.level = (ServerLevel) target.level();
        this.dest = dest;
        this.startTick = director.ticks();
        this.startDistance = target.position().distanceTo(Vec3.atBottomCenterOf(dest));
        this.closest = startDistance;
        this.how = how;
        this.nextNoiseTick = startTick + 200;
    }

    /** @return the running lure, or an error message (as {@code String}) */
    static Object start(Director director, ServerPlayer target, CastMember member, boolean forced) {
        if (!member.isCast()) return member.name + " is not in the cast (no consent).";
        ServerLevel level = (ServerLevel) target.level();
        ServerPlayer real = director.server().getPlayerList().getPlayer(member.id);
        if (real == target && !forced) return "A player can't be lured by themselves.";
        if (!forced && real != null && real.level() == level && real.distanceTo(target) < 96) return "The real " + member.name + " is too close.";
        BlockPos dest = pickDestination(director, target, member, forced ? 12 : 30, 120);
        if (dest == null) return "No place " + member.name + " often goes is 30-120 blocks from " + target.getGameProfile().getName() + " in this dimension.";

        RandomSource random = RandomSource.create();
        String how;
        Vec3 toward = Stagecraft.toward(target.getEyePosition(), Vec3.atCenterOf(dest), 20);
        List<String> calls = member.chatConsent ? member.callLines.stream()
                .filter(l -> !director.data().lureUsed(target.getUUID(), l)).toList() : List.of();
        Stagecraft.stopMusic(target);
        if (!calls.isEmpty() && (random.nextFloat() < 0.7F || !canSpeak(member))) {
            String line = calls.get(random.nextInt(calls.size()));
            director.sendFakeChat(target, member, line);
            director.data().markLureUsed(target.getUUID(), line);
            how = "\"" + line + "\"";
        } else if (canSpeak(member) && Voice.playAt(member.id, level, toward, target.getUUID())) {
            how = "their voice";
        } else {
            how = "mining noises";
        }
        Lure lure = new Lure(director, target, member, dest, how);
        lure.noise(target);
        return lure;
    }

    private static boolean canSpeak(CastMember member) {
        return member.voiceConsent && Voice.hasClips(member.id);
    }

    @Nullable
    private static BlockPos pickDestination(Director director, ServerPlayer target, CastMember member, double min, double max) {
        ServerLevel level = (ServerLevel) target.level();
        Map<Long, int[]> cells = member.cells.get(level.dimension().location().toString());
        if (cells == null) return null;
        List<BlockPos> underground = new ArrayList<>();
        List<BlockPos> any = new ArrayList<>();
        for (int[] c : cells.values()) {
            BlockPos p = new BlockPos(c[0], c[1], c[2]);
            double d = Math.sqrt(target.distanceToSqr(Vec3.atBottomCenterOf(p)));
            if (d < min || d > max || !Director.standable(level, p)) continue;
            if (Stagecraft.nearSpawn(level, p)) continue;
            any.add(p);
            if (level.getBrightness(LightLayer.SKY, p.above()) == 0) underground.add(p);
        }
        RandomSource r = RandomSource.create();
        if (!underground.isEmpty()) return underground.get(r.nextInt(underground.size()));
        return any.isEmpty() ? null : any.get(r.nextInt(any.size()));
    }

    /** Pickaxe hits from the direction of the spot, as if someone is mining over there. */
    private void noise(ServerPlayer target) {
        Vec3 at = Stagecraft.toward(target.getEyePosition(), Vec3.atCenterOf(dest), 14);
        for (int i = 0; i < 4; i++) {
            director.schedule(i * 7 + random.nextInt(3), () -> {
                ServerPlayer t = director.server().getPlayerList().getPlayer(targetId);
                if (t != null && t.level() == level) {
                    Stagecraft.soundFor(t, dest.getY() < 0 ? SoundEvents.DEEPSLATE_HIT : SoundEvents.STONE_HIT,
                            SoundSource.PLAYERS, at, 0.6F, 0.8F + random.nextFloat() * 0.2F);
                }
            });
        }
    }

    boolean owns(UnderstudyEntity body) {
        return body == figure || body == rush;
    }

    /** @return false when the lure is over */
    boolean tick() {
        ServerPlayer target = director.server().getPlayerList().getPlayer(targetId);
        if (target == null || target.level() != level || !target.isAlive()) {
            finish("they left");
            return false;
        }
        long now = director.ticks();
        if (ambushed) return tickRush(target, now);

        if (now - startTick > MAX_TICKS) {
            finish(closest < startDistance - 15 ? "came looking, found nothing" : "ignored the call");
            return false;
        }
        double d = target.position().distanceTo(Vec3.atBottomCenterOf(dest));
        closest = Math.min(closest, d);
        if (noisesLeft > 0 && now >= nextNoiseTick && d > 20) {
            noisesLeft--;
            nextNoiseTick = now + 300;
            noise(target);
        }
        if (figure == null && !figureDone && d < 56 && d > 14) spawnFigure(target);
        if (figure != null) tickFigure(target, now);
        if (d < 7) ambush(target);
        return true;
    }

    // ---------------------------------------------------------------- the beckon

    private void spawnFigure(ServerPlayer target) {
        UnderstudyEntity body = UnderstudyMod.UNDERSTUDY.create(level);
        if (body == null) {
            figureDone = true;
            return;
        }
        body.setOnlyVisibleTo(targetId);
        body.setCast(member.id, member.name);
        Vec3 to = target.position().subtract(Vec3.atBottomCenterOf(dest));
        float yaw = (float) (Mth.atan2(to.z, to.x) * Mth.RAD_TO_DEG) - 90F;
        body.moveTo(dest.getX() + 0.5, dest.getY(), dest.getZ() + 0.5, yaw, 0F);
        body.setYHeadRot(yaw);
        body.finalizeSpawn(level, level.getCurrentDifficultyAt(dest), MobSpawnType.COMMAND, null);
        hiddenRow = director.server().getPlayerList().getPlayer(member.id) == null;
        if (hiddenRow) FakePresence.showRowTo(target, member, 50, false);
        level.addFreshEntity(body);
        figure = body;
        figureStart = director.ticks();
    }

    private void tickFigure(ServerPlayer target, long now) {
        UnderstudyEntity body = figure;
        if (body == null) return;
        if (body.isRemoved() || now - figureStart > FIGURE_MAX_TICKS || target.distanceTo(body) < 9) {
            removeFigure(target);
            return;
        }
        if (!leaving) body.getLookControl().setLookAt(target, 30F, 30F);
        if (beckonStart < 0) {
            if (SplitCast.isLookingAt(target, body)) beckonStart = now;
            return;
        }
        long t = now - beckonStart;
        if (t < 44) {
            // The universal Minecraft "come here": crouch, stand, crouch, stand.
            boolean down = (t / 5) % 2 == 0;
            body.setShiftKeyDown(down);
            body.setPose(down ? Pose.CROUCHING : Pose.STANDING);
            return;
        }
        if (!leaving) {
            leaving = true;
            body.setShiftKeyDown(false);
            body.setPose(Pose.STANDING);
            Vec3 away = DefaultRandomPos.getPosAway(body, 14, 5, target.position());
            if (away != null) body.getNavigation().moveTo(away.x, away.y, away.z, 1.0);
        }
        if (now % 5 == 0) {
            if (target.hasLineOfSight(body)) {
                unseenSince = -1;
            } else if (unseenSince < 0) {
                unseenSince = now;
            } else if (now - unseenSince > 30) {
                removeFigure(target);
            }
        }
    }

    private void removeFigure(@Nullable ServerPlayer target) {
        UnderstudyEntity body = figure;
        figure = null;
        figureDone = true;
        if (body != null && !body.isRemoved()) body.discard();
        if (hiddenRow && target != null && director.server().getPlayerList().getPlayer(member.id) == null) {
            target.connection.send(new ClientboundPlayerInfoRemovePacket(List.of(member.id)));
        }
        hiddenRow = false;
    }

    // ---------------------------------------------------------------- the ambush

    private void ambush(ServerPlayer target) {
        ambushed = true;
        removeFigure(target);
        Stagecraft.stopMusic(target);
        Traps traps = director.traps();
        boolean lethal = director.lethalTraps();
        if (traps.dangerousBudgetLeft(target) && traps.bait(target, lethal, false, member.name) == null) {
            outcome.add("diamonds in the wall");
            finish(null);
            return;
        }
        if (Stagecraft.underground(target) && traps.seal(target, false) == null) outcome.add("sealed in");
        if (traps.lightsOut(target) == null) outcome.add("lights out");
        if (startRush(target)) outcome.add("something ran at them");
        if (rush == null) finish(null);
    }

    private boolean startRush(ServerPlayer target) {
        Vec3 look = target.getViewVector(1.0F);
        for (int attempt = 0; attempt < 30; attempt++) {
            double dist = 10 + random.nextInt(5);
            double angle = Math.atan2(-look.z, -look.x) + (random.nextDouble() - 0.5) * 1.4;   // behind them
            BlockPos base = BlockPos.containing(target.getX() + Math.cos(angle) * dist, target.getY(), target.getZ() + Math.sin(angle) * dist);
            for (int dy = 3; dy >= -3; dy--) {
                BlockPos p = base.above(dy);
                if (!Director.standable(level, p)) continue;
                UnderstudyEntity body = UnderstudyMod.UNDERSTUDY.create(level);
                if (body == null) return false;
                body.setOnlyVisibleTo(targetId);
                body.setCast(member.id, member.name);
                body.revealTrueForm();
                body.moveTo(p.getX() + 0.5, p.getY(), p.getZ() + 0.5, 0F, 0F);
                body.finalizeSpawn(level, level.getCurrentDifficultyAt(p), MobSpawnType.COMMAND, null);
                var speed = body.getAttribute(Attributes.MOVEMENT_SPEED);
                if (speed != null) speed.setBaseValue(0.38);
                level.addFreshEntity(body);
                rush = body;
                rushStart = director.ticks();
                return true;
            }
        }
        return false;
    }

    private boolean tickRush(ServerPlayer target, long now) {
        UnderstudyEntity body = rush;
        if (body == null || body.isRemoved()) {
            finish(null);
            return false;
        }
        if (now - rushStart > RUSH_MAX_TICKS) {
            vanish(body);
            outcome.add("it gave up");
            finish(null);
            return false;
        }
        if (now % 5 == 0) body.getNavigation().moveTo(target, 1.0);
        body.getLookControl().setLookAt(target, 30F, 30F);
        double d = body.distanceTo(target);
        if (now % 10 == 0) {
            Stagecraft.soundFor(target, SoundEvents.WARDEN_HEARTBEAT, SoundSource.HOSTILE, target.position(),
                    (float) Mth.clamp(1.2 - d / 16.0, 0.2, 1.0), 1.0F);
        }
        if (d < 1.8) {
            body.swing(net.minecraft.world.InteractionHand.MAIN_HAND);
            if (director.danger() != dev.understudy.data.Danger.OFF) {
                target.hurt(level.damageSources().mobAttack(body), 6.0F);
            }
            vanish(body);
            outcome.add("it reached them");
            finish(null);
            return false;
        }
        return true;
    }

    private void vanish(UnderstudyEntity body) {
        ServerPlayer t = director.server().getPlayerList().getPlayer(targetId);
        if (t != null) Stagecraft.soundFor(t, SoundEvents.BELL_RESONATE, SoundSource.HOSTILE, body.position(), 1.0F, 0.5F);
        body.discard();
        rush = null;
    }

    /** Spotlight on the beckoning figure or the runner: it's gone. */
    void onSpotlight(UnderstudyEntity body) {
        if (body == rush) {
            vanish(body);
            outcome.add("caught in the spotlight");
        } else if (body == figure) {
            body.revealTrueForm();
            director.schedule(20, () -> removeFigure(director.server().getPlayerList().getPlayer(targetId)));
        }
    }

    void onTouched(UnderstudyEntity body) {
        if (body == figure) removeFigure(director.server().getPlayerList().getPlayer(targetId));
    }

    private boolean finished;

    void finish(@Nullable String why) {
        if (finished) return;
        finished = true;
        removeFigure(director.server().getPlayerList().getPlayer(targetId));
        if (rush != null && !rush.isRemoved()) rush.discard();
        rush = null;
        if (why != null) outcome.add(why);
        director.data().addPlaybill(new PlaybillEntry(System.currentTimeMillis(), member.name, List.of(targetName),
                how.startsWith("\"") ? List.of(how.substring(1, how.length() - 1)) : List.of(), 0,
                "only " + targetName + " (lure): called with " + (how.startsWith("\"") ? "a line" : how) + "; "
                        + (outcome.isEmpty() ? "nothing happened" : String.join(", ", outcome))));
        director.onLureFinished(this);
    }
}
