package dev.understudy.director;

import dev.understudy.data.CastMember;
import dev.understudy.data.PlaybillEntry;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.protocol.game.ClientboundBlockEventPacket;
import net.minecraft.network.protocol.game.ClientboundBlockUpdatePacket;
import net.minecraft.network.protocol.game.ClientboundHurtAnimationPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.Filterable;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.WrittenBookContent;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * The small wrong things that build tension. Each one happens to one player only: nobody next to them hears the
 * knock, sees the chest open or gets the message. Nothing here can hurt anyone.
 */
final class Nightmares {
    private final Director director;
    private final RandomSource random = RandomSource.create();

    Nightmares(Director director) {
        this.director = director;
    }

    // ---------------------------------------------------------------- sounds

    /** Four footsteps walking up behind them. When they turn around, nothing. */
    @Nullable
    String steps(ServerPlayer p) {
        if (!p.onGround()) return "not on the ground";
        ServerLevel level = (ServerLevel) p.level();
        Vec3 back = Stagecraft.flatLook(p).scale(-1);
        UUID id = p.getUUID();
        Vec3 start = p.position();
        for (int i = 0; i < 4; i++) {
            Vec3 at = start.add(back.scale(6.0 - i * 1.2));
            director.schedule(i * 9, () -> {
                ServerPlayer t = director.server().getPlayerList().getPlayer(id);
                if (t != null && t.level() == level) {
                    Stagecraft.soundFor(t, Stagecraft.stepSound(level, at), SoundSource.PLAYERS, at, 0.5F, 0.9F);
                }
            });
        }
        Stagecraft.stopMusic(p);
        return null;
    }

    /** Something hisses right behind them. There's no creeper. */
    @Nullable
    String hiss(ServerPlayer p) {
        Vec3 at = p.position().add(Stagecraft.flatLook(p).scale(-1.3));
        Stagecraft.soundFor(p, SoundEvents.CREEPER_PRIMED, SoundSource.HOSTILE, at, 1.0F, 0.5F);
        return null;
    }

    /** They flinch as if hit. Nothing is there, and they didn't lose any health. */
    @Nullable
    String touch(ServerPlayer p) {
        p.connection.send(new ClientboundHurtAnimationPacket(p.getId(), 180F));
        Stagecraft.soundFor(p, SoundEvents.PLAYER_HURT, SoundSource.PLAYERS, p.position(), 0.8F, 1.0F);
        return null;
    }

    /** Three slow knocks on the door of the base, from outside. Sometimes the door then swings open, on their screen only. */
    @Nullable
    String knock(ServerPlayer p) {
        ServerLevel level = (ServerLevel) p.level();
        BlockPos door = nearestDoor(level, p.blockPosition(), 12);
        if (door == null) return "no wooden door within 12 blocks";
        Vec3 at = Vec3.atCenterOf(door);
        UUID id = p.getUUID();
        int[] when = {0, 8, 16};
        for (int t : when) {
            director.schedule(t, () -> {
                ServerPlayer v = director.server().getPlayerList().getPlayer(id);
                if (v != null && v.level() == level) Stagecraft.soundFor(v, SoundEvents.WOOD_HIT, SoundSource.BLOCKS, at, 1.0F, 0.7F);
            });
        }
        Stagecraft.stopMusic(p);
        boolean opens = random.nextFloat() < 0.4F;
        if (opens) {
            BlockState lower = level.getBlockState(door);
            director.schedule(70, () -> {
                ServerPlayer v = director.server().getPlayerList().getPlayer(id);
                if (v == null || v.level() != level || !(level.getBlockState(door).getBlock() instanceof DoorBlock)) return;
                v.connection.send(new ClientboundBlockUpdatePacket(door, lower.setValue(DoorBlock.OPEN, true)));
                v.connection.send(new ClientboundBlockUpdatePacket(door.above(),
                        level.getBlockState(door.above()).setValue(DoorBlock.OPEN, true)));
                Stagecraft.soundFor(v, SoundEvents.WOODEN_DOOR_OPEN, SoundSource.BLOCKS, at, 1.0F, 0.8F);
            });
            director.schedule(70 + 100, () -> {
                ServerPlayer v = director.server().getPlayerList().getPlayer(id);
                if (v == null || v.level() != level) return;
                v.connection.send(new ClientboundBlockUpdatePacket(level, door));
                v.connection.send(new ClientboundBlockUpdatePacket(level, door.above()));
            });
            note(p, null, "someone knocked, and the door opened (only for them)");
        }
        return null;
    }

    @Nullable
    private static BlockPos nearestDoor(ServerLevel level, BlockPos center, int r) {
        BlockPos best = null;
        double bestDist = Double.MAX_VALUE;
        for (BlockPos p : BlockPos.betweenClosed(center.offset(-r, -3, -r), center.offset(r, 3, r))) {
            BlockState s = level.getBlockState(p);
            if (s.getBlock() instanceof DoorBlock door && door.type().canOpenByHand()
                    && s.getValue(DoorBlock.HALF) == DoubleBlockHalf.LOWER && !s.getValue(DoorBlock.OPEN)) {
                double d = p.distSqr(center);
                if (d < bestDist) {
                    bestDist = d;
                    best = p.immutable();
                }
            }
        }
        return best;
    }

