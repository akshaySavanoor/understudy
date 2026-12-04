package dev.understudy.director;

import dev.understudy.data.CastMember;
import dev.understudy.data.PlaybillEntry;
import dev.understudy.data.Season;
import dev.understudy.data.UnderstudyData;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.protocol.game.ClientboundSetSubtitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitlesAnimationPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.Filterable;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.WrittenBookContent;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Cue cards: secret challenges for the cast, written from what everyone is doing right now.
 * <p>
 * Every night each cast member sees the same programme line, so nobody can tell who got a cue. Some nights (more
 * as the story darkens) one player is chosen; when the moment fits, the Understudy writes them a cue that only works
 * here and now: shadow the friend who just set off, greet someone the way the Understudy does, get a friend alone
 * underground so it can strike. Cues are hard, checked by the server, and pay well. Blow one and the Understudy
 * takes your part: you're next. Nothing is ever destroyed or taken for good.
 * <p>
 * The point: once any friend might be acting strange for a reward, "it wasn't me" stops settling anything.
 */
public final class Cues {
    public enum Kind {
        SHADOW(2), GREETING(2), STARE(1), TOUCH(2), LURE(2), ISOLATE(3), FORGERY(3);

        final int tier;

        Kind(int tier) {
            this.tier = tier;
        }

        public String id() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    enum Outcome { RUNNING, DONE, BLOWN, CANCELLED }

    /** How far a player can be noticed from. */
    private static final double SIGHT = 48;
    private static final long DEADLINE = 20L * 60 * 6;
    private static final long LONG_DEADLINE = 20L * 60 * 8;

    private final Director director;
    private final RandomSource random = RandomSource.create();
    private final Map<UUID, Cue> active = new HashMap<>();
    /** Chosen tonight; their cue is written when a moment fits. */
    private final Set<UUID> waiting = new HashSet<>();
    private final Map<UUID, Kind> lastKind = new HashMap<>();
    private final Map<UUID, List<ItemStack>> owed = new HashMap<>();
    /** "Director's choice" rewards waiting for a name to be clicked: player -> expiry tick. */
    private final Map<UUID, Long> choices = new HashMap<>();
    private long night = Long.MIN_VALUE;
    private boolean isNight;
    private int performedTonight, blownTonight;

    Cues(Director director) {
        this.director = director;
    }

    // ================================================================ the cues

    private abstract class Cue {
        final Kind kind;
        final UUID darerId, targetId;
        final String darerName, targetName;
        final long start, deadline;
        int phase;
        long phaseStart;
        long progress;
        String blownBecause = "time ran out";

        Cue(Kind kind, ServerPlayer darer, ServerPlayer target, long deadline) {
            this.kind = kind;
            this.darerId = darer.getUUID();
            this.targetId = target.getUUID();
            this.darerName = darer.getGameProfile().getName();
            this.targetName = target.getGameProfile().getName();
            this.start = director.ticks();
            this.deadline = start + deadline;
        }

        /** Every tick while it runs. */
        abstract Outcome tick(ServerPlayer darer, ServerPlayer target, long now);

        /** The task, in a few words, for the card and the action bar. */
        abstract String task();

        /** The rules, in full. */
        abstract String rules();

        @Nullable
        String status(long now) {
            return null;
        }

        void onHit(ServerPlayer darer, ServerPlayer victim) {}

        void onPlaced(ServerPlayer darer, Block block, BlockPos pos) {}

        Outcome blow(String why) {
            blownBecause = why;
            return Outcome.BLOWN;
        }
    }

    /** Follow them, unseen, at a distance. */
    private final class Shadow extends Cue {
        Shadow(ServerPlayer d, ServerPlayer t) {
            super(Kind.SHADOW, d, t, DEADLINE);
        }

        Outcome tick(ServerPlayer d, ServerPlayer t, long now) {
            if (d.level() != t.level()) return Outcome.RUNNING;
            double dist = d.distanceTo(t);
            if (dist < 32 && seen(t, d)) return blow(targetName + " saw you following");
            if (dist >= 8 && dist <= 24) progress++;
            return progress >= 20 * 60 ? Outcome.DONE : Outcome.RUNNING;
        }

        String task() {
            return "Shadow " + targetName + ".";
        }

        String rules() {
            return "Stay 8-24 blocks from " + targetName + " for 60 seconds in total.\n\nIf " + targetName
                    + " looks at you from closer than 32 blocks, the cue is blown.";
        }

        String status(long now) {
            return "shadowed " + progress / 20 + "/60 s";
        }
    }

    /** The Understudy's greeting: crouch at them, let them see it, then be gone. */
    private final class Greeting extends Cue {
        int crouches;
        boolean wasSneaking, witnessed;

