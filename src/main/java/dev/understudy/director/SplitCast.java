package dev.understudy.director;

import dev.understudy.UnderstudyMod;
import dev.understudy.data.CastMember;
import dev.understudy.speech.LineRole;
import dev.understudy.data.PlaybillEntry;
import dev.understudy.entity.UnderstudyEntity;
import dev.understudy.voice.Voice;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.game.ClientboundBlockUpdatePacket;
import net.minecraft.network.protocol.game.ClientboundSetEntityDataPacket;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.ai.util.DefaultRandomPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * Act III, "Split Cast": short scenes shown to exactly one player while everyone is online.
 * One friend sees or reads something the others never do, so everyone ends up with different stories.
 *
 * <ul>
 *   <li>WATCH: a private body of a friend stands at a distance looking at you, then walks off and is gone.
 *       Only runs while the real friend is far away (or in another dimension), so they can't be seen together.</li>
 *   <li>WHISPER: a chat line "from" a friend that only you receive.</li>
 *   <li>EVIDENCE: a block from a friend's palette that only exists on your screen. Touch it and it's gone.</li>
 *   <li>VOICE: a friend's real recorded voice, right behind you, while they're nowhere near (Simple Voice Chat).</li>
 *   <li>FLICKER: the <i>real</i> friend, standing right there, slips into the faceless form for a moment, on your
 *       screen only. They can swear on Discord it's them; you saw what you saw.</li>
 *   <li>MIRROR: you, standing in the distance, staring back at you. Then you walk away.</li>
 * </ul>
 */
public final class SplitCast {
    public enum Kind {
        WATCH, WHISPER, EVIDENCE, VOICE, FLICKER, MIRROR;

        public String id() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    private static final double REAL_ONE_SAFE_DISTANCE = 96;
    private static final int WATCH_MAX_TICKS = 900;
    private static final int EVIDENCE_LIFETIME_TICKS = 4800;
    private static final int FLICKER_WAIT_TICKS = 600;
    private static final int FLICKER_TICKS = 16;

    private final Director director;
    private final RandomSource random = RandomSource.create();
    /** Evidence blocks that exist only on one player's screen. */
    private final List<Illusion> illusions = new ArrayList<>();
    @Nullable private Watch watch;
    @Nullable private Flicker flicker;

    private static final class Flicker {
        final UUID viewerId;
        final String viewerName;
        final CastMember member;
        final ServerLevel level;
        final long startTick;
        @Nullable UnderstudyEntity body;
        long flickerStart = -1;

        Flicker(ServerPlayer viewer, CastMember member, long startTick) {
            this.viewerId = viewer.getUUID();
            this.viewerName = viewer.getGameProfile().getName();
            this.member = member;
            this.level = (ServerLevel) viewer.level();
            this.startTick = startTick;
        }
    }

    private static final class Watch {
        Kind kind = Kind.WATCH;
        final UUID viewerId;
        final String viewerName;
        final CastMember member;
        final ServerLevel level;
        final UnderstudyEntity body;
        final long startTick;
        long seenAt = -1;
        boolean spoke;
        /** The member was offline, so the viewer got an unlisted tab entry just to resolve the skin. */
        boolean hiddenRow;
        boolean revealed;
        long revealTick;
        long unseenSince = -1;
        boolean leaving;

        Watch(UUID viewerId, String viewerName, CastMember member, ServerLevel level, UnderstudyEntity body, long startTick) {
            this.viewerId = viewerId;
            this.viewerName = viewerName;
            this.member = member;
            this.level = level;
            this.body = body;
            this.startTick = startTick;
        }
    }

    SplitCast(Director director) {
        this.director = director;
    }

    public boolean active() {
        return watch != null || flicker != null;
    }

    /** True if {@code id} is watching a scene, or is the real friend in one. */
    boolean involves(UUID id) {
        return (watch != null && watch.viewerId.equals(id))
                || (flicker != null && (flicker.viewerId.equals(id) || flicker.member.id.equals(id)));
    }

    // ---------------------------------------------------------------- choosing a scene

