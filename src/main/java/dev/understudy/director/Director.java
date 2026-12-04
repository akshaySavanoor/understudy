package dev.understudy.director;

import com.mojang.authlib.properties.Property;
import dev.understudy.UnderstudyMod;
import dev.understudy.data.CastMember;
import dev.understudy.data.Danger;
import dev.understudy.data.Intensity;
import dev.understudy.data.PlaybillBook;
import dev.understudy.data.PlaybillEntry;
import dev.understudy.data.Season;
import dev.understudy.data.UnderstudyData;
import dev.understudy.entity.UnderstudyEntity;
import dev.understudy.net.FakeChatPayload;
import dev.understudy.speech.LineRole;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Pose;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.GameType;
import net.minecraft.world.Difficulty;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * Runs the show: learns from consenting players, decides when the Understudy goes on stage,
 * and plays an offline cast member while their friends are on the base.
 */
public class Director {
    private static final int SAMPLE_EVERY = 40;        // 2 seconds
    private static final int CONSIDER_EVERY = 600;     // 30 seconds
    private static final int MAX_LINE_LENGTH = 120;
    private static final String SERVER_STOPPING = "server stopping";

    private final MinecraftServer server;
    private final UnderstudyData data;
    private final RandomSource random = RandomSource.create();
    private final List<Scheduled> scheduled = new ArrayList<>();
    private long ticks;
    /** The danger in effect last tick, to notice it turning off. */
    @Nullable private Danger lastDanger;
    @Nullable private Performance show;
    private final Illusions illusions = new Illusions();
    private final SplitCast splitCast = new SplitCast(this);
    private final Contradictions contradictions = new Contradictions(this);
    private final Traps traps = new Traps(this);
    private final Ambience ambience = new Ambience(this);
    private final CallLearner callLearner = new CallLearner();
    private final Nightmares nightmares = new Nightmares(this);
    private final Apparitions apparitions = new Apparitions(this);
    private final Insomnia insomnia = new Insomnia(this);
    private final Tension tension = new Tension(this);
    private final dev.understudy.dues.Dues dues;
    private final Programme programme = new Programme(this);
    @Nullable private Lure lure;
    @Nullable private Unmasking unmasking;
    /** At most one Unmasking per server session (since the server started). */
    private boolean unmaskedThisSession;
    private final Map<UUID, ArrayDeque<TrailPoint>> trails = new HashMap<>();

    private record Scheduled(long atTick, Runnable task, boolean scare) {}

    /** Where a player was, a moment ago. Kept for 20 seconds (used to seal tunnels behind them). */
    public record TrailPoint(long tick, String dimension, Vec3 pos) {}

    public Director(MinecraftServer server) {
        this.server = server;
        this.data = UnderstudyData.get(server);
        dues = new dev.understudy.dues.Dues(this);
        data.playbillListener = programme::onPlaybill;
        deleteOldVoiceClips();
    }

    /** Older versions could record voice clips. Voice is gone: any clips left in the world folder are deleted. */
    private void deleteOldVoiceClips() {
        Path dir = server.getWorldPath(LevelResource.ROOT).resolve("understudy").resolve("voice");
        if (!java.nio.file.Files.isDirectory(dir)) return;
        try (var files = java.nio.file.Files.walk(dir)) {
            files.sorted(java.util.Comparator.reverseOrder()).forEach(f -> f.toFile().delete());
        } catch (java.io.IOException e) {
            UnderstudyMod.LOG.warn("Couldn't delete old voice clips in {}", dir, e);
        }
    }

    public UnderstudyData data() {
        return data;
    }

    public dev.understudy.dues.Dues dues() { return dues; }

    public boolean duesScare(ServerPlayer p, java.util.function.BooleanSupplier effect) {
        return !busy() && running() && stage() != Season.Stage.REHEARSAL && tension.duesScare(p, effect);
    }

    public boolean bedScareAvailable() { return insomnia.availableTonight(); }
    public void markBedScare() { insomnia.useTonight(); }
    public boolean duesAppearance(ServerPlayer p, String id) {
        Scare scare=Scare.parse(id);
        return (!scare.needsDanger || danger()!=Danger.OFF) && tension.run(scare,p,false)==null;
    }

    public MinecraftServer server() {
        return server;
    }


    Contradictions contradictions() {
        return contradictions;
    }

    public Illusions illusions() {
        return illusions;
    }

    public SplitCast splitCast() {
        return splitCast;
    }

    long ticks() {
        return ticks;
    }

    Traps traps() {
        return traps;
    }

    Ambience ambience() {
        return ambience;
    }

    Nightmares nightmares() {
        return nightmares;
    }

    Apparitions apparitions() {
        return apparitions;
    }

    Insomnia insomnia() {
        return insomnia;
    }

    Programme programme() {
        return programme;
    }

    /** The story is running on this world. */
    boolean running() {
        return data.enabled;
    }

    /** True if {@code id} is already in the middle of something (a lure, a scene, an echo, something behind them). */
    boolean involved(UUID id) {
        return contradictions.involves(id) || (lure != null && lure.targetId.equals(id)) || splitCast.involves(id) || ambience.targets(id)
                || apparitions.involves(id);
    }

    List<TrailPoint> trail(UUID player) {
        ArrayDeque<TrailPoint> t = trails.get(player);
        if (t == null) return List.of();
        List<TrailPoint> newestFirst = new ArrayList<>(t);
        Collections.reverse(newestFirst);
        return newestFirst;
    }

    /**
     * The danger level in effect: the setting, but never above HURTS when the server has PvP off, and OFF on peaceful.
     */
    public Danger danger() {
        if (data.danger == Danger.OFF || server.overworld().getDifficulty() == Difficulty.PEACEFUL) return Danger.OFF;
        if (data.danger == Danger.LETHAL && !server.getGameRules().get(net.minecraft.world.level.gamerules.GameRules.PVP)) return Danger.HURTS;
        return data.danger;
    }

    /** Traps may kill only with danger lethal, and only once the world has had its first Unmasking. */
    boolean lethalTraps() {
        return data.season.lethalTraps(danger());
    }

    public Season.Stage stage() {
        long before = data.season.storyStartTicks;
        Season.Stage stage = data.season.stage(data.intensity);
        if (before != data.season.storyStartTicks) data.setDirty();
        return stage;
    }

    public boolean unmaskingActive() {
        return unmasking != null;
    }

    private boolean busy() {
        return show != null || unmasking != null || splitCast.active() || lure != null || traps.busy() || ambience.busy()
                || apparitions.busy() || insomnia.busy();
    }