        Greeting(ServerPlayer d, ServerPlayer t) {
            super(Kind.GREETING, d, t, DEADLINE);
        }

        Outcome tick(ServerPlayer d, ServerPlayer t, long now) {
            if (d.level() != t.level()) return Outcome.RUNNING;
            double dist = d.distanceTo(t);
            if (phase == 0) {
                boolean sneaking = d.isShiftKeyDown();
                if (sneaking && !wasSneaking && dist <= 5) crouches++;
                wasSneaking = sneaking;
                if (dist <= 8 && seen(t, d)) witnessed = true;
                if (crouches >= 4 && witnessed) {
                    phase = 1;
                    phaseStart = now;
                }
                return Outcome.RUNNING;
            }
            if (dist >= 24 && !t.hasLineOfSight(d)) return Outcome.DONE;
            return now - phaseStart > 20 * 15 ? blow("you didn't vanish in time") : Outcome.RUNNING;
        }

        String task() {
            return "Greet " + targetName + " the way the Understudy does.";
        }

        String rules() {
            return "Crouch 4 times within 5 blocks of " + targetName + ", while they're looking at you.\n\n"
                    + "Then vanish: within 15 seconds, be 24+ blocks away and out of their sight.\n\nSay nothing.";
        }

        String status(long now) {
            return phase == 0 ? "crouches " + Math.min(4, crouches) + "/4" + (witnessed ? ", they saw" : ", make them look")
                    : "vanish! " + Math.max(0, 15 - (now - phaseStart) / 20) + " s";
        }
    }

    /** Stand still and stare, the way it does. Let them notice. Then gone. */
    private final class Stare extends Cue {
        Vec3 anchor;
        long still, looked;

        Stare(ServerPlayer d, ServerPlayer t) {
            super(Kind.STARE, d, t, DEADLINE);
            anchor = d.position();
        }

        Outcome tick(ServerPlayer d, ServerPlayer t, long now) {
            if (d.level() != t.level()) return Outcome.RUNNING;
            double dist = d.distanceTo(t);
            if (phase == 0) {
                if (d.position().distanceTo(anchor) > 0.5) {
                    anchor = d.position();
                    still = 0;
                    looked = 0;
                    return Outcome.RUNNING;
                }
                if (dist >= 10 && dist <= 30) {
                    still++;
                    if (seen(t, d)) looked++;
                }
                if (still >= 200 && looked >= 40) {
                    phase = 1;
                    phaseStart = now;
                }
                return Outcome.RUNNING;
            }
            if (!t.hasLineOfSight(d) || dist > SIGHT) return Outcome.DONE;
            return now - phaseStart > 200 ? blow(targetName + " watched you leave") : Outcome.RUNNING;
        }

        String task() {
            return "Stare at " + targetName + ".";
        }

        String rules() {
            return "Stand completely still 10-30 blocks from " + targetName + " for 10 seconds. They must look at you"
                    + " for at least 2 of them.\n\nThen get out of their sight within 10 seconds.";
        }

        String status(long now) {
            return phase == 0 ? "still " + still / 20 + "/10 s, seen " + looked / 20 + "/2 s"
                    : "vanish! " + Math.max(0, 10 - (now - phaseStart) / 20) + " s";
        }
    }

    /** A tap on the shoulder from behind, and nobody there when they turn. */
    private final class Touch extends Cue {
        Touch(ServerPlayer d, ServerPlayer t) {
            super(Kind.TOUCH, d, t, DEADLINE);
        }

        Outcome tick(ServerPlayer d, ServerPlayer t, long now) {
            if (phase == 0) return Outcome.RUNNING;
            if (d.level() == t.level() && seen(t, d)) return blow(targetName + " turned and saw you");
            return now - phaseStart >= 20 * 20 ? Outcome.DONE : Outcome.RUNNING;
        }

        void onHit(ServerPlayer d, ServerPlayer victim) {
            if (phase != 0 || !victim.getUUID().equals(targetId)) return;
            Vec3 toDarer = d.getEyePosition().subtract(victim.getEyePosition()).normalize();
            if (victim.getViewVector(1.0F).dot(toDarer) > 0.0) {
                pendingBlow = targetName + " was facing you";
                return;
            }
            phase = 1;
            phaseStart = director.ticks();
        }

        @Nullable String pendingBlow;

        String task() {
            return "Touch " + targetName + " from behind.";
        }

        String rules() {
            return "Hit " + targetName + " once while they're facing away from you.\n\nThen stay out of their sight"
                    + " for 20 seconds. If they see you, it was you.";
        }