    /**
     * Starts a scene for {@code viewer} featuring {@code member}.
     * @param kind a specific scene, or null to pick one that fits right now
     * @return null on success, otherwise why it couldn't run
     */
    @Nullable
    public String start(ServerPlayer viewer, CastMember member, @Nullable Kind kind, boolean forced) {
        if (active()) return "A scene is already running.";
        if (director.isPerforming()) return "A Stand-In is running.";
        if (!member.isCast()) return member.name + " is not in the cast (no consent).";
        // Automatic scenes never show you to yourself, except the mirror. Cued ones may (solo testing).
        boolean self = member.id.equals(viewer.getUUID());
        if (kind == Kind.MIRROR && !self) return "The mirror only ever shows the viewer to themselves.";
        if (self && !forced && kind != Kind.MIRROR) return "The viewer can't be shown themselves.";

        List<Kind> options = new ArrayList<>();
        if (kind != null) {
            options.add(kind);
        } else {
            if (realOneFarAway(member, viewer)) options.add(Kind.WATCH);
            if (canWhisper(member)) options.add(Kind.WHISPER);
            if (Director.topSafeBlock(member, (ServerLevel) viewer.level()) != null) options.add(Kind.EVIDENCE);
            if (realOneFarAway(member, viewer) && canSpeak(member)) options.add(Kind.VOICE);
            if (canFlicker(member, viewer) && random.nextBoolean()) options.add(Kind.FLICKER);
        }
        if (options.isEmpty()) return "Nothing fits right now: " + member.name + " is too close to " + viewer.getGameProfile().getName()
                + ", has no learned chat lines and no building palette yet.";

        Kind chosen = options.get(random.nextInt(options.size()));
        String error = switch (chosen) {
            case WATCH -> startWatch(viewer, member, forced);
            case WHISPER -> whisper(viewer, member);
            case EVIDENCE -> evidence(viewer, member);
            case VOICE -> voiceBehind(viewer, member, forced);
            case FLICKER -> startFlicker(viewer, member);
            case MIRROR -> startWatch(viewer, member, true);
        };
        if (error == null && chosen == Kind.MIRROR && watch != null) watch.kind = Kind.MIRROR;
        if (error == null && chosen != Kind.WHISPER && chosen != Kind.EVIDENCE) Stagecraft.stopMusic(viewer);
        if (error == null && chosen != Kind.WATCH && chosen != Kind.FLICKER && chosen != Kind.MIRROR) {
            director.data().lastSceneMillis = System.currentTimeMillis();
            director.data().setDirty();
        } else if (error == null) {
            director.data().lastSceneMillis = Math.max(director.data().lastSceneMillis, System.currentTimeMillis());
            director.data().setDirty();
        }
        return error;
    }

    private boolean realOneFarAway(CastMember member, ServerPlayer viewer) {
        ServerPlayer real = director.server().getPlayerList().getPlayer(member.id);
        return real == null || real.level() != viewer.level() || real.distanceTo(viewer) > REAL_ONE_SAFE_DISTANCE;
    }

    /** The real friend is online, here, and close enough to be watched (but not touching distance). */
    private boolean canFlicker(CastMember member, ServerPlayer viewer) {
        ServerPlayer real = director.server().getPlayerList().getPlayer(member.id);
        if (real == null || real == viewer || real.level() != viewer.level() || real.isSpectator()) return false;
        double d = real.distanceTo(viewer);
        return d >= 6 && d <= 48;
    }

    private boolean canWhisper(CastMember member) {
        return member.chatConsent && member.lines.size() >= director.data().intensity.minLines;
    }

    private static boolean canSpeak(CastMember member) {
        return member.voiceConsent && Voice.hasClips(member.id);
    }

    // ---------------------------------------------------------------- VOICE

    @Nullable
    private String voiceBehind(ServerPlayer viewer, CastMember member, boolean forced) {
        if (!Voice.available()) return "Simple Voice Chat isn't installed on this server.";
        if (!canSpeak(member)) return member.name + " hasn't allowed voice, or no clips are recorded yet (they need to talk in proximity chat).";
        if (!forced && !realOneFarAway(member, viewer)) return "The real " + member.name + " is too close.";
        Vec3 look = viewer.getViewVector(1.0F);
        Vec3 behind = viewer.getEyePosition().subtract(look.x * 6, 0, look.z * 6);
        if (!Voice.playAt(member.id, (ServerLevel) viewer.level(), behind, viewer.getUUID(), LineRole.CALL)) {
            return member.name + " has no clip " + viewer.getGameProfile().getName() + " hasn't heard.";
        }
        record(member, viewer.getGameProfile().getName(), List.of("[voice clip]"), 0, Kind.VOICE,
                "heard their voice right behind them");
        return null;
    }