    // ---------------------------------------------------------------- lifecycle

    public void tick() {
        ticks++;
        if (!server.getPlayerList().getPlayers().isEmpty()) {
            data.season.playTicks++;
            if (data.season.playTicks % 1200 == 0) data.setDirty();
        }
        runScheduled();
        if (ticks % 200 == 0) Safekeeping.tick(this);
        calmIfOff();
        dues.tick(ticks);
        if (!running()) return;
        if (ticks % 20 == 0 && server.overworld().isDarkOutside()) {
            programme.nightfall(Math.floorDiv(server.overworld().getOverworldClockTime(), 24000));
        }
        if (ticks % SAMPLE_EVERY == 0) sampleHabits();
        if (ticks % 10 == 0) recordTrails();
        if (ticks % 20 == 0) learnCalls();
        traps.tick();
        contradictions.tick();
        ambience.tick();
        apparitions.tick();
        insomnia.tick();
        if (lure != null && !lure.tick()) lure = null;
        if (unmasking != null) {
            unmasking.tick();
            if (unmasking.over()) unmasking = null;
            return;
        }
        if (show != null) {
            tickShow(show);
            return;
        }
        splitCast.tick();
        // Stand-Ins play absent friends for the whole server, so they keep their own clock.
        if (ticks % CONSIDER_EVERY == 0 && !busy() && stage() == Season.Stage.DANGEROUS) considerUnmasking();
        if (ticks % CONSIDER_EVERY == 0 && !busy() && stage() != Season.Stage.REHEARSAL) considerStandIn();
        // Everything that happens to one player is paced by their own tension.
        if (show == null) tension.tick();
    }

    /**
     * Danger off means no harm from the mod, starting now: when it turns off (by command, or peaceful difficulty), the
     * mod's poison, hunger, blindness and slowness come off, and Dues' lava and magma turn back (retried every 5 s
     * while those chunks are unloaded).
     */
    private void calmIfOff() {
        Danger now = danger();
        if (now == Danger.OFF && lastDanger != Danger.OFF && lastDanger != null) {
            int cleared = ModEffects.clear(server);
            if (cleared > 0) programme.log("Danger off: took back " + cleared + " effect(s)");
        }
        if (now == Danger.OFF && ticks % 100 == 0) {
            int reverted = dues.revertPlaced();
            if (reverted > 0) programme.log("Danger off: turned back " + reverted + " Dues block(s)");
        }
        lastDanger = now;
    }

    public void setEnabled(boolean enabled) {
        if (data.enabled == enabled) return;
        data.enabled = enabled;
        data.setDirty();
        if (!enabled) stopEverything("disabled");
    }