        String status(long now) {
            return phase == 0 ? "get behind them" : "hide! " + Math.max(0, 20 - (now - phaseStart) / 20) + " s";
        }
    }

    /** Bring them to a place of yours they've never been. */
    private final class Lure extends Cue {
        final String dimension;
        final BlockPos spot;

        Lure(ServerPlayer d, ServerPlayer t, String dimension, BlockPos spot) {
            super(Kind.LURE, d, t, LONG_DEADLINE);
            this.dimension = dimension;
            this.spot = spot;
        }

        Outcome tick(ServerPlayer d, ServerPlayer t, long now) {
            if (t.level().dimension().location().toString().equals(dimension)
                    && t.position().distanceTo(Vec3.atBottomCenterOf(spot)) <= 4) return Outcome.DONE;
            return Outcome.RUNNING;
        }

        String task() {
            return "Lure " + targetName + " to " + spot.getX() + " " + spot.getY() + " " + spot.getZ() + ".";
        }

        String rules() {
            return "A place you know and " + targetName + " has never been: " + spot.getX() + ", " + spot.getY() + ", "
                    + spot.getZ() + ".\n\nGet them within 4 blocks of it in 8 minutes. Don't tell them why.";
        }
    }

    /** Get them alone underground. The Understudy does the rest. */
    private final class Isolate extends Cue {
        Isolate(ServerPlayer d, ServerPlayer t) {
            super(Kind.ISOLATE, d, t, LONG_DEADLINE);
        }

        Outcome tick(ServerPlayer d, ServerPlayer t, long now) {
            boolean alone = Stagecraft.underground(t);
            if (alone) {
                for (ServerPlayer o : ((ServerLevel) t.level()).players()) {
                    if (o != t && !o.isSpectator() && o.distanceTo(t) < SIGHT) {
                        alone = false;
                        break;
                    }
                }
            }
            progress = alone ? progress + 1 : 0;
            return progress >= 20 * 45 ? Outcome.DONE : Outcome.RUNNING;
        }

        String task() {
            return "Leave " + targetName + " alone underground.";
        }

        String rules() {
            return "Get " + targetName + " underground with nobody (you included) within 48 blocks, for 45 seconds"
                    + " straight.\n\nThen it will come for them. You did this.";
        }

        String status(long now) {
            return "alone " + progress / 20 + "/45 s";
        }
    }

    /** Build something in a friend's style where someone will find it. Frame them. */
    private final class Forgery extends Cue {
        final String framedName;
        final Block block;
        final String dimension;
        final BlockPos spot;
        int placed;

        Forgery(ServerPlayer d, ServerPlayer t, String framedName, Block block, String dimension, BlockPos spot) {
            super(Kind.FORGERY, d, t, LONG_DEADLINE);
            this.framedName = framedName;
            this.block = block;
            this.dimension = dimension;
            this.spot = spot;
        }

        Outcome tick(ServerPlayer d, ServerPlayer t, long now) {
            return placed >= 6 ? Outcome.DONE : Outcome.RUNNING;
        }

        void onPlaced(ServerPlayer d, Block b, BlockPos pos) {
            if (b != block || !d.level().dimension().location().toString().equals(dimension) || !pos.closerThan(spot, 5)) return;
            for (ServerPlayer o : ((ServerLevel) d.level()).players()) {
                if (o != d && !o.isSpectator() && seen(o, d)) {
                    pendingBlow = o.getGameProfile().getName() + " saw you building";
                    return;
                }
            }
            placed++;
        }

        @Nullable String pendingBlow;

        String task() {
            return "Frame " + framedName + ".";
        }

        String rules() {
            return "Place 6 " + block.getName().getString() + " (" + framedName + "'s favourite block) within 4 blocks of "
                    + spot.getX() + ", " + spot.getY() + ", " + spot.getZ() + ", where " + targetName + " often goes.\n\n"
                    + "Nobody may see you place a single one.";
        }

        String status(long now) {
            return "placed " + placed + "/6";
        }
    }

    // ================================================================ writing a cue from the moment

    /** Tries to write a cue for {@code darer} that fits right now. */
    @Nullable
    private Cue write(ServerPlayer darer, @Nullable Kind only) {
        List<ServerPlayer> targets = new ArrayList<>();
        for (ServerPlayer p : director.server().getPlayerList().getPlayers()) {
            if (p == darer || p.isSpectator()) continue;
            CastMember m = director.data().cast.get(p.getUUID());
            if (m != null && m.isCast()) targets.add(p);
        }
        if (targets.isEmpty()) return null;
        Collections.shuffle(targets, new java.util.Random(random.nextLong()));
        List<Kind> kinds = new ArrayList<>(List.of(Kind.values()));
        Collections.shuffle(kinds, new java.util.Random(random.nextLong()));
        Kind last = lastKind.get(darer.getUUID());
        if (last != null && kinds.remove(last)) kinds.add(last);   // something different from last time, if possible
        for (Kind kind : kinds) {
            if (only != null && kind != only) continue;
            for (ServerPlayer target : targets) {
                Cue cue = tryKind(kind, darer, target);
                if (cue != null) return cue;
            }
        }
        return null;
    }