    // ---------------------------------------------------------------- WHISPER

    @Nullable
    private String whisper(ServerPlayer viewer, CastMember member) {
        if (!canWhisper(member)) return member.name + " hasn't consented to chat, or there aren't enough lines learned yet.";
        String line = Speech.line(director, member, viewer, Speech.whisperRole(viewer));
        if (line == null) return member.name + " has no line " + viewer.getGameProfile().getName() + " hasn't seen.";
        director.sendFakeChat(viewer, member, line);
        record(member, viewer.getGameProfile().getName(), List.of(line), 0, Kind.WHISPER, "a line only they received");
        return null;
    }

    // ---------------------------------------------------------------- EVIDENCE

    @Nullable
    private String evidence(ServerPlayer viewer, CastMember member) {
        ServerLevel level = (ServerLevel) viewer.level();
        Block block = Director.topSafeBlock(member, level);
        if (block == null) return member.name + " has no building palette yet.";
        BlockPos spot = null;
        for (int attempt = 0; attempt < 40 && spot == null; attempt++) {
            BlockPos candidate = around(viewer.blockPosition(), 6, 14);
            for (int dy = 4; dy >= -4; dy--) {
                BlockPos p = candidate.above(dy);
                if (Director.standable(level, p) && othersFarFrom(level, p, viewer, 12)) {
                    spot = p;
                    break;
                }
            }
        }
        if (spot == null) return "No free spot near " + viewer.getGameProfile().getName() + ".";

        BlockState state = block.defaultBlockState();
        viewer.connection.send(new ClientboundBlockUpdatePacket(spot, state));
        Illusion illusion = new Illusion(viewer.getUUID(), level, spot.immutable());
        illusions.add(illusion);
        BlockPos placed = illusion.pos();
        // The real world never changed. Touching it shows the truth (see onTouchBlock); otherwise it fades later.
        director.schedule(EVIDENCE_LIFETIME_TICKS, () -> {
            if (illusions.remove(illusion)) dispel(illusion);
        });
        record(member, viewer.getGameProfile().getName(), List.of(), 1, Kind.EVIDENCE,
                "a block only they could see at " + placed.toShortString());
        return null;
    }

    // ---------------------------------------------------------------- FLICKER

    @Nullable
    private String startFlicker(ServerPlayer viewer, CastMember member) {
        if (!canFlicker(member, viewer)) return "The real " + member.name + " must be online, in the same dimension and 6-48 blocks from "
                + viewer.getGameProfile().getName() + ".";
        flicker = new Flicker(viewer, member, director.ticks());
        return null;
    }

    private void tickFlicker() {
        Flicker f = flicker;
        if (f == null) return;
        ServerPlayer viewer = director.server().getPlayerList().getPlayer(f.viewerId);
        ServerPlayer real = director.server().getPlayerList().getPlayer(f.member.id);
        long now = director.ticks();
        if (viewer == null || real == null || viewer.level() != f.level || real.level() != f.level) {
            endFlicker("someone left");
            return;
        }
        if (f.flickerStart < 0) {
            // Wait until the viewer is actually looking at their friend.
            if (now - f.startTick > FLICKER_WAIT_TICKS) {
                endFlicker("never looked");
                return;
            }
            if (!isLookingAt(viewer, real) || real.distanceTo(viewer) < 4) return;
            UnderstudyEntity body = UnderstudyMod.UNDERSTUDY.create(f.level);
            if (body == null) {
                endFlicker("no body");
                return;
            }
            body.setOnlyVisibleTo(viewer.getUUID());
            body.setCast(f.member.id, f.member.name);
            body.revealTrueForm();
            body.setNoAi(true);
            body.moveTo(real.getX(), real.getY(), real.getZ(), real.getYRot(), real.getXRot());
            f.level.addFreshEntity(body);
            f.body = body;
            f.flickerStart = now;
            Stagecraft.soundFor(viewer, SoundEvents.AMBIENT_CAVE, SoundSource.AMBIENT, real.position(), 0.6F, 0.6F);
        }
        UnderstudyEntity body = f.body;
        if (body == null || body.isRemoved()) {
            endFlicker("gone");
            return;
        }
        // Their real body disappears on this one screen, and the true form stands exactly where they are.
        viewer.connection.send(new ClientboundSetEntityDataPacket(real.getId(), List.of(UnderstudyEntity.sharedFlags(real, true))));
        body.moveTo(real.getX(), real.getY(), real.getZ(), real.getYRot(), real.getXRot());
        body.setYHeadRot(real.getYHeadRot());
        if (now - f.flickerStart >= FLICKER_TICKS) endFlicker("saw the real " + f.member.name + "'s face slip");
    }