    static boolean hasDoor(ServerLevel level, BlockPos center) {
        return nearestDoor(level, center, 12) != null;
    }

    /** A chest in the base opens and closes by itself, on their screen only. */
    @Nullable
    String chest(ServerPlayer p) {
        ServerLevel level = (ServerLevel) p.level();
        BlockPos pos = Mischief.findContainer(level, p.blockPosition(), 14, true, random);
        if (pos == null) return "no chest within 14 blocks";
        if (pos.closerThan(p.blockPosition(), 3)) return "too close to the chest";
        BlockState state = level.getBlockState(pos);
        if (!(state.getBlock() instanceof ChestBlock)) return "not a chest";
        List<BlockPos> halves = new ArrayList<>(List.of(pos));
        if (state.getValue(ChestBlock.TYPE) != ChestType.SINGLE) halves.add(pos.relative(ChestBlock.getConnectedDirection(state)));
        Block block = state.getBlock();
        UUID id = p.getUUID();
        Vec3 at = Vec3.atCenterOf(pos);
        for (BlockPos h : halves) p.connection.send(new ClientboundBlockEventPacket(h, block, 1, 1));
        Stagecraft.soundFor(p, SoundEvents.CHEST_OPEN, SoundSource.BLOCKS, at, 0.5F, 0.9F);
        director.schedule(30 + random.nextInt(30), () -> {
            ServerPlayer v = director.server().getPlayerList().getPlayer(id);
            if (v == null || v.level() != level) return;
            for (BlockPos h : halves) v.connection.send(new ClientboundBlockEventPacket(h, block, 1, 0));
            Stagecraft.soundFor(v, SoundEvents.CHEST_CLOSE, SoundSource.BLOCKS, at, 0.5F, 0.9F);
        });
        return null;
    }

    /** One or two torches in front of them stutter out and come back. Only on their screen. */
    @Nullable
    String torch(ServerPlayer p) {
        ServerLevel level = (ServerLevel) p.level();
        Vec3 look = p.getViewVector(1.0F);
        List<BlockPos> inView = Stagecraft.lightsNear(level, p.blockPosition(), 10).stream()
                .filter(l -> look.dot(Vec3.atCenterOf(l).subtract(p.getEyePosition()).normalize()) > 0.3)
                .toList();
        if (inView.isEmpty()) return "no torch in front of them";
        List<BlockPos> chosen = new ArrayList<>(inView);
        java.util.Collections.shuffle(chosen, new java.util.Random(random.nextLong()));
        List<BlockPos> lights = chosen.subList(0, Math.min(2, chosen.size()));
        UUID id = p.getUUID();
        int[][] pattern = {{0, 0}, {6, 1}, {10, 0}, {40, 1}};   // off, on, off ... on
        for (int[] step : pattern) {
            director.schedule(step[0], () -> {
                ServerPlayer v = director.server().getPlayerList().getPlayer(id);
                if (v == null || v.level() != level) return;
                for (BlockPos l : lights) {
                    if (step[1] == 1) v.connection.send(new ClientboundBlockUpdatePacket(level, l));
                    else v.connection.send(new ClientboundBlockUpdatePacket(l, Blocks.AIR.defaultBlockState()));
                }
                if (step[1] == 0) Stagecraft.soundFor(v, SoundEvents.FIRE_EXTINGUISH, SoundSource.BLOCKS, Vec3.atCenterOf(lights.get(0)), 0.15F, 1.8F);
            });
        }
        return null;
    }

    // ---------------------------------------------------------------- messages

    /** "Sam left the game", only for this player, while Sam never left. A while later, Sam "joins" again. */
    @Nullable
    String leftGame(ServerPlayer p, CastMember member) {
        p.sendSystemMessage(Component.translatable("multiplayer.player.left",
                FakePresence.playerName(member.id, member.name)).withStyle(ChatFormatting.YELLOW));
        UUID id = p.getUUID();
        director.schedule(200 + random.nextInt(300), () -> {
            ServerPlayer v = director.server().getPlayerList().getPlayer(id);
            if (v != null && director.server().getPlayerList().getPlayer(member.id) != null) {
                v.sendSystemMessage(Component.translatable("multiplayer.player.joined",
                        FakePresence.playerName(member.id, member.name)).withStyle(ChatFormatting.YELLOW));
            }
        });
        note(p, member.name, "saw \"" + member.name + " left the game\". " + member.name + " never left");
        return null;
    }

    private static final String[] DEATHS = {
            "death.attack.fall", "death.fell.accident.generic", "death.attack.inWall", "death.attack.drown", "death.attack.generic"};