    @Nullable
    private Cue tryKind(Kind kind, ServerPlayer d, ServerPlayer t) {
        boolean sameLevel = d.level() == t.level();
        double dist = sameLevel ? d.distanceTo(t) : Double.MAX_VALUE;
        Season.Stage stage = director.stage();
        return switch (kind) {
            case SHADOW -> sameLevel && dist >= 16 && dist <= 96 && travelled(t, 20) ? new Shadow(d, t) : null;
            case GREETING -> sameLevel && dist <= 64 ? new Greeting(d, t) : null;
            case STARE -> sameLevel && dist <= 96 ? new Stare(d, t) : null;
            case TOUCH -> sameLevel && dist <= 64 ? new Touch(d, t) : null;
            case LURE -> {
                BlockPos spot = unknownSpot(d, t);
                yield spot == null ? null : new Lure(d, t, d.level().dimension().location().toString(), spot);
            }
            case ISOLATE -> stage.ordinal() >= Season.Stage.PERFORMING.ordinal() && !Stagecraft.alone(t) ? new Isolate(d, t) : null;
            case FORGERY -> forgery(d, t);
        };
    }

    private boolean travelled(ServerPlayer p, double blocks) {
        long now = director.ticks();
        for (Director.TrailPoint point : director.trail(p.getUUID())) {
            if (now - point.tick() > 600) break;
            if (point.dimension().equals(p.level().dimension().location().toString()) && point.pos().distanceTo(p.position()) >= blocks) {
                return true;
            }
        }
        return false;
    }

    /** One of the darer's own spots that the target has never visited, 40-200 blocks from the target. */
    @Nullable
    private BlockPos unknownSpot(ServerPlayer d, ServerPlayer t) {
        CastMember dm = director.data().cast.get(d.getUUID());
        CastMember tm = director.data().cast.get(t.getUUID());
        if (dm == null || tm == null || d.level() != t.level()) return null;
        String dim = d.level().dimension().location().toString();
        Map<Long, int[]> mine = dm.cells.get(dim);
        if (mine == null) return null;
        Map<Long, int[]> theirs = tm.cells.getOrDefault(dim, Map.of());
        List<int[]> options = new ArrayList<>();
        for (Map.Entry<Long, int[]> e : mine.entrySet()) {
            int[] c = e.getValue();
            if (c[3] < 3 || theirs.containsKey(e.getKey())) continue;
            double far = t.position().distanceTo(new Vec3(c[0], c[1], c[2]));
            if (far >= 40 && far <= 200) options.add(c);
        }
        if (options.isEmpty()) return null;
        int[] c = options.get(random.nextInt(options.size()));
        return new BlockPos(c[0], c[1], c[2]);
    }

    @Nullable
    private Cue forgery(ServerPlayer d, ServerPlayer t) {
        ServerLevel level = (ServerLevel) d.level();
        String dim = level.dimension().location().toString();
        CastMember tm = director.data().cast.get(t.getUUID());
        if (tm == null) return null;
        // Frame anyone but the darer: often the target themselves ("you built this?"), or a third friend.
        List<CastMember> framed = new ArrayList<>();
        for (CastMember m : director.data().cast.values()) {
            if (!m.id.equals(d.getUUID()) && m.isCast() && Director.topSafeBlock(m, level) != null) framed.add(m);
        }
        if (framed.isEmpty()) return null;
        CastMember f = framed.get(random.nextInt(framed.size()));
        Block block = Director.topSafeBlock(f, level);
        Map<Long, int[]> cells = tm.cells.get(dim);
        if (cells == null || cells.isEmpty()) return null;
        int[] best = null;
        for (int[] c : cells.values()) if (best == null || c[3] > best[3]) best = c;
        if (best == null || best[3] < 3) return null;
        return new Forgery(d, t, f.name, block, dim, new BlockPos(best[0], best[1], best[2]));
    }

    // ================================================================ the clock