    private void endFlicker(String outcome) {
        Flicker f = flicker;
        if (f == null) return;
        flicker = null;
        if (f.body != null && !f.body.isRemoved()) f.body.discard();
        ServerPlayer viewer = director.server().getPlayerList().getPlayer(f.viewerId);
        ServerPlayer real = director.server().getPlayerList().getPlayer(f.member.id);
        if (viewer != null && real != null) {
            viewer.connection.send(new ClientboundSetEntityDataPacket(real.getId(), List.of(UnderstudyEntity.sharedFlags(real, false))));
        }
        if (f.flickerStart >= 0) {
            record(f.member, f.viewerName, List.of(), 0, Kind.FLICKER, outcome);
            director.data().lastSceneMillis = System.currentTimeMillis();
            director.data().setDirty();
        }
    }

    // ---------------------------------------------------------------- WATCH

    @Nullable
    private String startWatch(ServerPlayer viewer, CastMember member, boolean forced) {
        if (!forced && !realOneFarAway(member, viewer)) return "The real " + member.name + " is too close.";
        ServerLevel level = (ServerLevel) viewer.level();
        BlockPos spot = findWatchSpot(level, viewer, member);
        if (spot == null) return "No hidden spot 14-32 blocks from " + viewer.getGameProfile().getName() + ".";

        UnderstudyEntity body = UnderstudyMod.UNDERSTUDY.create(level);
        if (body == null) return "Could not create the body.";
        body.setOnlyVisibleTo(viewer.getUUID());   // before adding: nobody else is ever sent this entity
        body.setCast(member.id, member.name);
        Vec3 toViewer = viewer.position().subtract(Vec3.atBottomCenterOf(spot));
        float yaw = (float) (Mth.atan2(toViewer.z, toViewer.x) * Mth.RAD_TO_DEG) - 90F;
        body.moveTo(spot.getX() + 0.5, spot.getY(), spot.getZ() + 0.5, yaw, 0F);
        body.setYHeadRot(yaw);
        body.finalizeSpawn(level, level.getCurrentDifficultyAt(spot), MobSpawnType.COMMAND, null);
        // The client finds the skin through the tab list. If the friend is offline, give only this viewer an
        // unlisted entry: the skin resolves, but nothing appears in their tab list.
        boolean offline = director.server().getPlayerList().getPlayer(member.id) == null;
        if (offline) FakePresence.showRowTo(viewer, member, 50, false);
        level.addFreshEntity(body);
        watch = new Watch(viewer.getUUID(), viewer.getGameProfile().getName(), member, level, body, director.ticks());
        watch.hiddenRow = offline;
        return null;
    }

    @Nullable
    private BlockPos findWatchSpot(ServerLevel level, ServerPlayer viewer, CastMember member) {
        // Prefer a place the friend actually hangs out.
        Map<Long, int[]> cells = member.cells.get(level.dimension().location().toString());
        if (cells != null) {
            List<BlockPos> familiar = new ArrayList<>();
            for (int[] c : cells.values()) {
                BlockPos p = new BlockPos(c[0], c[1], c[2]);
                double d = Math.sqrt(viewer.distanceToSqr(Vec3.atBottomCenterOf(p)));
                if (d >= 14 && d <= 32 && Director.standable(level, p) && othersFarFrom(level, p, viewer, 24)) familiar.add(p);
            }
            if (!familiar.isEmpty()) return familiar.get(random.nextInt(familiar.size()));
        }
        for (int attempt = 0; attempt < 60; attempt++) {
            BlockPos candidate = around(viewer.blockPosition(), 14, 28);
            for (int dy = 6; dy >= -6; dy--) {
                BlockPos p = candidate.above(dy);
                if (Director.standable(level, p) && othersFarFrom(level, p, viewer, 24)) return p;
            }
        }
        return null;
    }