    private void stopEverything(String why) {
        scheduled.removeIf(Scheduled::scare);
        dues.stopEncounters();
        if (unmasking != null) unmasking.cut(why);
        unmasking = null;
        if (show != null) endShow(why);
        splitCast.end(why);
        if (lure != null) lure.finish(why);
        lure = null;
        traps.end();
        apparitions.end("cut");
        insomnia.end();
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            illusions.clear(player.getUUID(), player);
            player.level().updateSleepingPlayerList();
        }
    }

    public void shutdown() {
        stopEverything(SERVER_STOPPING);
        scheduled.clear();
        // A clean stop saves players and chunks together, so this run's moves are settled.
        data.custody.settleRun();
        data.setDirty();
    }

    void schedule(int delayTicks, Runnable task) {
        if (running()) scheduled.add(new Scheduled(ticks + delayTicks, task, true));
    }

    void scheduleCleanup(int delayTicks, Runnable task) {
        scheduled.add(new Scheduled(ticks + delayTicks, task, false));
    }

    private void runScheduled() {
        if (scheduled.isEmpty()) return;
        List<Scheduled> due = new ArrayList<>();
        Iterator<Scheduled> it = scheduled.iterator();
        while (it.hasNext()) {
            Scheduled s = it.next();
            if (s.atTick() <= ticks) {
                due.add(s);
                it.remove();
            }
        }
        due.forEach(s -> { if (!s.scare() || running()) s.task().run(); });
    }

    // ---------------------------------------------------------------- player events

    /** Called before vanilla announces the join. If the Understudy is playing this player, it bows out first. */
    public void onPlayerConnecting(ServerPlayer player) {
        if (show != null && show.member.id.equals(player.getUUID()) && !show.memberOnline && !show.identityDropped) {
            endShow("the real one arrived");
        }
    }

    public void onPlayerJoined(ServerPlayer player) {
        dues.joined(player);
        // Moves a crash interrupted: give back anything that ended up nowhere.
        UUID joinedId = player.getUUID();
        scheduleCleanup(10, () -> {
            ServerPlayer p = server.getPlayerList().getPlayer(joinedId);
            if (p != null) Safekeeping.reconcile(this, p, dues.lostPropertyChest(joinedId));
        });
        // Xaero's minimap reads this code: no entity radar, no cave mode. The rest of the line is all anyone sees.
        if (data.fairPlay) player.sendSystemMessage(Component.literal("\u00a7f\u00a7a\u00a7i\u00a7r\u00a7x\u00a7a\u00a7e\u00a7r\u00a7o\u00a78\u00a7oThe theatre is open."));
        programme.onJoin(player);
        // Left in spectator by a 0.7 finale hunt: given back once.
        if (data.recast.containsKey(player.getUUID())) {
            scheduleCleanup(20, () -> {
                ServerPlayer p = server.getPlayerList().getPlayer(player.getUUID());
                if (p != null) restoreRecast(p);
            });
        }
        CastMember member = data.member(player.getUUID(), player.getGameProfile().name());
        if (member.isCast()) rememberSkin(player, member);
        data.setDirty();
        if (!member.consentAsked) {
            scheduleCleanup(80, () -> {
                ServerPlayer p = server.getPlayerList().getPlayer(member.id);
                if (p != null && !member.consentAsked) sendAudition(p);
            });
        }
        if (show != null && !show.memberOnline && !show.identityDropped) FakePresence.showRowTo(player, show.member, show.latency);
        if (data.pendingPlaybill.remove(player.getUUID())) {
            data.setDirty();
            scheduleCleanup(100, () -> {
                ServerPlayer p = server.getPlayerList().getPlayer(member.id);
                if (p == null) return;
                give(p, PlaybillBook.create(data));
                p.sendSystemMessage(Component.literal("Someone left something in your inventory while you were away.")
                        .withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC));
            });
        }
    }

    public void onPlayerLeft(ServerPlayer player) {
        UUID id = player.getUUID();
        illusions.clear(id, null);
        contradictions.onPlayerLeft(id);
        splitCast.onPlayerLeft(id);
        traps.onPlayerLeft(id);
        ambience.onPlayerLeft(id);
        apparitions.onPlayerLeft(id);
        insomnia.onPlayerLeft(id);
        tension.onPlayerLeft(id);
        dues.left(player);
        if (unmasking != null) unmasking.onPlayerLeft(player);
        trails.remove(id);
        if (lure != null && lure.targetId.equals(id)) {
            lure.finish("they left");
            lure = null;
        }
    }

    public void onPublicChat(ServerPlayer sender, String text) {
        CastMember member = data.cast.get(sender.getUUID());
        if (data.enabled && member != null && member.chatConsent && member.isCast()) {
            String clean = text.strip();
            if (!clean.isEmpty() && clean.length() <= MAX_LINE_LENGTH) {
                Speech.learn(member, sender, clean);
                data.setDirty();
                Map<UUID, Vec3> others = new HashMap<>();
                for (ServerPlayer p : ((ServerLevel) sender.level()).players()) {
                    if (p != sender && !p.isSpectator()) others.put(p.getUUID(), p.position());
                }
                callLearner.onChat(sender.getUUID(), clean, sender.level().dimension().identifier().toString(),
                        sender.position(), ticks, others);
            }
        }
        Performance s = show;
        if (s == null || s.repliesLeft <= 0 || s.revealed) return;
        if (!s.member.chatConsent) return;
        if (sender.level() != s.level || sender.distanceTo(s.body) > 128) return;
        String lower = text.toLowerCase(Locale.ROOT);
        boolean addressed = lower.contains(s.member.name.toLowerCase(Locale.ROOT)) || text.contains("?");
        if (!addressed || random.nextFloat() > 0.75F) return;
        s.repliesLeft--;
        schedule(50 + random.nextInt(90), () -> {
            if (show != s || s.revealed) return;
            if (!s.member.chatConsent) return;
            boolean enoughLines = s.member.lines.size() >= data.intensity.minLines;
            String reply = !enoughLines || random.nextDouble() < data.intensity.lineTellChance
                    ? "line?"
                    : Speech.line(this, s.member, server.getPlayerList().getPlayers(), LineRole.ANSWER);
            if (reply != null) speak(s, reply);
        });
    }

    public void onBlockPlaced(ServerPlayer player, Block block, BlockPos pos) {
        dues.placed(player, block, pos);
        // Every player's base is protected, whether they joined the cast or not.
        data.bases.add(player.level().dimension().identifier().toString(), pos, Stagecraft.isImportant(block));
        data.setDirty();
        CastMember member = data.cast.get(player.getUUID());
        if (!data.enabled || member == null || !member.isCast()) return;
        member.addPlacement(BuiltInRegistries.BLOCK.getKey(block).toString(),
                player.level().dimension().identifier().toString(), pos);
        data.setDirty();
    }

    /**
     * Every damage event on a living entity. Keeps non-lethal danger non-lethal, and turns a would-be death in the
     * Unmasking into a blackout.
     * @return false to cancel the damage
     */
    public boolean allowDamage(LivingEntity entity, DamageSource source, float amount) {
        if (!dues.allowPursuitDamage(entity, source, amount)) return false;
        if (!(entity instanceof ServerPlayer player)) return true;
        if (!traps.allowFallDamage(player, source, amount)) return false;
        if (!data.enabled) return true;
        if (danger() == Danger.OFF && source.getEntity() instanceof UnderstudyEntity) return false;
        if (unmasking != null && unmasking.isParticipant(player.getUUID())) return unmasking.allowDamage(player, amount);
        if (!dues.socialDamage(player, source, amount)) return false;
        Entity attacker = source.getEntity();
        if (!(attacker instanceof UnderstudyEntity)) return true;
        if (lethalTraps() || player.getHealth() - amount >= 2.0F) return true;
        if (player.getHealth() > 2.0F) player.setHealth(2.0F);
        return false;
    }

    public void onDeath(LivingEntity entity) {
        if (entity instanceof ServerPlayer player) illusions.clear(player.getUUID(), null);
    }

    /** Changing dimension: anything that was only on their screen is gone. */
    public void onChangedDimension(ServerPlayer player) {
        if (unmasking != null) unmasking.onPlayerLeft(player);
        dues.changedWorld(player);
        illusions.clear(player.getUUID(), null);
    }

    /** Gives a player left in spectator by a 0.7 finale hunt their game mode and place back. */
    void restoreRecast(ServerPlayer player) {
        UnderstudyData.Recast r = data.recast.remove(player.getUUID());
        if (r == null) return;
        data.setDirty();
        ServerLevel level = server.getLevel(ResourceKey.create(Registries.DIMENSION, Identifier.parse(r.dimension())));
        if (level == null) level = server.overworld();
        dev.understudy.Mc.teleport(player, level, r.x(), r.y(), r.z(), player.getYRot(), player.getXRot());
        player.setGameMode(GameType.byName(r.gameMode(), GameType.SURVIVAL));
        player.sendSystemMessage(Component.literal("You're yourself again. For now.").withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC));
    }

    public void onStandInTouched(UnderstudyEntity body) {
        if (apparitions.owns(body)) {
            apparitions.onTouched(body);
            return;
        }
        if (insomnia.owns(body)) {
            insomnia.dismiss(body);
            return;
        }
        if (lure != null && lure.owns(body)) {
            lure.onTouched(body);
            return;
        }
        if (show != null && show.body == body && !show.revealed) endShow("touched");
        splitCast.onBodyTouched(body);
    }

    /**
     * Something hurt an Understudy body. If it's the Unmasking's clone, the Unmasking decides (it only takes damage
     * while exposed).
     * @return true if this body is the clone (the caller does nothing else)
     */
    public boolean onCloneHurt(UnderstudyEntity body, DamageSource source, float amount) {
        if (dues.costumeHit(body, amount, false)) return true;
        if (unmasking == null || !unmasking.isClone(body)) return false;
        if (source.getEntity() instanceof ServerPlayer) unmasking.onHit(source, amount);
        return true;
    }

    // ---------------------------------------------------------------- the Unmasking

    private void considerUnmasking() {
        if (unmaskedThisSession || data.season.minutesSinceUnmasking() < Unmasking.minutesBetween(data.intensity)) return;
        if (random.nextDouble() > Unmasking.chancePerCheck(data.intensity)) return;
        List<ServerPlayer> group = Unmasking.findGroup(this);
        if (group != null) startUnmasking(group, false);
    }

    /**
     * Starts the Unmasking around {@code group}. Cued ones skip the trigger rules (time, place, once per session)
     * and cut whatever else is running; the danger setting always applies.
     * @return null on success, or why not
     */
    @Nullable
    public String startUnmasking(List<ServerPlayer> group, boolean forced) {
        if (unmasking != null) return "An Unmasking is already running.";
        if (!data.enabled) return "The Understudy is disabled on this world.";
        if (!forced && busy()) return "Something else is running.";
        if (forced) {
            if (show != null) endShow("cut for the Unmasking");
            splitCast.end("cut for the Unmasking");
            contradictions.end();
            if (lure != null) lure.finish("cut for the Unmasking");
            lure = null;
            apparitions.end("cut");
        }
        Unmasking u = Unmasking.start(this, group, forced);
        if (u == null) return "Nobody here can take part (creative or spectator).";
        dues.stopEncounters();
        unmasking = u;
        unmaskedThisSession = true;
        return null;
    }

    /** Stage manager's "cue end": the Unmasking stops too, with no result. */
    public void cutUnmasking(String why) {
        if (unmasking != null) unmasking.cut(why);
        unmasking = null;
    }

    public String describeUnmasking() {
        return unmasking == null ? "No Unmasking running." : unmasking.describe();
    }

    // ---------------------------------------------------------------- learning

    private void sampleHabits() {
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            CastMember member = data.cast.get(player.getUUID());
            if (member != null && !player.isSpectator()) member.playTicks += SAMPLE_EVERY;
            if (member == null || !member.isCast()) continue;
            if (!player.onGround() || player.isSpectator() || player.isPassenger()) continue;
            member.addSample(player.level().dimension().identifier().toString(), player.blockPosition());
            data.setDirty();
        }
    }

    private void recordTrails() {
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            if (p.isSpectator()) continue;
            ArrayDeque<TrailPoint> t = trails.computeIfAbsent(p.getUUID(), k -> new ArrayDeque<>());
            t.addLast(new TrailPoint(ticks, p.level().dimension().identifier().toString(), p.position()));
            while (t.size() > 40) t.removeFirst();
        }
    }

    private void learnCalls() {
        for (CallLearner.Learned l : callLearner.tick(ticks, (id, dim) -> {
            ServerPlayer p = server.getPlayerList().getPlayer(id);
            return p == null || !p.level().dimension().identifier().toString().equals(dim) ? null : p.position();
        })) {
            CastMember m = data.cast.get(l.speaker());
            if (m != null && m.chatConsent && m.isCast() && m.addCallLine(l.line())) data.setDirty();
        }
    }

    private static void rememberSkin(ServerPlayer player, CastMember member) {
        for (Property p : player.getGameProfile().properties().get("textures")) {
            member.skinValue = p.value();
            member.skinSignature = p.signature();
            return;
        }
    }

    // ---------------------------------------------------------------- consent

    private void sendAudition(ServerPlayer player) {
        MutableComponent msg = Component.empty()
                .append(Component.literal("[Understudy] ").withStyle(ChatFormatting.DARK_RED))
                .append(Component.literal("This world runs the Understudy horror mod. With your permission it learns "
                        + "how you chat in public, where you walk and which blocks you build with, then may pretend "
                        + "to be you while you're offline or away. Everything is saved on this server, in the world folder, "
                        + "and is never sent anywhere else. No AI. /msg and commands are never read.\n").withStyle(ChatFormatting.GRAY))
                .append(button("[Join the cast]", "/understudy consent all", "Chat style + habits", ChatFormatting.GREEN))
                .append(" ")
                .append(button("[Habits only]", "/understudy consent habits", "It can look and move like you, but never speaks as you", ChatFormatting.YELLOW))
                .append(" ")
                .append(button("[Decline]", "/understudy consent none", "Never learn from me or play me", ChatFormatting.RED));
        player.sendSystemMessage(msg);
    }

    private static MutableComponent button(String label, String command, String hover, ChatFormatting color) {
        return Component.literal(label).withStyle(style -> style.withColor(color)
                .withClickEvent(new ClickEvent.RunCommand(command))
                .withHoverEvent(new HoverEvent.ShowText(Component.literal(hover))));
    }

    public void setConsent(ServerPlayer player, boolean chat, boolean habits) {
        CastMember member = data.member(player.getUUID(), player.getGameProfile().name());
        member.consentAsked = true;
        member.chatConsent = chat && habits;
        member.habitsConsent = habits;
        if (!member.chatConsent) {
            // Habits only (or declined): it must never speak as them again, so the learned lines go too.
            member.lines.clear();
            member.callLines.clear();
            callLearner.forget(member.id);
            if (show != null && show.member == member) show.linesLeft = 0;
        }
        if (!habits) {
            member.forgetLearned();
            if (show != null && show.member == member) endShow("consent withdrawn");
            splitCast.endFor(member);
            if (lure != null && lure.member == member) {
                lure.finish("consent withdrawn");
                lure = null;
            }
            data.anonymise(member);
        } else {
            rememberSkin(player, member);
        }
        data.setDirty();
    }

    public void forget(ServerPlayer player) {
        dues.forget(player);
        CastMember member = data.cast.get(player.getUUID());
        if (member == null) return;
        if (show != null && show.member == member) endShow("forgotten");
        splitCast.endFor(member);
        if (lure != null && lure.member == member) {
            lure.finish("forgotten");
            lure = null;
        }
        callLearner.forget(member.id);
        member.forgetLearned();
        member.chatConsent = false;
        member.habitsConsent = false;
        member.consentAsked = true;
        data.anonymise(member);
        data.setDirty();
    }

    // ---------------------------------------------------------------- the Stand-In

    static final long AWAY_IDLE_MILLIS = 3 * 60_000L;
    static final double AWAY_DISTANCE = 150;

    /**
     * Why an online cast member counts as away, or null if they're with the others: AFK for 3 minutes, in a
     * dimension nobody else is in, or 150+ blocks from everyone.
     */
    @Nullable
    String away(CastMember member) {
        ServerPlayer p = server.getPlayerList().getPlayer(member.id);
        if (p == null || p.isSpectator()) return null;
        if (net.minecraft.util.Util.getMillis() - p.getLastActionTime() > AWAY_IDLE_MILLIS) return "AFK";
        double nearest = Double.MAX_VALUE;
        for (ServerPlayer o : server.getPlayerList().getPlayers()) {
            if (o == p || o.isSpectator()) continue;
            if (o.level() == p.level()) nearest = Math.min(nearest, o.distanceTo(p));
        }
        if (nearest == Double.MAX_VALUE) {
            boolean anyoneElse = server.getPlayerList().getPlayers().stream().anyMatch(o -> o != p && !o.isSpectator());
            return anyoneElse ? "in another dimension" : null;
        }
        return nearest > AWAY_DISTANCE ? "far away" : null;
    }

    private void considerStandIn() {
        if (server.getPlayerList().getPlayers().stream().noneMatch(Stagecraft::vulnerable)) return;
        Intensity intensity = data.intensity;
        if (System.currentTimeMillis() - data.lastPerformanceMillis < intensity.cooldownMillis) return;
        if (random.nextDouble() > intensity.chancePerCheck) return;
        // Offline friends, and friends who are online but away (AFK, far off, another dimension): a group playing
        // together sees it too, not only when someone is missing.
        List<CastMember> candidates = data.cast.values().stream()
                .filter(CastMember::isCast)
                .filter(m -> server.getPlayerList().getPlayer(m.id) == null || away(m) != null)
                .filter(m -> m.samples >= intensity.minSamples)
                .toList();
        if (candidates.isEmpty()) return;
        // "Previously on...": the promised part goes first.
        CastMember pick = candidates.stream().filter(m -> m.id.equals(data.nextRole)).findFirst()
                .orElse(candidates.get(random.nextInt(candidates.size())));
        if (startStandIn(pick, false) == null && pick.id.equals(data.nextRole)) {
            data.nextRole = null;
            data.setDirty();
        }
    }

    /** @return null on success, or why the Understudy couldn't go on. */
    @Nullable
    public String startStandIn(CastMember member, boolean forced) {
        if (show != null) return "A performance is already running.";
        if (unmasking != null) return "The Unmasking is running.";
        if (lure != null) {
            if (!forced) return "A lure is running.";
            lure.finish("cut for a Stand-In");
            lure = null;
        }
        if (splitCast.active()) {
            if (!forced) return "A scene is running.";
            splitCast.end("cut for a Stand-In");
        }
        if (!member.isCast()) return member.name + " is not in the cast (no consent).";
        boolean online = server.getPlayerList().getPlayer(member.id) != null;
        // Automatic Stand-Ins only play absent or away friends. A cued one may play someone who is online (solo
        // testing, or "two of them" on camera): no fake join/leave or tab row then, since the real one is listed.
        boolean coveringAway = online && (!forced || away(member) != null);
        if (coveringAway && away(member) == null) return member.name + " is online and with the others right now.";
        if (server.getPlayerList().getPlayerCount() == 0) return "Nobody is online to watch.";
        if (member.cells.isEmpty()) return "The Understudy hasn't learned where " + member.name + " walks yet.";

        Stage stage = findStage(member, forced ? 8 : 20, forced ? 160 : 80, coveringAway ? member.id : null);
        if (stage == null) return "No spot " + member.name + " often visits is loaded and out of sight right now.";

        UnderstudyEntity body = UnderstudyMod.UNDERSTUDY.create(stage.level, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
        if (body == null) return "Could not create the stand-in.";
        body.setCast(member.id, member.name);
        if (coveringAway) body.hideFrom(member.id);
        body.snapTo(stage.spawn.getX() + 0.5, stage.spawn.getY(), stage.spawn.getZ() + 0.5, random.nextFloat() * 360F, 0F);
        body.finalizeSpawn(stage.level, stage.level.getCurrentDifficultyAt(stage.spawn), EntitySpawnReason.COMMAND, null);
        topPaletteBlock(member).ifPresent(b -> body.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(b)));

        int latency = 20 + random.nextInt(70);
        if (!online) {
            FakePresence.announceJoin(server, member);
            FakePresence.showRow(server, member, latency);
        }
        stage.level.addFreshEntity(body);

        int duration = (data.intensity == Intensity.CREATOR ? 1800 : 2400) + random.nextInt(2400);
        Performance s = new Performance(member, stage.level, body, ticks, duration, latency, stage.route, stage.buildSite);
        s.memberOnline = online;
        s.coveringAway = coveringAway;
        boolean canTalk = member.chatConsent && member.lines.size() >= data.intensity.minLines;
        s.linesLeft = canTalk ? 1 + random.nextInt(2) : 0;
        s.nextLineTick = ticks + 300 + random.nextInt(500);
        show = s;
        UnderstudyMod.LOG.debug("Stand-in for {} started", member.name);
        return null;
    }

    private record Stage(ServerLevel level, BlockPos spawn, List<BlockPos> route, @Nullable BlockPos buildSite) {}

    @Nullable
    private Stage findStage(CastMember member, double minDist, double maxDist, @Nullable UUID absent) {
        List<int[]> options = new ArrayList<>();
        List<ServerLevel> optionLevels = new ArrayList<>();
        for (Map.Entry<String, Map<Long, int[]>> dim : member.cells.entrySet()) {
            ServerLevel level = server.getLevel(ResourceKey.create(Registries.DIMENSION, Identifier.parse(dim.getKey())));
            if (level == null || level.players().stream().allMatch(p -> p.getUUID().equals(absent))) continue;
            for (int[] c : dim.getValue().values()) {
                BlockPos pos = new BlockPos(c[0], c[1], c[2]);
                double nearest = nearestPlayerDistance(level, pos, absent);
                if (nearest < minDist || nearest > maxDist) continue;
                if (!standable(level, pos)) continue;
                options.add(c);
                optionLevels.add(level);
            }
        }
        if (options.isEmpty()) return null;

        int total = options.stream().mapToInt(c -> c[3]).sum();
        int pick = random.nextInt(Math.max(1, total));
        int index = 0;
        for (int i = 0; i < options.size(); i++) {
            pick -= options.get(i)[3];
            if (pick < 0) { index = i; break; }
        }
        int[] chosen = options.get(index);
        ServerLevel level = optionLevels.get(index);
        BlockPos spawn = new BlockPos(chosen[0], chosen[1], chosen[2]);
        String dimId = level.dimension().identifier().toString();

        List<BlockPos> route = member.cells.get(dimId).values().stream()
                .filter(c -> new BlockPos(c[0], c[1], c[2]).closerThan(spawn, 40))
                .sorted(Comparator.comparingInt((int[] c) -> c[3]).reversed())
                .limit(12)
                .map(c -> new BlockPos(c[0], c[1], c[2]))
                .filter(p -> level.isLoaded(p))
                .toList();

        BlockPos site = member.buildSites.stream()
                .filter(b -> b.dimension().equals(dimId) && b.pos().closerThan(spawn, 64) && level.isLoaded(b.pos()))
                .map(CastMember.BuildSite::pos)
                .min(Comparator.comparingDouble(p -> p.distSqr(spawn)))
                .orElse(null);
        return new Stage(level, spawn, route.isEmpty() ? List.of(spawn) : route, site);
    }

    private static double nearestPlayerDistance(ServerLevel level, BlockPos pos) {
        return nearestPlayerDistance(level, pos, null);
    }

    private static double nearestPlayerDistance(ServerLevel level, BlockPos pos, @Nullable UUID except) {
        double best = Double.MAX_VALUE;
        for (ServerPlayer p : level.players()) {
            if (p.isSpectator() || p.getUUID().equals(except)) continue;
            best = Math.min(best, Math.sqrt(p.distanceToSqr(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5)));
        }
        return best;
    }

    static boolean standable(Level level, BlockPos feet) {
        // Only where entities actually move: with a low simulation distance (common on Aternos) a chunk can be loaded
        // but frozen, and a body put there would just stand still.
        if (!level.getWorldBorder().isWithinBounds(feet)) return false;
        if (level instanceof ServerLevel server ? !server.isPositionEntityTicking(feet) : !level.isLoaded(feet)) return false;
        return level.getFluidState(feet).isEmpty() && level.getFluidState(feet.above()).isEmpty()
                && level.getBlockState(feet).getCollisionShape(level, feet).isEmpty()
                && level.getBlockState(feet.above()).getCollisionShape(level, feet.above()).isEmpty()
                && level.getBlockState(feet.below()).isFaceSturdy(level, feet.below(), Direction.UP);
    }

    private void tickShow(Performance s) {
        if (s.body.isRemoved()) {
            endShow("vanished");
            return;
        }
        if (s.coveringAway && ticks % 40 == 0 && away(s.member) == null) {
            endShow("the real " + s.member.name + " came back");
            return;
        }
        if (!s.memberOnline && !s.identityDropped && ticks % 100 == 0) {
            // Drift like a real connection, now and then a spike.
            int drift = random.nextInt(11) - 5;
            s.latency = Mth.clamp(s.latency + drift, 15, 110);
            int shown = random.nextInt(25) == 0 ? s.latency + 60 + random.nextInt(80) : s.latency;
            server.getPlayerList().broadcastAll(FakePresence.latencyUpdate(s.member, shown));
        }
        if (s.revealed) {
            tickReveal(s);
            return;
        }
        long elapsed = ticks - s.startTick;

        if (ticks % 10 == 0) {
            for (ServerPlayer p : s.level.players()) {
                if (p.isSpectator()) continue;
                double d = p.distanceTo(s.body);
                if (d < 5.0) {
                    endShow("approached by " + p.getGameProfile().name());
                    return;
                }
                if (d < 64 && p.hasLineOfSight(s.body)) s.witnesses.add(p.getGameProfile().name());
            }
        }

        if (ticks >= s.nextRouteTick && s.body.getNavigation().isDone()) {
            BlockPos target = s.route.get(random.nextInt(s.route.size()));
            s.body.getNavigation().moveTo(target.getX() + 0.5, target.getY(), target.getZ() + 0.5, 1.0);
            s.nextRouteTick = ticks + 40 + random.nextInt(160);
        }
        if (ticks % 40 == 0 && random.nextFloat() < 0.3F) {
            net.minecraft.world.entity.player.Player nearest = s.level.getNearestPlayer(s.body, 24);
            if (nearest != null && !nearest.isSpectator()) s.body.getLookControl().setLookAt(nearest, 30F, 30F);
        }

        if (s.linesLeft > 0 && ticks >= s.nextLineTick) {
            s.linesLeft--;
            s.nextLineTick = ticks + 400 + random.nextInt(800);
            String line = Speech.line(this, s.member, server.getPlayerList().getPlayers(), Speech.standInRole(s));
            if (line != null) speak(s, line);
        }

        if (!s.evidenceDone && elapsed > s.durationTicks * 0.65) {
            s.evidenceDone = true;
            leaveEvidence(s);
        }
        if (elapsed >= s.durationTicks) endShow("exit");
    }

    // ---------------------------------------------------------------- caught in the Spotlight

    /** The costume comes off: "line?", the borrowed name leaves the game, darkness, a bell, a bow. */
    private void reveal(Performance s, String cause) {
        if (s.revealed) return;
        if (s.member.chatConsent) speak(s, "line?");
        s.revealed = true;
        s.revealTick = ticks;
        s.revealCause = cause;
        s.body.revealTrueForm();
        if (!s.memberOnline) {
            FakePresence.announceLeave(server, s.member);
            FakePresence.hideRow(server, s.member.id);
            s.identityDropped = true;
        }
        for (ServerPlayer p : s.level.players()) {
            if (!p.isSpectator() && p.distanceTo(s.body) < 32) {
                p.addEffect(new MobEffectInstance(MobEffects.DARKNESS, 120, 0, false, false));
                s.witnesses.add(p.getGameProfile().name());
            }
        }
        s.level.playSound(null, s.body.blockPosition(), SoundEvents.BELL_RESONATE, SoundSource.HOSTILE, 2.0F, 0.5F);
    }

    private void tickReveal(Performance s) {
        long t = ticks - s.revealTick;
        net.minecraft.world.entity.player.Player nearest = s.level.getNearestPlayer(s.body, 32);
        if (nearest != null) s.body.getLookControl().setLookAt(nearest, 30F, 30F);
        s.body.setPose(t >= 30 && t < 70 ? Pose.CROUCHING : Pose.STANDING);   // the bow
        if (t >= 80) endShow(s.revealCause);
    }

    /** Ops only: starts the whole story again on this world. What it learned about the cast is kept. */
    public void resetStory() {
        stopEverything("reset");
        data.season.reset();
        unmaskedThisSession = false;
        data.playbill.clear();
        data.pendingPlaybill.clear();
        data.usedLures.clear();
        data.lastPerformanceMillis = 0;
        data.lastSceneMillis = 0;
        tension.reset();
        insomnia.reset();
        data.setDirty();
    }

    private static void give(ServerPlayer player, ItemStack stack) {
        if (!player.getInventory().add(stack)) player.drop(stack, false);
    }

    // ---------------------------------------------------------------- the Spotlight

    public void onSpotlightCaught(ServerPlayer accuser, UnderstudyEntity body) {
        if (!running() || !Stagecraft.vulnerable(accuser)) return;
        if (dues.costumeHit(body, 0, true)) return;
        if (unmasking != null && unmasking.isClone(body)) {
            unmasking.onSpotlight(accuser);
            return;
        }
        if (show != null && show.body == body) {
            if (!show.revealed) reveal(show, "caught in the spotlight by " + accuser.getGameProfile().name());
            return;
        }
        if (lure != null && lure.owns(body)) {
            lure.onSpotlight(body);
            tension.rest(accuser.getUUID());
            return;
        }
        if (apparitions.owns(body)) {
            apparitions.onSpotlight(body);
            tension.rest(accuser.getUUID());
            return;
        }
        if (insomnia.owns(body)) {
            insomnia.dismiss(body);
            return;
        }
        splitCast.onSpotlight(accuser, body);
        tension.rest(accuser.getUUID());
    }

    /** Wrong accusation: the real friend glows, the accuser hears applause, and the Understudy comes back sooner. */
    public void onSpotlightWrong(ServerPlayer accuser, ServerPlayer accused) {
        if (!running() || !Stagecraft.vulnerable(accuser) || !Stagecraft.vulnerable(accused)) return;
        if (unmasking != null) {
            unmasking.onWrongSpotlight(accuser, accused);
            return;
        }
        accused.addEffect(new MobEffectInstance(MobEffects.GLOWING, 200, 0, false, false));
        accuser.sendSystemMessage(Component.literal("Somewhere, someone is clapping.")
                .withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC));
        for (int i = 0; i < 6; i++) {
            schedule(i * 4 + random.nextInt(3), () -> dev.understudy.Mc.notify(accuser, SoundEvents.NOTE_BLOCK_HAT.value(),
                    SoundSource.HOSTILE, 0.6F, 1.6F + random.nextFloat() * 0.3F));
        }
        // Standing ovation: it comes back sooner.
        data.lastPerformanceMillis = Math.min(data.lastPerformanceMillis, System.currentTimeMillis() - data.intensity.cooldownMillis / 2);
        tension.applause();
        CastMember accusedMember = data.cast.get(accused.getUUID());
        if (accusedMember != null && accusedMember.isCast()) {
            String accuserName = accuser.getGameProfile().name();
            data.addPlaybill(new PlaybillEntry(System.currentTimeMillis(), accusedMember.name, List.of(accuserName), List.of(), 0,
                    accuserName + " put the real " + accusedMember.name + " in the spotlight. Standing ovation."));
        }
        data.setDirty();
    }

    /** A chat line "from" a cast member that only {@code target} receives. */
    void sendFakeChat(ServerPlayer target, CastMember member, String text) {
        if (ServerPlayNetworking.canSend(target, FakeChatPayload.TYPE)) {
            ServerPlayNetworking.send(target, new FakeChatPayload(member.id, member.name, text));
        } else {
            // No Understudy in their game (only Simple Voice Chat, or vanilla): a plain line that looks like chat.
            target.sendSystemMessage(plainChat(member, text));
        }
    }

    private static Component plainChat(CastMember member, String text) {
        return Component.literal("<" + member.name + "> " + text);
    }

    /** A chat line "from" a cast member that everyone receives. */
    void speakToAll(CastMember member, String text) {
        FakeChatPayload payload = new FakeChatPayload(member.id, member.name, text);
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            if (ServerPlayNetworking.canSend(p, FakeChatPayload.TYPE)) ServerPlayNetworking.send(p, payload);
            else p.sendSystemMessage(plainChat(member, text));
        }
    }

    void onLureFinished(Lure finished) {
        if (lure == finished) lure = null;
    }

    // ---------------------------------------------------------------- haunts (traps, lures, echoes)

    /**
     * Lures {@code target} with a friend's call. With no member given, picks a cast member whose real self is far away.
     * @return null on success, or why not
     */
    @Nullable
    public String startLure(ServerPlayer target, @Nullable CastMember member, boolean forced) {
        String targetError = cueTargetError(target);
        if (targetError != null) return targetError;
        if (lure != null) return "A lure is already running.";
        if (!forced && busy()) return "Something else is running.";
        if (member == null) {
            String dim = target.level().dimension().identifier().toString();
            List<CastMember> options = data.cast.values().stream()
                    .filter(CastMember::isCast)
                    .filter(m -> !m.id.equals(target.getUUID()))
                    .filter(m -> m.cells.containsKey(dim))
                    .toList();
            if (options.isEmpty()) return "No other cast member has been learned in this dimension yet.";
            member = options.get(random.nextInt(options.size()));
        }
        Object result = Lure.start(this, target, member, forced);
        if (result instanceof String error) return error;
        lure = (Lure) result;
        return null;
    }

    /** Stage-manager cues for traps. Forced: skips "alone", play time and cooldowns, but never the base rule. */
    @Nullable
    public String cueTrap(ServerPlayer target, Traps.Kind kind) {
        String error = cueTargetError(target);
        if (error != null) return error;
        if (danger() == Danger.OFF) return "Danger is off (/understudy danger hurts|lethal), or the server is on peaceful.";
        boolean lethal = lethalTraps();
        return switch (kind) {
            case COLLAPSE -> traps.collapse(target, lethal, true);
            case ORE -> traps.bait(target, lethal, true, null);
            case LIGHTSOUT -> traps.lightsOut(target);
            case SEALED -> {
                String e = traps.seal(target, true);
                if (e == null) traps.lightsOut(target);
                yield e;
            }
        };
    }

    @Nullable
    public String cueEcho(ServerPlayer target) {
        String error = cueTargetError(target);
        if (error != null) return error;
        return ambience.echo(target, true);
    }

    // ---------------------------------------------------------------- the tension director and the night

    @Nullable
    private String cueTargetError(ServerPlayer target) {
        if (!running()) return "The Understudy is disabled on this world.";
        return Stagecraft.vulnerable(target) ? null : "This cue needs a survival player.";
    }

    /** Every scare the tension director knows, by id (for /understudy cue haunt). */
    public static List<String> scareIds() {
        return java.util.Arrays.stream(Scare.values()).map(Scare::id).toList();
    }

    public static List<String> bedIds() {
        return java.util.Arrays.stream(Insomnia.Kind.values()).map(Insomnia.Kind::id).toList();
    }

    /** Stage manager's "cue end": private scenes stop too. */
    public void cutScenes() {
        contradictions.end();
    }

    /** Stage-manager cue: one scare, now. */
    @Nullable
    public String cueScare(ServerPlayer target, String id) {
        String error = cueTargetError(target);
        if (error != null) return error;
        Scare scare;
        try {
            scare = Scare.parse(id);
        } catch (IllegalArgumentException e) {
            return "Unknown scare. Use one of: " + String.join(", ", scareIds());
        }
        if (scare.needsDanger && danger() == Danger.OFF) return "Danger is off (/understudy danger hurts|lethal), or the server is on peaceful.";
        return tension.run(scare, target, true);
    }

    /** Stage-manager cue for the night: arm what happens the next time they try to sleep. */
    @Nullable
    public String cueBed(ServerPlayer target, String id) {
        String error = cueTargetError(target);
        if (error != null) return error;
        Insomnia.Kind kind;
        try {
            kind = Insomnia.Kind.valueOf(id.toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            return "Use occupied or wake.";
        }
        insomnia.arm(target, kind);
        return null;
    }

    public String describeTension(ServerPlayer player) {
        return tension.describe(player);
    }

    /** A player hit or clicked a block: per-viewer fake blocks dissolve when touched. */
    public void onTouchBlock(ServerPlayer player, BlockPos pos) {
        traps.onTouchBlock(player, pos);
    }

    /** Fabric's sleep check. @return a reason they can't sleep, or null to let vanilla decide */
    @Nullable
    public net.minecraft.world.entity.player.Player.BedSleepingProblem allowSleep(ServerPlayer player, BlockPos head) {
        if (!running() || !Stagecraft.vulnerable(player) || unmaskingActive()) return null;
        if (dues.sleep(player, head)) return net.minecraft.world.entity.player.Player.BedSleepingProblem.OTHER_PROBLEM;
        return insomnia.allowSleep(player, head);
    }

    /** The member's most-used block that is safe to place (or fake), or null if they haven't built anything. */
    @Nullable
    static Block topSafeBlock(CastMember member, ServerLevel level) {
        return member.palette.entrySet().stream()
                .sorted(Map.Entry.<String, Integer>comparingByValue().reversed())
                .map(e -> BuiltInRegistries.BLOCK.getValue(Identifier.parse(e.getKey())))
                .filter(b -> isSafeEvidence(level, b))
                .findFirst()
                .orElse(null);
    }

    private void speak(Performance s, String text) {
        FakeChatPayload payload = new FakeChatPayload(s.member.id, s.member.name, text);
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            if (s.coveringAway && p.getUUID().equals(s.member.id)) continue;
            if (ServerPlayNetworking.canSend(p, FakeChatPayload.TYPE)) ServerPlayNetworking.send(p, payload);
            else p.sendSystemMessage(plainChat(s.member, text));
        }
        s.said.add(text);
    }

    /** Leaves a few blocks from the member's favourite palette at a spot they were building. */
    private void leaveEvidence(Performance s) {
        if (s.buildSite == null || data.intensity == Intensity.SUBTLE) return;
        List<Block> blocks = s.member.palette.entrySet().stream()
                .sorted(Map.Entry.<String, Integer>comparingByValue().reversed())
                .map(e -> BuiltInRegistries.BLOCK.getValue(Identifier.parse(e.getKey())))
                .filter(b -> isSafeEvidence(s.level, b))
                .limit(3)
                .toList();
        if (blocks.isEmpty()) return;
        int budget = data.intensity == Intensity.CREATOR ? 5 : 3;
        for (BlockPos pos : BlockPos.betweenClosed(s.buildSite.offset(-2, -1, -2), s.buildSite.offset(2, 1, 2))) {
            if (budget <= 0) break;
            if (!s.level.isLoaded(pos) || !s.level.getBlockState(pos).isAir()) continue;
            if (!s.level.getBlockState(pos.below()).isFaceSturdy(s.level, pos.below(), Direction.UP)) continue;
            if (nearestPlayerDistance(s.level, pos) < 8) continue;
            if (random.nextFloat() > 0.35F) continue;
            BlockState state = blocks.get(random.nextInt(blocks.size())).defaultBlockState();
            s.level.setBlock(pos.immutable(), state, Block.UPDATE_ALL);
            s.blocksPlaced++;
            budget--;
        }
        if (danger() != Danger.OFF) {
            if (random.nextFloat() < 0.5F) {
                String framed = Mischief.frameChests(data, s.level, s.member, random);
                if (framed != null) s.mischief.add(framed);
            }
            int doors = Mischief.openDoors(s.level, s.buildSite);
            if (doors > 0) s.mischief.add("left " + doors + " door(s) open");
        }
    }

    private static boolean isSafeEvidence(ServerLevel level, Block block) {
        if (block == Blocks.AIR || block instanceof EntityBlock || block instanceof FallingBlock) return false;
        String id = BuiltInRegistries.BLOCK.getKey(block).getPath();
        if (id.contains("redstone") || id.contains("tnt") || id.contains("piston") || id.contains("command")) return false;
        return block.defaultBlockState().isCollisionShapeFullBlock(level, BlockPos.ZERO);
    }

    private static java.util.Optional<Block> topPaletteBlock(CastMember member) {
        return member.palette.entrySet().stream()
                .max(Map.Entry.comparingByValue())
                .map(e -> BuiltInRegistries.BLOCK.getValue(Identifier.parse(e.getKey())))
                .filter(b -> b != Blocks.AIR);
    }

    public void endShow(String reason) {
        Performance s = show;
        if (s == null) return;
        show = null;
        if (reason.equals("exit") && !s.evidenceDone) leaveEvidence(s);
        if (!s.memberOnline && !s.identityDropped) {
            FakePresence.announceLeave(server, s.member);
            FakePresence.hideRow(server, s.member.id);
        }
        if (!s.body.isRemoved()) s.body.discard();
        long now = System.currentTimeMillis();
        // Caught in the spotlight: it rests twice as long before going on again.
        data.lastPerformanceMillis = s.revealCause.startsWith("caught") ? now + data.intensity.cooldownMillis : now;
        String exit = s.mischief.isEmpty() ? reason : reason + "; " + String.join("; ", s.mischief);
        data.addPlaybill(new PlaybillEntry(now, s.member.name, List.copyOf(s.witnesses),
                List.copyOf(s.said), s.blocksPlaced, exit));
    }

    public boolean isPerforming() {
        return show != null;
    }

    @Nullable
    public String currentCastName() {
        return show == null ? null : show.member.name;
    }
}