    void tick() {
        long now = director.ticks();
        if (!active.isEmpty()) tickActive(now);
        if (now % 20 != 0) return;
        ServerLevel overworld = director.server().overworld();
        boolean nightNow = overworld.isNight();
        long nightNo = Insomnia.night(overworld.getDayTime());
        if (nightNow && (!isNight || nightNo != night)) onNightfall(nightNo);
        if (!nightNow && isNight) onDawn();
        isNight = nightNow;
        night = nightNo;
        if (now % 100 == 0) {
            for (Iterator<UUID> it = waiting.iterator(); it.hasNext(); ) {
                UUID id = it.next();
                ServerPlayer p = director.server().getPlayerList().getPlayer(id);
                if (p == null || active.containsKey(id) || director.involved(id)) continue;
                Cue cue = write(p, null);
                if (cue != null) {
                    it.remove();
                    begin(p, cue);
                }
            }
            payDebts();
        }
        choices.values().removeIf(until -> until < now);
    }

    private void onNightfall(long nightNo) {
        UnderstudyData data = director.data();
        List<ServerPlayer> cast = new ArrayList<>();
        for (ServerPlayer p : director.server().getPlayerList().getPlayers()) {
            CastMember m = data.cast.get(p.getUUID());
            if (m != null && m.isCast() && !p.isSpectator()) cast.add(p);
        }
        director.programme().nightfall(nightNo);
        waiting.clear();
        performedTonight = 0;
        blownTonight = 0;
        Season.Stage stage = director.stage();
        if (cast.size() < 2 || stage == Season.Stage.REHEARSAL || !director.running()) return;
        List<ServerPlayer> eligible = new ArrayList<>();
        for (ServerPlayer p : cast) {
            // Everyone gets the same line, so getting a cue later gives nothing away. Opting out is invisible too.
            p.sendSystemMessage(Component.literal("Tonight's programme: watch for your cue.").withStyle(ChatFormatting.DARK_GRAY, ChatFormatting.ITALIC));
            if (!data.cuesOff.contains(p.getUUID())) eligible.add(p);
        }
        if (eligible.isEmpty()) return;
        double chance = switch (stage) {
            case PERFORMING -> 0.35;
            case DANGEROUS -> 0.5;
            default -> 0.6;
        } + 0.1 * data.season.rage;
        chance *= switch (data.intensity) {
            case SUBTLE -> 0.6;
            case STANDARD -> 1.0;
            case CREATOR -> 2.5;
        };
        if (random.nextDouble() >= Math.min(0.95, chance)) return;
        int count = eligible.size() >= 4 && random.nextFloat() < 0.3F ? 2 : 1;
        Collections.shuffle(eligible, new java.util.Random(random.nextLong()));
        // Whoever has had the fewest cues so far goes first.
        eligible.sort((a, b) -> Integer.compare(done(a.getUUID()), done(b.getUUID())));
        for (int i = 0; i < count && i < eligible.size(); i++) waiting.add(eligible.get(i).getUUID());
    }

    private int done(UUID id) {
        int[] s = director.data().cueStats.get(id);
        return s == null ? 0 : s[0] + s[1];
    }

    private void onDawn() {
        waiting.clear();
        if (performedTonight + blownTonight == 0) return;
        Component msg = Component.literal("Last night: " + performedTonight + " cue" + (performedTonight == 1 ? "" : "s")
                + " performed, " + blownTonight + " blown.").withStyle(ChatFormatting.DARK_GRAY, ChatFormatting.ITALIC);
        for (ServerPlayer p : director.server().getPlayerList().getPlayers()) p.sendSystemMessage(msg);
    }

