package dev.understudy.director;

import dev.understudy.UnderstudyMod;
import dev.understudy.data.CastMember;
import dev.understudy.speech.LineRole;
import dev.understudy.data.Danger;
import dev.understudy.data.Intensity;
import dev.understudy.data.UnderstudyData;
import dev.understudy.entity.UnderstudyEntity;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSetSubtitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitlesAnimationPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.util.DefaultRandomPos;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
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
 * The finale ("Recast"). The Understudy stops pretending and hunts the group:
 * <ul>
 *   <li>Normal weapons do nothing. Only the Spotlight hurts it; enough hits and the players win.</li>
 *   <li>It keeps borrowing the face of a friend who is right there, copying their crouches, jumps and held item
 *       live, so "I'm the one jumping" on Discord doesn't help.</li>
 *   <li>Anyone it catches is <b>recast</b>: they watch as a spectator while it plays them in chat, and their own
 *       messages don't reach anyone. In HURTS mode being caught replaces dying.</li>
 *   <li>Everyone recast: it wins. Time runs out: a draw.</li>
 * </ul>
 */
final class Hunt {
    private static final float CAPTURE_HEALTH = 2.0F;

    private final Director director;
    private final Performance show;
    private final RandomSource random = RandomSource.create();
    private final long startTick;
    private int maxTicks;
    private int hitsNeeded;
    private int hits;
    final Set<UUID> participants = new LinkedHashSet<>();
    final Set<UUID> recast = new LinkedHashSet<>();
    private final Set<UUID> awaitingRespawn = new HashSet<>();
    private final Map<UUID, String> modeBeforeDeath = new HashMap<>();
    @Nullable private UUID wearing;
    private long disguiseUntil;
    private long nextDisguise;
    private long nextAttack;
    private long stunnedUntil;
    private long nextSpeech;
    private long nextDarkness;
    private long bowStart = -1;
    @Nullable Finale outcome;

    Hunt(Director director, Performance show) {
        this.director = director;
        this.show = show;
        this.startTick = director.ticks();
    }

    private UnderstudyEntity body() {
        return show.body;
    }