    void tick() {
        tickFlicker();
        Watch w = watch;
        if (w == null) return;
        ServerPlayer viewer = director.server().getPlayerList().getPlayer(w.viewerId);
        if (viewer == null || viewer.level() != w.level || w.body.isRemoved()) {
            endWatch("the viewer left");
            return;
        }
        long now = director.ticks();
        long age = now - w.startTick;
        if (w.revealed) {
            w.body.getLookControl().setLookAt(viewer, 30F, 30F);
            if (now - w.revealTick > 50) endWatch("caught in the spotlight");
            return;
        }

        ServerPlayer real = director.server().getPlayerList().getPlayer(w.member.id);
        if (real != null && real != viewer && real.level() == w.level
                && (real.distanceTo(w.body) < 48 || real.distanceTo(viewer) < 48)) {
            endWatch("the real " + w.member.name + " came close");
            return;
        }
        double distance = viewer.distanceTo(w.body);
        if (distance < 8) {
            endWatch("vanished when approached");
            return;
        }

        if (!w.leaving) w.body.getLookControl().setLookAt(viewer, 30F, 30F);

        if (now % 5 == 0) {
            boolean seen = isLookingAt(viewer, w.body);
            if (seen && w.seenAt < 0) {
                w.seenAt = now;
                // Half the time, the friend you're staring at says something only you hear.
                if (!w.spoke && canSpeak(w.member) && random.nextBoolean()) {
                    w.spoke = Voice.playFromEntity(w.member.id, w.body, w.viewerId, LineRole.CALL);
                }
            }
            if (w.leaving) {
                if (seen || viewer.hasLineOfSight(w.body)) {
                    w.unseenSince = -1;
                } else if (w.unseenSince < 0) {
                    w.unseenSince = now;
                } else if (now - w.unseenSince > 30) {
                    endWatch("walked out of sight");
                    return;
                }
            }
        }

        if (!w.leaving && w.seenAt >= 0 && now - w.seenAt > 60) {
            w.leaving = true;
            Vec3 away = DefaultRandomPos.getPosAway(w.body, 20, 7, viewer.position());
            if (away != null) w.body.getNavigation().moveTo(away.x, away.y, away.z, 1.0);
        }
        if (age > WATCH_MAX_TICKS) endWatch(w.seenAt >= 0 ? "faded" : "was never noticed");
    }

    static boolean isLookingAt(ServerPlayer viewer, net.minecraft.world.entity.Entity target) {
        if (!viewer.hasLineOfSight(target)) return false;
        Vec3 look = viewer.getViewVector(1.0F).normalize();
        Vec3 toBody = target.getEyePosition().subtract(viewer.getEyePosition()).normalize();
        return look.dot(toBody) > 0.93;
    }

