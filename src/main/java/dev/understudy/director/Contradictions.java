package dev.understudy.director;

import dev.understudy.UnderstudyMod;
import dev.understudy.data.CastMember;
import dev.understudy.data.PlaybillEntry;
import dev.understudy.entity.UnderstudyEntity;
import net.minecraft.advancements.AdvancementHolder;
import net.minecraft.advancements.DisplayInfo;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.ComponentUtils;
import net.minecraft.server.network.Filterable;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.LodestoneTracker;
import net.minecraft.world.item.component.WrittenBookContent;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.StandingSignBlock;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.block.entity.SignText;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Scares built to survive a Discord call. Each one leaves a player with something the real friend will truthfully
 * deny: "Sam, you were waving at me from the hill." "I'm standing next to you." Both are right.
 */
final class Contradictions {
    /** Advancements that are easy to disprove ("I'm not in the Nether!"). */
    private static final String[] LIES = {
            "story/enter_the_nether", "nether/find_fortress", "story/enter_the_end", "story/mine_diamond",
            "nether/obtain_blaze_rod", "story/follow_ender_eye", "adventure/sleep_in_bed", "husbandry/tame_an_animal",
    };
    private static final int SPLIT_TICKS = 20 * 12;
    private static final int CORPSE_TICKS = 20 * 60;

    private enum Act { WAVE, CORPSE, BOW, DANCE }

    private static final class Figure {
        final UUID viewerId;
        final ServerLevel level;
        final UnderstudyEntity body;
        final Act act;
        final long until;
        boolean seen;
        long seenTicks;
        /** DANCE: whose back it dances behind (the viewer is the friend watching). */
        @Nullable UUID subjectId;

        Figure(UUID viewerId, ServerLevel level, UnderstudyEntity body, Act act, long until) {
            this.viewerId = viewerId;
            this.level = level;
            this.body = body;
            this.act = act;
            this.until = until;
        }
    }

    /** A compass that points somewhere; when its holder gets there, a forged sign is waiting. */
    private record Errand(UUID viewerId, UUID memberId, String dimension, int x, int z) {}

    private final Director director;
    private final RandomSource random = RandomSource.create();
    private final List<Figure> figures = new ArrayList<>();
    private final List<Errand> errands = new ArrayList<>();

    Contradictions(Director director) {
        this.director = director;
    }

    boolean involves(UUID id) {
        for (Figure f : figures) if (f.viewerId.equals(id)) return true;
        return false;
    }

    // ---------------------------------------------------------------- SPLIT: two of them, one sees it

    /**
     * The viewer and a friend stand together. The viewer sees that same friend (or another one who's far away)
     * waving from 20-40 blocks off. The friend beside them sees nothing.
     */
    @Nullable
    String split(ServerPlayer viewer) {
        CastMember member = companion(viewer);
        if (member == null) return "Nobody in the cast is standing with " + viewer.getGameProfile().getName() + ".";
        ServerLevel level = (ServerLevel) viewer.level();
        BlockPos spot = spotInView(viewer, level, 20, 40);
        if (spot == null) return "No open ground in front of " + viewer.getGameProfile().getName() + ".";
        UnderstudyEntity body = body(viewer, level, member, spot);
        if (body == null) return "Could not create the body.";
        figures.add(new Figure(viewer.getUUID(), level, body, Act.WAVE, director.ticks() + SPLIT_TICKS));
        note(viewer, member.name, member.name + " waved at them from " + (int) Math.sqrt(spot.distSqr(viewer.blockPosition()))
                + " blocks away. The real " + member.name + " was right there with them, and saw nothing");
        return null;
    }

    @Nullable
    private CastMember companion(ServerPlayer viewer) {
        for (ServerPlayer o : ((ServerLevel) viewer.level()).players()) {
            if (o == viewer || o.isSpectator() || o.distanceTo(viewer) > 12) continue;
            CastMember m = director.data().cast.get(o.getUUID());
            if (m != null && m.isCast()) return m;
        }
        return null;
    }

    // ---------------------------------------------------------------- DEATH LIE: a message and a body