    /** @return false if there's nobody it can hunt (everyone is in creative or spectator): then it just bows. */
    boolean start() {
        ServerLevel level = show.level;
        for (ServerPlayer p : level.players()) {
            if (Stagecraft.vulnerable(p) && p.distanceTo(body()) < 128) participants.add(p.getUUID());
        }
        if (participants.isEmpty()) {
            for (ServerPlayer p : level.players()) if (Stagecraft.vulnerable(p)) participants.add(p.getUUID());
        }
        if (participants.isEmpty()) return false;
        UnderstudyData data = director.data();
        int round = data.season.round;
        int rage = data.season.rage;
        hitsNeeded = Math.min(6, 2 + participants.size() + (round - 1));
        maxTicks = data.intensity == Intensity.CREATOR ? 4800 : 7200;
        var damage = body().getAttribute(Attributes.ATTACK_DAMAGE);
        if (damage != null) damage.setBaseValue(4.0 + 2.0 * (round - 1) + rage);
        var speed = body().getAttribute(Attributes.MOVEMENT_SPEED);
        if (speed != null) speed.setBaseValue(0.30 + 0.02 * rage);

        if (level.dimension() == Level.OVERWORLD && !level.isNight()) {
            long t = level.getDayTime();
            level.setDayTime(t - Math.floorMod(t, 24000L) + 14000L);
        }
        for (ServerPlayer p : players()) {
            Stagecraft.stopMusic(p);
            p.connection.send(new ClientboundSetTitlesAnimationPacket(5, 50, 20));
            p.connection.send(new ClientboundSetTitleTextPacket(Component.literal("OFF BOOK").withStyle(ChatFormatting.DARK_RED)));
            p.connection.send(new ClientboundSetSubtitleTextPacket(Component.literal("Only the light can stop it.")
                    .withStyle(ChatFormatting.GRAY)));
            if (!p.getInventory().contains(s -> s.is(UnderstudyMod.SPOTLIGHT))) {
                ItemStack light = new ItemStack(UnderstudyMod.SPOTLIGHT);
                if (!p.getInventory().add(light)) p.drop(light, false);
                p.sendSystemMessage(Component.literal("A stagehand pressed a Spotlight into your hands.")
                        .withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC));
            }
        }
        long now = director.ticks();
        nextDisguise = now + 260;
        nextSpeech = now + 400;
        nextDarkness = now + 120;
        return true;
    }

    private List<ServerPlayer> players() {
        List<ServerPlayer> out = new ArrayList<>();
        for (UUID id : participants) {
            ServerPlayer p = director.server().getPlayerList().getPlayer(id);
            if (p != null) out.add(p);
        }
        return out;
    }

    /** Participants still being hunted: online, in this dimension, not recast. */
    private List<ServerPlayer> alive() {
        List<ServerPlayer> out = new ArrayList<>();
        for (ServerPlayer p : players()) {
            if (!recast.contains(p.getUUID()) && p.level() == show.level && Stagecraft.vulnerable(p)) out.add(p);
        }
        return out;
    }

    void tick() {
        long now = director.ticks();
        UnderstudyEntity body = body();
        if (bowStart >= 0) {
            long t = now - bowStart;
            body.getNavigation().stop();
            body.setPose(t >= 20 && t < 60 ? Pose.CROUCHING : Pose.STANDING);
            if (t > 80) finish(Finale.WIN);
            return;
        }
        List<ServerPlayer> alive = alive();
        if (alive.isEmpty()) {
            // Everyone caught is a loss. Everyone simply leaving is not.
            finish(recast.isEmpty() && awaitingRespawn.isEmpty() ? Finale.DRAW : Finale.LOSS);
            return;
        }
        if (now - startTick > maxTicks) {
            finish(Finale.DRAW);
            return;
        }

        if (now % 20 == 0) {
            for (ServerPlayer p : alive) {
                double d = p.distanceTo(body);
                if (d < 24) Stagecraft.soundFor(p, SoundEvents.WARDEN_HEARTBEAT, SoundSource.HOSTILE, p.position(),
                        (float) Mth.clamp(1.2 - d / 24.0, 0.2, 1.0), d < 8 ? 1.3F : 1.0F);
            }
        }
        if (now >= nextDarkness) {
            nextDarkness = now + 240 + random.nextInt(160);
            for (ServerPlayer p : alive) {
                if (p.distanceTo(body) < 32) p.addEffect(new MobEffectInstance(MobEffects.DARKNESS, 80, 0, false, false));
            }
        }
        if (now >= nextSpeech) {
            nextSpeech = now + 500 + random.nextInt(400);
            speakAsRecast();
        }

        ServerPlayer target = nearest(alive, body);
        tickDisguise(now, alive, target);
        if (now < stunnedUntil || target == null) {
            body.getNavigation().stop();
            return;
        }
        if (now % 10 == 0) body.getNavigation().moveTo(target, 1.1);
        body.getLookControl().setLookAt(target, 30F, 30F);
        if (body.distanceTo(target) <= 2.3 && now >= nextAttack) {
            nextAttack = now + 24;
            body.swing(InteractionHand.MAIN_HAND);
            body.doHurtTarget(target);
        }
    }

    @Nullable
    private ServerPlayer nearest(List<ServerPlayer> alive, UnderstudyEntity body) {
        ServerPlayer best = null;
        double bestD = Double.MAX_VALUE;
        for (ServerPlayer p : alive) {
            // It doesn't chase the friend whose face it's wearing (unless they're the only one left).
            if (alive.size() > 1 && p.getUUID().equals(wearing)) continue;
            double d = p.distanceToSqr(body);
            if (d < bestD) {
                bestD = d;
                best = p;
            }
        }
        return best;
    }

    /** It borrows a present friend's face for ten seconds and copies them live. */
    private void tickDisguise(long now, List<ServerPlayer> alive, @Nullable ServerPlayer target) {
        UnderstudyEntity body = body();
        if (wearing != null) {
            ServerPlayer real = director.server().getPlayerList().getPlayer(wearing);
            if (now >= disguiseUntil || real == null) {
                dropDisguise();
                nextDisguise = now + 300 + random.nextInt(300);
                return;
            }
            body.setShiftKeyDown(real.isShiftKeyDown());
            body.setPose(real.isShiftKeyDown() ? Pose.CROUCHING : Pose.STANDING);
            if (now % 10 == 0) body.setItemSlot(EquipmentSlot.MAINHAND, real.getMainHandItem().copy());
            if (!real.onGround() && real.getDeltaMovement().y > 0.2 && body.onGround()) {
                director.schedule(8, () -> {
                    if (!body.isRemoved() && body.onGround()) body.getJumpControl().jump();
                });
            }
            return;
        }
        if (now < nextDisguise) return;
        List<ServerPlayer> faces = new ArrayList<>();
        for (ServerPlayer p : alive) {
            CastMember m = director.data().cast.get(p.getUUID());
            if (m != null && m.isCast() && (alive.size() == 1 || p != target)) faces.add(p);
        }
        if (faces.isEmpty()) {
            nextDisguise = now + 400;
            return;
        }
        ServerPlayer face = faces.get(random.nextInt(faces.size()));
        wearing = face.getUUID();
        disguiseUntil = now + 200;
        body.wearCostume(face.getUUID(), face.getGameProfile().getName());
    }

    private void dropDisguise() {
        if (wearing == null) return;
        wearing = null;
        UnderstudyEntity body = body();
        body.setShiftKeyDown(false);
        body.setPose(Pose.STANDING);
        body.revealTrueForm();
    }

    /** It keeps talking in chat as the people it has replaced. */
    private void speakAsRecast() {
        List<CastMember> voices = new ArrayList<>();
        for (UUID id : recast) {
            CastMember m = director.data().cast.get(id);
            if (m != null && m.chatConsent && m.lines.size() >= 3) voices.add(m);
        }
        if (voices.isEmpty()) return;
        CastMember m = voices.get(random.nextInt(voices.size()));
        String line = Speech.line(director, m, director.server().getPlayerList().getPlayers(), LineRole.DANGER);
        if (line == null) return;
        director.speakToAll(m, line);
        show.said.add(line);
    }

    // ---------------------------------------------------------------- the Spotlight

    void onSpotlight(ServerPlayer accuser) {
        long now = director.ticks();
        if (bowStart >= 0 || now < stunnedUntil) return;
        hits++;
        stunnedUntil = now + 60;
        dropDisguise();
        UnderstudyEntity body = body();
        show.level.playSound(null, body.blockPosition(), SoundEvents.BELL_RESONATE, SoundSource.HOSTILE, 2.0F, 0.6F + 0.1F * hits);
        show.witnesses.add(accuser.getGameProfile().getName());
        for (ServerPlayer p : players()) {
            p.displayClientMessage(Component.literal("The light burns it. " + hits + " / " + hitsNeeded)
                    .withStyle(ChatFormatting.GOLD), true);
        }
        if (hits >= hitsNeeded) {
            bowStart = now;
            body.getNavigation().stop();
            director.server().getPlayerList().broadcastSystemMessage(Component.literal("The Understudy takes a bow.")
                    .withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC), false);
            return;
        }
        Vec3 away = DefaultRandomPos.getPosAway(body, 20, 7, accuser.position());
        if (away != null) body.teleportTo(away.x, away.y, away.z);
    }

    /** Shining the light on a real friend in the middle of the hunt feeds it. */
    void onWrongSpotlight() {
        if (hits > 0) hits--;
        for (ServerPlayer p : players()) {
            p.displayClientMessage(Component.literal("Wrong one. " + hits + " / " + hitsNeeded).withStyle(ChatFormatting.DARK_RED), true);
        }
    }

    // ---------------------------------------------------------------- being caught

    /** HURTS mode (or a hit that would kill when killing isn't allowed): caught instead of dying. */
    void capture(ServerPlayer player) {
        if (!participants.contains(player.getUUID()) || recast.contains(player.getUUID())) return;
        player.setHealth(Math.max(CAPTURE_HEALTH, player.getMaxHealth() / 2));
        recastPlayer(player, player.gameMode.getGameModeForPlayer().getName());
    }

    void onDeath(ServerPlayer player) {
        if (!participants.contains(player.getUUID()) || recast.contains(player.getUUID())) return;
        awaitingRespawn.add(player.getUUID());
        modeBeforeDeath.put(player.getUUID(), player.gameMode.getGameModeForPlayer().getName());
    }

    void onRespawn(ServerPlayer player) {
        if (!awaitingRespawn.remove(player.getUUID())) return;
        recastPlayer(player, modeBeforeDeath.getOrDefault(player.getUUID(), GameType.SURVIVAL.getName()));
    }

    private void recastPlayer(ServerPlayer player, String mode) {
        UUID id = player.getUUID();
        recast.add(id);
        director.data().recast.put(id, new UnderstudyData.Recast(mode, player.level().dimension().location().toString(),
                player.getX(), player.getY(), player.getZ()));
        director.data().setDirty();
        player.setGameMode(GameType.SPECTATOR);
        player.connection.send(new ClientboundSetTitlesAnimationPacket(5, 60, 20));
        player.connection.send(new ClientboundSetTitleTextPacket(Component.literal("RECAST").withStyle(ChatFormatting.DARK_RED)));
        player.connection.send(new ClientboundSetSubtitleTextPacket(Component.literal("It's playing you now.").withStyle(ChatFormatting.GRAY)));
        player.sendSystemMessage(Component.literal("You've been recast. Until the hunt ends you can only watch, and nobody can read "
                + "what you type. It might be typing as you.").withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC));
        show.witnesses.add(player.getGameProfile().getName());
    }

    boolean isRecast(UUID id) {
        return recast.contains(id) || awaitingRespawn.contains(id);
    }

    boolean isFighting(UnderstudyEntity entity) {
        return entity == show.body;
    }

    /** Whether a hit from the hunter may kill. */
    boolean lethal() {
        return director.danger() == Danger.LETHAL;
    }

    private void finish(Finale result) {
        outcome = result;
        director.endShow(switch (result) {
            case WIN -> "beaten by the Spotlight";
            case LOSS -> "everyone was recast";
            case DRAW -> "the hunt ran out of time";
            case BOW -> "curtain";
        });
    }

    /** Gives everyone it replaced back to themselves. Offline players are restored when they next join. */
    void cleanup() {
        for (UUID id : new ArrayList<>(recast)) {
            ServerPlayer p = director.server().getPlayerList().getPlayer(id);
            if (p != null) director.restoreRecast(p);
        }
        awaitingRespawn.clear();
    }
}