    /** A friend who is far away "dies", in this player's chat only. Sometimes, by this player's hand. */
    @Nullable
    String fakeDeath(ServerPlayer p, CastMember member) {
        MutableComponent name = FakePresence.playerName(member.id, member.name);
        Component msg;
        boolean byYou = director.data().season.rage > 0 ? random.nextFloat() < 0.5F : random.nextFloat() < 0.2F;
        if (byYou) {
            msg = Component.translatable("death.attack.player", name,
                    FakePresence.playerName(p.getUUID(), p.getGameProfile().getName()));
        } else {
            msg = Component.translatable(DEATHS[random.nextInt(DEATHS.length)], name);
        }
        p.sendSystemMessage(msg);
        note(p, member.name, "was told " + member.name + " died" + (byYou ? ", killed by them" : "") + ". " + member.name + " was fine");
        return null;
    }

    /** Two items on their hotbar swap places. Did they scroll? */
    @Nullable
    String fumble(ServerPlayer p) {
        Inventory inv = p.getInventory();
        int held = inv.selected;
        if (inv.getItem(held).isEmpty()) return "nothing in hand";
        List<Integer> others = new ArrayList<>();
        for (int i = 0; i < Inventory.getSelectionSize(); i++) if (i != held) others.add(i);
        int other = others.get(random.nextInt(others.size()));
        ItemStack a = inv.getItem(held);
        inv.setItem(held, inv.getItem(other));
        inv.setItem(other, a);
        note(p, null, "their hotbar was rearranged");
        return null;
    }

    /**
     * Their "rehearsal notes": a book that quietly appears in their inventory, listing their own chat lines, the
     * places they stand most and the blocks they build with. Only ever about themselves. Once per round.
     */
    @Nullable
    String notes(ServerPlayer p, CastMember me) {
        List<Filterable<Component>> pages = new ArrayList<>();
        pages.add(page(Component.literal("Rehearsal notes\n\nRole: " + me.name + "\n\nI've been practising you.")));
        int filled = 0;
        if (me.chatConsent && !me.lines.isEmpty()) {
            List<String> pool = new ArrayList<>(me.lines.stream().filter(l -> l.length() <= 40).distinct().toList());
            java.util.Collections.shuffle(pool, new java.util.Random(random.nextLong()));
            if (!pool.isEmpty()) {
                StringBuilder b = new StringBuilder("Your lines:\n");
                for (String l : pool.subList(0, Math.min(5, pool.size()))) b.append("\n\"").append(l).append('"');
                pages.add(page(Component.literal(b.toString())));
                filled++;
            }
        }
        Map<Long, int[]> cells = me.cells.get(p.level().dimension().location().toString());
        if (cells != null && cells.size() >= 3) {
            StringBuilder b = new StringBuilder("Your marks:\n");
            cells.values().stream().sorted(Comparator.comparingInt((int[] c) -> c[3]).reversed()).limit(3)
                    .forEach(c -> b.append('\n').append(c[0]).append(", ").append(c[1]).append(", ").append(c[2]));
            b.append("\n\nYou stand there a lot.");
            pages.add(page(Component.literal(b.toString())));
            filled++;
        }
        if (me.palette.size() >= 2) {
            MutableComponent b = Component.literal("Your props:\n");
            me.palette.entrySet().stream().sorted(Map.Entry.<String, Integer>comparingByValue().reversed()).limit(3)
                    .forEach(e -> b.append("\n").append(Component.translatable(
                            BuiltInRegistries.BLOCK.get(ResourceLocation.parse(e.getKey())).getDescriptionId())));
            pages.add(page(b));
            filled++;
        }
        if (filled < 2) return "it hasn't learned enough about " + me.name + " yet";
        pages.add(page(Component.literal("Almost word-perfect.\n\nSoon nobody will be able to tell us apart.")));
        ItemStack book = new ItemStack(Items.WRITTEN_BOOK);
        book.set(DataComponents.WRITTEN_BOOK_CONTENT,
                new WrittenBookContent(Filterable.passThrough("Rehearsal notes"), "The Understudy", 0, pages, true));
        if (!p.getInventory().add(book)) p.drop(book, false);
        Stagecraft.soundFor(p, SoundEvents.BOOK_PAGE_TURN, SoundSource.PLAYERS, p.position(), 0.3F, 0.8F);
        me.notesRound = director.data().season.round;
        director.data().setDirty();
        note(p, null, "found their own rehearsal notes in their inventory");
        return null;
    }

    private static Filterable<Component> page(Component c) {
        return Filterable.passThrough(c);
    }

    private void note(ServerPlayer p, @Nullable String castName, String what) {
        String name = p.getGameProfile().getName();
        director.data().addPlaybill(new PlaybillEntry(System.currentTimeMillis(), castName == null ? "nobody" : castName,
                List.of(name), List.of(), 0, "only " + name + ": " + what), false);
    }
}