    /** The viewer shone the Spotlight on a private body: it's forced out of costume, for their eyes only. */
    void onSpotlight(ServerPlayer accuser, UnderstudyEntity body) {
        Watch w = watch;
        if (w == null || w.body != body || w.revealed) return;
        w.revealed = true;
        w.revealTick = director.ticks();
        body.revealTrueForm();
        accuser.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.DARKNESS, 80, 0, false, false));
        accuser.playNotifySound(net.minecraft.sounds.SoundEvents.BELL_RESONATE, net.minecraft.sounds.SoundSource.HOSTILE, 1.5F, 0.5F);
        // Caught: scenes rest for an extra cooldown.
        director.data().lastSceneMillis = System.currentTimeMillis() + director.data().intensity.sceneCooldownMillis;
    }

    void onBodyTouched(UnderstudyEntity body) {
        if (watch != null && watch.body == body && !watch.revealed) endWatch("vanished when touched");
    }

    private record Illusion(UUID viewerId, ServerLevel level, BlockPos pos) {}

    /**
     * The viewer hit or clicked a block. If it's one of their illusions, send the real block right now: the client
     * predicted breaking it, and when the server acknowledges that it restores whatever it last heard from the server.
     * Without this the last thing it heard was the fake block, so the "broken" evidence came straight back.
     */
    void onTouchBlock(ServerPlayer player, BlockPos pos) {
        for (int i = illusions.size() - 1; i >= 0; i--) {
            Illusion il = illusions.get(i);
            if (il.viewerId().equals(player.getUUID()) && il.pos().equals(pos) && il.level() == player.level()) {
                illusions.remove(i);
                Stagecraft.resend(player, il.level(), il.pos());
            }
        }
    }

    private void dispel(Illusion il) {
        ServerPlayer v = director.server().getPlayerList().getPlayer(il.viewerId());
        if (v != null) Stagecraft.resend(v, il.level(), il.pos());
    }

    void onPlayerLeft(UUID id) {
        // Rejoining reloads the chunks from the server, so their illusions are gone anyway.
        illusions.removeIf(il -> il.viewerId().equals(id));
        if (watch != null && (watch.viewerId.equals(id))) endWatch("the viewer left");
        if (flicker != null && (flicker.viewerId.equals(id) || flicker.member.id.equals(id))) endFlicker("someone left");
    }

    /** Consent withdrawn or forgotten: stop any scene showing this member, without logging their name. */
    void endFor(CastMember member) {
        if (flicker != null && flicker.member == member) {
            Flicker f = flicker;
            flicker = null;
            if (f.body != null && !f.body.isRemoved()) f.body.discard();
            ServerPlayer viewer = director.server().getPlayerList().getPlayer(f.viewerId);
            ServerPlayer real = director.server().getPlayerList().getPlayer(member.id);
            if (viewer != null && real != null) {
                viewer.connection.send(new ClientboundSetEntityDataPacket(real.getId(), List.of(UnderstudyEntity.sharedFlags(real, false))));
            }
        }
        Watch w = watch;
        if (w == null || w.member != member) return;
        watch = null;
        if (!w.body.isRemoved()) w.body.discard();
        if (w.hiddenRow) {
            ServerPlayer viewer = director.server().getPlayerList().getPlayer(w.viewerId);
            if (viewer != null && director.server().getPlayerList().getPlayer(member.id) == null) {
                viewer.connection.send(new net.minecraft.network.protocol.game.ClientboundPlayerInfoRemovePacket(List.of(member.id)));
            }
        }
    }

    public void end(String reason) {
        if (watch != null) endWatch(reason);
        if (flicker != null) endFlicker(reason);
    }

    private void endWatch(String outcome) {
        Watch w = watch;
        if (w == null) return;
        watch = null;
        if (!w.body.isRemoved()) w.body.discard();
        if (w.hiddenRow && director.server().getPlayerList().getPlayer(w.member.id) == null) {
            ServerPlayer viewer = director.server().getPlayerList().getPlayer(w.viewerId);
            if (viewer != null) viewer.connection.send(new net.minecraft.network.protocol.game.ClientboundPlayerInfoRemovePacket(List.of(w.member.id)));
        }
        record(w.member, w.viewerName, w.spoke ? List.of("[voice clip]") : List.of(), 0, w.kind,
                (w.seenAt >= 0 ? "was seen, " : "") + outcome);
    }

    // ---------------------------------------------------------------- helpers

    private void record(CastMember member, String viewerName, List<String> lines, int blocks, Kind kind, String outcome) {
        director.data().addPlaybill(new PlaybillEntry(System.currentTimeMillis(), member.name, List.of(viewerName),
                lines, blocks, "only " + viewerName + " (" + kind.id() + "): " + outcome));
    }

    private BlockPos around(BlockPos center, int minDist, int maxDist) {
        double angle = random.nextDouble() * Math.PI * 2;
        double dist = minDist + random.nextDouble() * (maxDist - minDist);
        return center.offset((int) Math.round(Math.cos(angle) * dist), 0, (int) Math.round(Math.sin(angle) * dist));
    }

    /** True if no player other than the viewer is within {@code range} of {@code pos}. */
    private static boolean othersFarFrom(ServerLevel level, BlockPos pos, ServerPlayer viewer, double range) {
        Vec3 c = Vec3.atBottomCenterOf(pos);
        for (ServerPlayer p : level.players()) {
            if (p != viewer && !p.isSpectator() && p.distanceToSqr(c) < range * range) return false;
        }
        return true;
    }
}