    private void begin(ServerPlayer darer, Cue cue) {
        active.put(darer.getUUID(), cue);
        lastKind.put(darer.getUUID(), cue.kind);
        Stagecraft.soundFor(darer, SoundEvents.BOOK_PAGE_TURN, SoundSource.MASTER, darer.position(), 1.0F, 0.8F);
        Books.open(darer, card(cue));
        darer.sendSystemMessage(Component.literal("Your cue: " + cue.task() + " ").withStyle(ChatFormatting.GOLD)
                .append(Component.literal("[read again]").withStyle(s -> s.withColor(ChatFormatting.GRAY)
                        .withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/understudy card")))));
        director.programme().log(darer.getGameProfile().getName() + " got a cue: " + cue.task());
    }

    private void tickActive(long now) {
        for (Iterator<Map.Entry<UUID, Cue>> it = active.entrySet().iterator(); it.hasNext(); ) {
            Cue cue = it.next().getValue();
            ServerPlayer darer = director.server().getPlayerList().getPlayer(cue.darerId);
            ServerPlayer target = director.server().getPlayerList().getPlayer(cue.targetId);
            Outcome out;
            if (darer == null || target == null || target.isSpectator()) {
                out = Outcome.CANCELLED;
            } else if (cue instanceof Touch t && t.pendingBlow != null) {
                out = cue.blow(t.pendingBlow);
            } else if (cue instanceof Forgery f && f.pendingBlow != null) {
                out = cue.blow(f.pendingBlow);
            } else if (now > cue.deadline) {
                out = cue.blow("time ran out");
            } else {
                out = cue.tick(darer, target, now);
            }
            if (out == Outcome.RUNNING) {
                if (darer != null && now % 20 == 0) {
                    String s = cue.status(now);
                    long left = Math.max(0, (cue.deadline - now) / 20);
                    darer.displayClientMessage(Component.literal("Cue: " + (s == null ? cue.task() : s) + "  ("
                            + left / 60 + ":" + String.format(Locale.ROOT, "%02d", left % 60) + ")").withStyle(ChatFormatting.GOLD), true);
                }
                continue;
            }
            it.remove();
            switch (out) {
                case DONE -> performed(cue, darer, target);
                case BLOWN -> blown(cue, darer, cue.blownBecause, true);
                default -> { }
            }
        }
    }

    // ================================================================ endings

    private void performed(Cue cue, ServerPlayer darer, ServerPlayer target) {
        performedTonight++;
        stats(cue.darerId)[0]++;
        director.data().setDirty();
        title(darer, Component.literal("Bravo.").withStyle(ChatFormatting.GOLD), Component.literal("Cue performed"));
        Stagecraft.soundFor(darer, SoundEvents.PLAYER_LEVELUP, SoundSource.MASTER, darer.position(), 0.8F, 0.7F);
        reward(darer, cue.kind.tier);
        playbill(cue, "performed their cue: " + cue.task().toLowerCase(Locale.ROOT).replace(".", ""));
        if (cue.kind == Kind.ISOLATE) {
            // The Understudy takes it from here.
            String e = director.tension().run(Scare.BEHIND_YOU, target, true);
            if (e != null) director.tension().run(Scare.STEPS, target, true);
        }
    }

    private void blown(Cue cue, @Nullable ServerPlayer darer, String why, boolean punish) {
        blownTonight++;
        stats(cue.darerId)[1]++;
        director.data().setDirty();
        if (darer != null) {
            title(darer, Component.literal("Cue blown").withStyle(ChatFormatting.DARK_RED), Component.literal(why));
            Stagecraft.soundFor(darer, SoundEvents.BELL_RESONATE, SoundSource.MASTER, darer.position(), 0.8F, 0.5F);
            if (punish) darer.sendSystemMessage(Component.literal("The Understudy takes your part. You're next.").withStyle(ChatFormatting.DARK_RED, ChatFormatting.ITALIC));
        }
        if (punish) director.tension().punish(cue.darerId);
        playbill(cue, "blew their cue (" + why + "): " + cue.task().toLowerCase(Locale.ROOT).replace(".", ""));
    }

    private int[] stats(UUID id) {
        return director.data().cueStats.computeIfAbsent(id, k -> new int[2]);
    }

    private void playbill(Cue cue, String what) {
        director.data().addPlaybill(new PlaybillEntry(System.currentTimeMillis(), "nobody",
                List.of(cue.darerName, cue.targetName), List.of(), 0, cue.darerName + " " + what), false);
    }

    /** Loot that's worth the risk, plus one of the Understudy's favours. */
    private void reward(ServerPlayer p, int tier) {
        List<ItemStack> loot = new ArrayList<>();
        switch (tier) {
            case 1 -> {
                loot.add(new ItemStack(Items.DIAMOND, 2));
                loot.add(new ItemStack(Items.ENDER_PEARL, 4));
            }
            case 2 -> {
                loot.add(new ItemStack(Items.DIAMOND, 4));
                loot.add(new ItemStack(Items.GOLDEN_APPLE, 1));
                loot.add(new ItemStack(Items.ENDER_PEARL, 4));
            }
            default -> {
                loot.add(new ItemStack(Items.DIAMOND, 6));
                loot.add(new ItemStack(Items.TOTEM_OF_UNDYING, 1));
            }
        }
        p.giveExperienceLevels(3 * tier);
        owed.computeIfAbsent(p.getUUID(), k -> new ArrayList<>()).addAll(loot);
        payDebts();
        List<String> perks = new ArrayList<>(List.of("favour", "secret"));
        for (ServerPlayer o : director.server().getPlayerList().getPlayers()) {
            if (o != p && !o.isSpectator()) {
                perks.add("choice");
                break;
            }
        }
        String perk = perks.get(random.nextInt(perks.size()));
        switch (perk) {
            case "favour" -> {
                director.tension().grantFavour(p.getUUID());
                p.sendSystemMessage(Component.literal("The Understudy's favour: its next big scare will pass you by.")
                        .withStyle(ChatFormatting.GOLD, ChatFormatting.ITALIC));
            }
            case "choice" -> offerChoice(p);
            default -> Books.open(p, secret(p));
        }
    }

    /** Rewards wait (never dropped) until there's room. */
    private void payDebts() {
        for (Iterator<Map.Entry<UUID, List<ItemStack>>> it = owed.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<UUID, List<ItemStack>> e = it.next();
            ServerPlayer p = director.server().getPlayerList().getPlayer(e.getKey());
            if (p == null) continue;
            e.getValue().removeIf(stack -> {
                p.getInventory().add(stack);
                return stack.isEmpty();
            });
            if (e.getValue().isEmpty()) it.remove();
            else p.displayClientMessage(Component.literal("Your reward is waiting for room in your inventory.").withStyle(ChatFormatting.GOLD), true);
        }
    }

    private void offerChoice(ServerPlayer p) {
        choices.put(p.getUUID(), director.ticks() + 20L * 60 * 5);
        MutableComponent line = Component.literal("Director's choice: who does it go after next? ").withStyle(ChatFormatting.GOLD);
        for (ServerPlayer o : director.server().getPlayerList().getPlayers()) {
            if (o == p || o.isSpectator()) continue;
            String name = o.getGameProfile().getName();
            line.append(Component.literal("[" + name + "] ").withStyle(s -> s.withColor(ChatFormatting.RED)
                    .withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/understudy card choose " + name))
                    .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, Component.literal("It goes after " + name + " next")))));
        }
        p.sendSystemMessage(line);
    }

    private ItemStack secret(ServerPlayer p) {
        UnderstudyData data = director.data();
        List<String> truths = new ArrayList<>();
        if (data.nextRole != null && data.cast.containsKey(data.nextRole)) {
            truths.add("The next part it plays: " + data.cast.get(data.nextRole).name + ".");
        }
        CastMember most = null;
        for (CastMember m : data.cast.values()) if (m.isCast() && (most == null || m.lines.size() > most.lines.size())) most = m;
        if (most != null && most.lines.size() > 0) truths.add("It has learned " + most.lines.size() + " lines from " + most.name + ". More than anyone.");
        for (Map.Entry<UUID, int[]> e : data.cueStats.entrySet()) {
            CastMember m = data.cast.get(e.getKey());
            if (m != null && !m.id.equals(p.getUUID()) && e.getValue()[0] + e.getValue()[1] > 0) {
                truths.add(m.name + " has had " + (e.getValue()[0] + e.getValue()[1]) + " cue(s). Did you notice?");
            }
        }
        if (truths.isEmpty()) truths.add("Not everyone who crouches at you is it.");
        String truth = truths.get(random.nextInt(truths.size()));
        ItemStack book = new ItemStack(Items.WRITTEN_BOOK);
        book.set(DataComponents.WRITTEN_BOOK_CONTENT, new WrittenBookContent(Filterable.passThrough("A secret"), "The Understudy", 0,
                List.of(Filterable.passThrough(Component.literal("A secret, for your trouble.\n\n" + truth))), true));
        return book;
    }

    private ItemStack card(Cue cue) {
        int tier = cue.kind.tier;
        String reward = switch (tier) {
            case 1 -> "2 diamonds, 4 ender pearls";
            case 2 -> "4 diamonds, a golden apple, 4 ender pearls";
            default -> "6 diamonds, a totem of undying";
        };
        long minutes = (cue.deadline - cue.start) / 20 / 60;
        List<Filterable<Component>> pages = List.of(
                Filterable.passThrough(Component.literal("YOUR CUE\n\n" + cue.task() + "\n\n" + cue.rules())),
                Filterable.passThrough(Component.literal("Tell no one.\n\nYou have " + minutes + " minutes.\n\nReward: " + reward
                        + ", and a favour from the Understudy.\n\nBlow it, and the Understudy takes your part. You'll be next.")));
        ItemStack book = new ItemStack(Items.WRITTEN_BOOK);
        book.set(DataComponents.WRITTEN_BOOK_CONTENT, new WrittenBookContent(Filterable.passThrough("Your cue"), "The Understudy", 0, pages, true));
        return book;
    }

    private static void title(ServerPlayer p, Component title, Component subtitle) {
        p.connection.send(new ClientboundSetTitlesAnimationPacket(5, 50, 15));
        p.connection.send(new ClientboundSetSubtitleTextPacket(subtitle));
        p.connection.send(new ClientboundSetTitleTextPacket(title));
    }

    /** True if {@code observer} is looking right at {@code subject}, close enough and with nothing in between. */
    static boolean seen(ServerPlayer observer, ServerPlayer subject) {
        if (observer.level() != subject.level() || observer.isSpectator() || observer.distanceTo(subject) > SIGHT) return false;
        Vec3 to = subject.getEyePosition().subtract(observer.getEyePosition());
        Vec3 toBody = subject.position().add(0, 1.0, 0).subtract(observer.getEyePosition());
        Vec3 look = observer.getViewVector(1.0F);
        boolean facing = look.dot(to.normalize()) > 0.9 || look.dot(toBody.normalize()) > 0.9;
        return facing && observer.hasLineOfSight(subject);
    }

    // ================================================================ hooks

    void onHit(ServerPlayer attacker, ServerPlayer victim) {
        Cue cue = active.get(attacker.getUUID());
        if (cue != null) cue.onHit(attacker, victim);
    }

    void onPlaced(ServerPlayer player, Block block, BlockPos pos) {
        Cue cue = active.get(player.getUUID());
        if (cue != null) cue.onPlaced(player, block, pos);
    }

    /** A Spotlight on someone mid-cue: caught in the act. @return true if it was a cue (no normal applause) */
    boolean caught(ServerPlayer accuser, ServerPlayer accused) {
        Cue cue = active.remove(accused.getUUID());
        if (cue == null) return false;
        Component t = Component.literal("CAUGHT IN THE ACT").withStyle(ChatFormatting.GOLD);
        title(accused, t, Component.literal(accuser.getGameProfile().getName() + " caught you mid-cue"));
        title(accuser, t, Component.literal(accused.getGameProfile().getName() + " was on a cue: " + cue.task()));
        Stagecraft.soundFor(accuser, SoundEvents.VILLAGER_CELEBRATE, SoundSource.MASTER, accuser.position(), 1.0F, 1.0F);
        blown(cue, accused, "caught in the act by " + accuser.getGameProfile().getName(), false);
        return true;
    }

    void onPlayerLeft(UUID id) {
        waiting.remove(id);
        active.remove(id);
        active.values().removeIf(c -> c.targetId.equals(id));
    }

    /** Stage manager's "cue end": every running cue is cancelled (nobody blown, nobody punished). */
    public void cancelAll() {
        active.clear();
        waiting.clear();
    }

    boolean busy(UUID id) {
        return active.containsKey(id);
    }

    // ================================================================ commands

    /** Stage-manager cue: write one now. */
    @Nullable
    public String dare(ServerPlayer darer, @Nullable String kindId) {
        if (active.containsKey(darer.getUUID())) return darer.getGameProfile().getName() + " already has a cue.";
        Kind kind = null;
        if (kindId != null) {
            try {
                kind = Kind.valueOf(kindId.toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException e) {
                return "Unknown cue. Use one of: " + String.join(", ", kindIds());
            }
        }
        Cue cue = write(darer, kind);
        if (cue == null) return "Nothing fits " + darer.getGameProfile().getName() + "'s moment right now"
                + (kind == null ? "." : " for " + kind.id() + ".") + " (needs another cast member online, and the right situation)";
        begin(darer, cue);
        return null;
    }

    public static List<String> kindIds() {
        return java.util.Arrays.stream(Kind.values()).map(Kind::id).toList();
    }

    /** /understudy card: read your cue again. */
    @Nullable
    public String reread(ServerPlayer p) {
        Cue cue = active.get(p.getUUID());
        if (cue == null) return "You have no cue right now.";
        Books.open(p, card(cue));
        return null;
    }

    /** /understudy card choose <name>: the Director's choice reward. */
    @Nullable
    public String choose(ServerPlayer p, String name) {
        Long until = choices.get(p.getUUID());
        if (until == null || until < director.ticks()) return "You have no choice to make.";
        ServerPlayer victim = director.server().getPlayerList().getPlayerByName(name);
        if (victim == null || victim == p) return "They're not here.";
        choices.remove(p.getUUID());
        director.tension().huntNext(victim.getUUID());
        director.programme().log(p.getGameProfile().getName() + " chose " + name + " as the Understudy's next target");
        return null;
    }

    public void setOptOut(UUID id, boolean off) {
        if (off) {
            director.data().cuesOff.add(id);
            waiting.remove(id);
        } else {
            director.data().cuesOff.remove(id);
        }
        director.data().setDirty();
    }

    @SuppressWarnings("unused")
    private static boolean overworld(Level level) {
        return level.dimension() == Level.OVERWORLD;
    }
}