    /** Only the viewer reads that the friend died, and the body is lying over there. The friend is fine. */
    @Nullable
    String deathLie(ServerPlayer viewer, CastMember member, Component message) {
        ServerLevel level = (ServerLevel) viewer.level();
        BlockPos spot = spotInView(viewer, level, 12, 28);
        viewer.sendSystemMessage(message);
        if (spot == null) return null;   // the message alone still works
        UnderstudyEntity body = body(viewer, level, member, spot);
        if (body == null) return null;
        body.setPose(Pose.SLEEPING);
        body.setYRot(random.nextFloat() * 360F);
        figures.add(new Figure(viewer.getUUID(), level, body, Act.CORPSE, director.ticks() + CORPSE_TICKS));
        Stagecraft.soundFor(viewer, SoundEvents.PLAYER_DEATH, SoundSource.PLAYERS, Vec3.atCenterOf(spot), 0.7F, 1.0F);
        return null;
    }

    // ---------------------------------------------------------------- FALSE ADVANCEMENT

    /** "Sam has made the advancement [We Need to Go Deeper]", for the viewer only, while Sam is nowhere near the Nether. */
    @Nullable
    String falseAdvancement(ServerPlayer viewer) {
        List<ServerPlayer> friends = new ArrayList<>();
        for (ServerPlayer o : director.server().getPlayerList().getPlayers()) {
            if (o == viewer || o.isSpectator()) continue;
            CastMember m = director.data().cast.get(o.getUUID());
            if (m != null && m.isCast()) friends.add(o);
        }
        if (friends.isEmpty()) return "No other cast member is online.";
        ServerPlayer friend = friends.get(random.nextInt(friends.size()));
        List<AdvancementHolder> options = new ArrayList<>();
        for (String id : LIES) {
            AdvancementHolder h = director.server().getAdvancements().get(ResourceLocation.withDefaultNamespace(id));
            if (h == null || h.value().display().isEmpty()) continue;
            if (friend.getAdvancements().getOrStartProgress(h).isDone()) continue;
            // Something they can deny on the spot: Nether/End advancements while they're in the Overworld, and so on.
            boolean nether = id.startsWith("nether/") || id.equals("story/enter_the_nether");
            boolean end = id.equals("story/enter_the_end");
            if (nether && friend.level().dimension() == net.minecraft.world.level.Level.NETHER) continue;
            if (end && friend.level().dimension() == net.minecraft.world.level.Level.END) continue;
            options.add(h);
        }
        if (options.isEmpty()) return friend.getGameProfile().getName() + " already has every advancement we'd fake.";
        AdvancementHolder h = options.get(random.nextInt(options.size()));
        DisplayInfo display = h.value().display().get();
        Component title = display.getTitle();
        MutableComponent shown = ComponentUtils.wrapInSquareBrackets(title.copy().withStyle(display.getType().getChatColor()))
                .withStyle(s -> s.withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT,
                        title.copy().withStyle(display.getType().getChatColor()).append("\n").append(display.getDescription()))));
        viewer.sendSystemMessage(Component.translatable("chat.type.advancement." + display.getType().getSerializedName(),
                FakePresence.playerName(friend.getUUID(), friend.getGameProfile().getName()), shown));
        note(viewer, friend.getGameProfile().getName(), "read that " + friend.getGameProfile().getName() + " made the advancement "
                + title.getString() + ". They hadn't");
        return null;
    }

    // ---------------------------------------------------------------- COMPASS

    /** A compass named after a friend slips into their inventory. It points somewhere nobody goes. */
    @Nullable
    String compass(ServerPlayer viewer) {
        CastMember member = friendWithLines(viewer, 3);
        if (member == null) return "No other cast member with learned lines.";
        if (viewer.getInventory().getFreeSlot() < 0) return viewer.getGameProfile().getName() + "'s inventory is full.";
        ServerLevel level = (ServerLevel) viewer.level();
        double angle = random.nextDouble() * Math.PI * 2;
        int dist = 50 + random.nextInt(50);
        int x = viewer.getBlockX() + (int) (Math.cos(angle) * dist);
        int z = viewer.getBlockZ() + (int) (Math.sin(angle) * dist);
        ItemStack compass = new ItemStack(Items.COMPASS);
        compass.set(DataComponents.LODESTONE_TRACKER, new LodestoneTracker(
                Optional.of(GlobalPos.of(level.dimension(), new BlockPos(x, viewer.getBlockY(), z))), false));
        compass.set(DataComponents.CUSTOM_NAME, Component.literal(member.name).withStyle(Style.EMPTY.withItalic(false)));
        viewer.getInventory().add(compass);
        errands.add(new Errand(viewer.getUUID(), member.id, level.dimension().location().toString(), x, z));
        Stagecraft.soundFor(viewer, SoundEvents.ITEM_PICKUP, SoundSource.PLAYERS, viewer.position(), 0.2F, 1.4F);
        note(viewer, member.name, "found a compass named \"" + member.name + "\" in their pocket, pointing " + dist + " blocks away");
        return null;
    }

    // ---------------------------------------------------------------- FORGERY: a sign or a book in their words

    /** A real sign or book in a friend's own words, where the viewer will find it. The friend never wrote it. */
    @Nullable
    String forgery(ServerPlayer viewer) {
        CastMember member = friendWithLines(viewer, 3);
        if (member == null) return "No other cast member with learned lines.";
        ServerLevel level = (ServerLevel) viewer.level();
        if (random.nextBoolean()) {
            BlockPos chest = Mischief.findContainer(level, viewer.blockPosition(), 14, true, random, at -> hasRoom(level, at));
            if (chest != null && book(level, chest, member)) {
                note(viewer, member.name, "a book signed by " + member.name + " turned up in a chest near them. "
                        + member.name + " never wrote it");
                return null;
            }
        }
        BlockPos spot = spotOutOfView(viewer, level, 4, 10);
        if (spot == null) return "No hidden spot for a sign near " + viewer.getGameProfile().getName() + ".";
        if (!sign(level, spot, member, viewer.position())) return "Could not place the sign.";
        note(viewer, member.name, "a sign in " + member.name + "'s words appeared near them. " + member.name + " never placed it");
        return null;
    }

    private boolean sign(ServerLevel level, BlockPos at, CastMember member, Vec3 faceToward) {
        List<String> words = lines(member, 2);
        if (words.isEmpty()) return false;
        double dx = faceToward.x - (at.getX() + 0.5), dz = faceToward.z - (at.getZ() + 0.5);
        int rotation = Math.floorMod(Math.round((float) (Math.toDegrees(Math.atan2(-dx, dz)) * 16 / 360)), 16);
        level.setBlock(at, Blocks.OAK_SIGN.defaultBlockState().setValue(StandingSignBlock.ROTATION, rotation), 3);
        if (!(level.getBlockEntity(at) instanceof SignBlockEntity sign)) return false;
        List<String> rows = wrap(String.join(" ", words), 15, 4);
        Component[] msgs = new Component[4];
        for (int i = 0; i < 4; i++) msgs[i] = Component.literal(i < rows.size() ? rows.get(i) : "");
        sign.setText(new SignText(msgs, msgs, net.minecraft.world.item.DyeColor.BLACK, false), true);
        sign.setWaxed(true);
        sign.setChanged();
        level.sendBlockUpdated(at, sign.getBlockState(), sign.getBlockState(), 3);
        return true;
    }

    private boolean book(ServerLevel level, BlockPos chestPos, CastMember member) {
        if (!(level.getBlockEntity(chestPos) instanceof ChestBlockEntity chest)) return false;
        List<String> words = lines(member, 3);
        if (words.isEmpty()) return false;
        List<Filterable<Component>> pages = new ArrayList<>();
        for (String w : words) pages.add(Filterable.passThrough(Component.literal(w)));
        String title = words.get(0).length() > 24 ? words.get(0).substring(0, 24) : words.get(0);
        ItemStack book = new ItemStack(Items.WRITTEN_BOOK);
        book.set(DataComponents.WRITTEN_BOOK_CONTENT, new WrittenBookContent(Filterable.passThrough(title), member.name, 0, pages, true));
        for (int i = 0; i < chest.getContainerSize(); i++) {
            if (chest.getItem(i).isEmpty()) {
                chest.setItem(i, book);
                chest.setChanged();
                return true;
            }
        }
        return false;
    }

    // ---------------------------------------------------------------- COMEDY: the laugh after the scream

    /**
     * A beat after a big scare. Either the Understudy, wearing the victim's own face, takes a bow to them from afar
     * (with applause), or it dances behind their back where only a nearby friend can see it.
     */
    @Nullable
    String comedy(UUID victimId) {
        ServerPlayer victim = director.server().getPlayerList().getPlayer(victimId);
        if (victim == null || victim.isSpectator() || !director.running()) return "They're not here.";
        if (director.involved(victimId)) return "They're in the middle of something.";
        CastMember self = director.data().cast.get(victimId);
        if (self == null || !self.isCast()) return "They're not in the cast.";
        ServerPlayer friend = null;
        for (ServerPlayer o : ((ServerLevel) victim.level()).players()) {
            if (o != victim && !o.isSpectator() && o.distanceTo(victim) <= 24 && o.hasLineOfSight(victim)
                    && !director.involved(o.getUUID())) {
                friend = o;
                break;
            }
        }
        return friend != null && random.nextBoolean() ? dance(victim, friend, self) : bow(victim, self);
    }

    @Nullable
    String bow(ServerPlayer viewer, CastMember self) {
        ServerLevel level = (ServerLevel) viewer.level();
        BlockPos spot = spotInView(viewer, level, 14, 24);
        if (spot == null) return "No open ground in front of " + viewer.getGameProfile().getName() + ".";
        UnderstudyEntity body = body(viewer, level, self, spot);
        if (body == null) return "Could not create the body.";
        figures.add(new Figure(viewer.getUUID(), level, body, Act.BOW, director.ticks() + 20 * 15));
        note(viewer, self.name, "it took a bow to them, wearing their own face");
        return null;
    }

    @Nullable
    String dance(ServerPlayer victim, ServerPlayer friend, CastMember self) {
        ServerLevel level = (ServerLevel) victim.level();
        UnderstudyEntity body = body(friend, level, self, behind(victim));
        if (body == null) return "Could not create the body.";
        Figure f = new Figure(friend.getUUID(), level, body, Act.DANCE, director.ticks() + 20 * 10);
        f.subjectId = victim.getUUID();
        figures.add(f);
        note(friend, self.name, "a second " + self.name + " danced behind " + self.name + "'s back. "
                + self.name + " never saw it");
        return null;
    }

    private static BlockPos behind(ServerPlayer p) {
        Vec3 back = p.getViewVector(1.0F).multiply(1, 0, 1).normalize().scale(-2.2);
        return BlockPos.containing(p.getX() + back.x, p.getY(), p.getZ() + back.z);
    }

    // ---------------------------------------------------------------- tick

    void tick() {
        long now = director.ticks();
        for (Iterator<Figure> it = figures.iterator(); it.hasNext(); ) {
            Figure f = it.next();
            ServerPlayer v = director.server().getPlayerList().getPlayer(f.viewerId);
            boolean over = v == null || v.level() != f.level || f.body.isRemoved() || now > f.until;
            if (!over) {
                double d = v.distanceTo(f.body);
                boolean looking = SplitCast.isLookingAt(v, f.body);
                if (looking) {
                    f.seen = true;
                    f.seenTicks++;
                }
                if (f.act == Act.BOW) {
                    f.body.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES, v.getEyePosition());
                    if (f.seen && now % 10 == 0) {
                        boolean down = f.body.getPose() != Pose.CROUCHING;
                        f.body.setPose(down ? Pose.CROUCHING : Pose.STANDING);
                        if (down) clap(v);
                    }
                    over = d < 8 || (f.seen && !looking && f.seenTicks > 50);
                } else if (f.act == Act.DANCE) {
                    ServerPlayer subject = f.subjectId == null ? null : director.server().getPlayerList().getPlayer(f.subjectId);
                    if (subject == null || subject.level() != f.level) {
                        over = true;
                    } else {
                        Vec3 back = subject.getViewVector(1.0F).multiply(1, 0, 1).normalize().scale(-2.2);
                        f.body.moveTo(subject.getX() + back.x, subject.getY(), subject.getZ() + back.z, subject.getYRot(), 0F);
                        f.body.setYHeadRot(subject.getYRot());
                        if (now % 4 == 0) f.body.setPose(f.body.getPose() == Pose.CROUCHING ? Pose.STANDING : Pose.CROUCHING);
                        over = d > 32;
                    }
                } else if (f.act == Act.WAVE) {
                    f.body.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES, v.getEyePosition());
                    if (now % 12 == 0) f.body.swing(InteractionHand.MAIN_HAND, true);
                    over = d < 10 || (f.seen && !looking && f.seenTicks > 30);
                } else {
                    over = d < 4 || (f.seen && !looking && f.seenTicks > 60);
                }
            }
            if (over) {
                if (!f.body.isRemoved()) f.body.discard();
                it.remove();
            }
        }
        if (now % 20 == 0) tickErrands();
    }

    private void tickErrands() {
        for (Iterator<Errand> it = errands.iterator(); it.hasNext(); ) {
            Errand e = it.next();
            ServerPlayer v = director.server().getPlayerList().getPlayer(e.viewerId());
            CastMember member = director.data().cast.get(e.memberId());
            if (member == null) {
                it.remove();
                continue;
            }
            if (v == null || !v.level().dimension().location().toString().equals(e.dimension())) continue;
            double dx = v.getX() - e.x(), dz = v.getZ() - e.z();
            if (dx * dx + dz * dz > 24 * 24) continue;
            ServerLevel level = (ServerLevel) v.level();
            if (!level.isLoaded(new BlockPos(e.x(), v.getBlockY(), e.z()))) continue;
            it.remove();
            BlockPos ground = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, new BlockPos(e.x(), 0, e.z()));
            BlockPos at = Director.standable(level, ground) ? ground : spotNear(level, ground, 4);
            if (at != null && sign(level, at, member, v.position())) {
                note(v, member.name, "followed " + member.name + "'s compass and found a sign waiting");
            }
        }
    }

    void onPlayerLeft(UUID id) {
        for (Iterator<Figure> it = figures.iterator(); it.hasNext(); ) {
            Figure f = it.next();
            if (f.viewerId.equals(id)) {
                if (!f.body.isRemoved()) f.body.discard();
                it.remove();
            }
        }
    }

    void end() {
        for (Figure f : figures) if (!f.body.isRemoved()) f.body.discard();
        figures.clear();
    }

    // ---------------------------------------------------------------- helpers

    @Nullable
    private UnderstudyEntity body(ServerPlayer viewer, ServerLevel level, CastMember member, BlockPos spot) {
        UnderstudyEntity body = UnderstudyMod.UNDERSTUDY.create(level);
        if (body == null) return null;
        body.setOnlyVisibleTo(viewer.getUUID());
        body.setCast(member.id, member.name);
        body.setCustomNameVisible(false);
        body.setNoAi(true);
        body.moveTo(spot.getX() + 0.5, spot.getY(), spot.getZ() + 0.5, 0F, 0F);
        body.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES, viewer.getEyePosition());
        level.addFreshEntity(body);
        return body;
    }

    /** A standable spot roughly where the viewer is looking, between min and max blocks away, in loaded chunks. */
    @Nullable
    private BlockPos spotInView(ServerPlayer viewer, ServerLevel level, int min, int max) {
        Vec3 look = viewer.getViewVector(1.0F).multiply(1, 0, 1).normalize();
        for (int attempt = 0; attempt < 40; attempt++) {
            double a = Math.atan2(look.z, look.x) + (random.nextDouble() - 0.5) * 0.9;
            int d = min + random.nextInt(max - min + 1);
            BlockPos base = BlockPos.containing(viewer.getX() + Math.cos(a) * d, viewer.getY(), viewer.getZ() + Math.sin(a) * d);
            BlockPos found = spotNear(level, base, 6);
            if (found != null && othersFar(level, found, viewer)) return found;
        }
        return null;
    }

    @Nullable
    private BlockPos spotOutOfView(ServerPlayer viewer, ServerLevel level, int min, int max) {
        Vec3 look = viewer.getViewVector(1.0F).multiply(1, 0, 1).normalize();
        for (int attempt = 0; attempt < 40; attempt++) {
            double a = random.nextDouble() * Math.PI * 2;
            Vec3 dir = new Vec3(Math.cos(a), 0, Math.sin(a));
            if (dir.dot(look) > 0.2) continue;   // behind or beside them
            int d = min + random.nextInt(max - min + 1);
            BlockPos base = BlockPos.containing(viewer.getX() + dir.x * d, viewer.getY(), viewer.getZ() + dir.z * d);
            BlockPos found = spotNear(level, base, 3);
            if (found != null && level.getBlockState(found).isAir()) return found;
        }
        return null;
    }

    @Nullable
    private static BlockPos spotNear(ServerLevel level, BlockPos base, int dy) {
        if (!level.isLoaded(base)) return null;
        for (int y = dy; y >= -dy; y--) {
            BlockPos p = base.above(y);
            if (Director.standable(level, p)) return p;
        }
        return null;
    }

    private static boolean othersFar(ServerLevel level, BlockPos pos, ServerPlayer viewer) {
        for (ServerPlayer o : level.players()) {
            if (o != viewer && o.blockPosition().closerThan(pos, 8)) return false;
        }
        return true;
    }

    @Nullable
    private CastMember friendWithLines(ServerPlayer viewer, int minLines) {
        List<CastMember> options = new ArrayList<>();
        for (CastMember m : director.data().cast.values()) {
            if (!m.id.equals(viewer.getUUID()) && m.isCast() && m.chatConsent && m.lines.size() >= minLines) options.add(m);
        }
        return options.isEmpty() ? null : options.get(random.nextInt(options.size()));
    }

    /** Their own words, verbatim: short lines read most naturally. */
    private List<String> lines(CastMember member, int count) {
        List<String> pool = new ArrayList<>();
        for (String l : member.lines) if (l.length() <= 60 && !l.startsWith("/")) pool.add(l);
        List<String> out = new ArrayList<>();
        for (int i = 0; i < count && !pool.isEmpty(); i++) out.add(pool.remove(random.nextInt(pool.size())));
        return out;
    }

    private static List<String> wrap(String text, int width, int maxRows) {
        List<String> rows = new ArrayList<>();
        StringBuilder row = new StringBuilder();
        for (String w : text.split("\\s+")) {
            if (row.length() + w.length() + (row.isEmpty() ? 0 : 1) > width) {
                if (!row.isEmpty()) rows.add(row.toString());
                row = new StringBuilder();
                if (rows.size() == maxRows) return rows;
            }
            if (!row.isEmpty()) row.append(' ');
            row.append(w.length() > width ? w.substring(0, width) : w);
        }
        if (!row.isEmpty() && rows.size() < maxRows) rows.add(row.toString());
        return rows;
    }

    private static boolean hasRoom(ServerLevel level, BlockPos pos) {
        if (!(level.getBlockEntity(pos) instanceof ChestBlockEntity c)) return false;
        for (int i = 0; i < c.getContainerSize(); i++) if (c.getItem(i).isEmpty()) return true;
        return false;
    }

    private void clap(ServerPlayer p) {
        for (int i = 0; i < 4; i++) {
            director.schedule(i * 3 + random.nextInt(2), () -> p.playNotifySound(SoundEvents.NOTE_BLOCK_HAT.value(),
                    SoundSource.HOSTILE, 0.5F, 1.5F + random.nextFloat() * 0.4F));
        }
    }

    private void note(ServerPlayer p, @Nullable String castName, String what) {
        String name = p.getGameProfile().getName();
        director.data().addPlaybill(new PlaybillEntry(System.currentTimeMillis(), castName == null ? "nobody" : castName,
                List.of(name), List.of(), 0, "only " + name + ": " + what), false);
    }
}
