package dev.understudy.dues;

import static dev.understudy.dues.DuesData.Ledger;

import dev.understudy.UnderstudyMod;
import dev.understudy.director.*;
import dev.understudy.entity.UnderstudyEntity;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.*;
import net.minecraft.server.level.*;
import net.minecraft.tags.*;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.*;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

/** One marked physical chest is the owner of the stacks. The actor wears display copies only. */
final class LostProperty {
    private final Director d;
    private final Random random = new Random();
    private final Map<UUID, UnderstudyEntity> actors = new HashMap<>();
    LostProperty(Director director) {
        d = director;
    }

    static boolean protectedAt(Director d, ServerLevel level, BlockPos at) {
        BlockPos spawn = level.getRespawnData().pos();
        return !level.getWorldBorder().isWithinBounds(at)
            || Stagecraft.protectedBuild(d.data(), level, at)
            || level.dimension() == Level.OVERWORLD
            && Math.hypot(at.getX() - spawn.getX(), at.getZ() - spawn.getZ()) <= 48;
    }

    private record HidingPlace(BlockPos pos, String description) {}
    private HidingPlace choose(ServerLevel level, BlockPos from, BlockPos old) {
        for (int i = 0; i < 160; i++) {
            double a = random.nextDouble(Math.PI * 2);
            int r = random.nextInt(152, 299);
            BlockPos column = from.offset((int) (r * Math.cos(a)), 0, (int) (r * Math.sin(a)));
            if (protectedAt(d, level, column)) continue;
            if (!level.hasChunkAt(column)) {
                if (i < 157 || old != null) continue;
                // A new hiding place may need a bounded lookup at low view distances.
                level.getChunkAt(column);
            }
            int top = level.getHeight(Heightmap.Types.MOTION_BLOCKING, column.getX(), column.getZ());
            int start = level.dimension() == Level.NETHER ? Math.min(120, from.getY() + 24) : top;
            int minimumY = level.getMinY() + 1;
            int deepest = Math.min(5, top - minimumY);
            int buried = deepest >= 3 ? top - random.nextInt(3, deepest + 1) : level.getMinY();
            for (int y = start; y >= Math.max(minimumY, start - 64); y--) {
                BlockPos p = new BlockPos(column.getX(), y, column.getZ());
                if (old != null && old.distSqr(p) < 24 * 24 || protectedAt(d, level, p))
                    continue;
                var s = level.getBlockState(p);
                var below = level.getBlockState(p.below());
                String clue = null;
                if (s.isAir() && below.is(BlockTags.LEAVES))
                    clue = "among the upper branches";
                else if (s.getFluidState().is(FluidTags.WATER) && below.isFaceSturdy(level, p.below(), Direction.UP))
                    clue = "beneath the water";
                else if (y == buried && Stagecraft.isNatural(s) && Stagecraft.isNatural(level.getBlockState(p.above()))
                    && below.isFaceSturdy(level, p.below(), Direction.UP))
                    clue = "beneath a few layers of natural ground";
                else if (s.isAir() && below.isFaceSturdy(level, p.below(), Direction.UP) && y < top - 2)
                    clue = "on a cave ledge";
                if (clue == null || level.getBlockEntity(p) != null
                    || !level.getFluidState(p.above()).isEmpty() && !s.getFluidState().is(FluidTags.WATER))
                    continue;
                boolean adjacent = false;
                for (Direction dir : Direction.values())
                    if (!level.hasChunkAt(p.relative(dir)) || level.getBlockState(p.relative(dir)).getBlock() instanceof ChestBlock)
                        adjacent = true;
                if (!adjacent) {
                    if (s.isAir() && y < top - 8 && level.canSeeSky(p.above(2)))
                        clue = "on a ravine ledge";
                    if (s.isAir()
                        && !level
                            .getEntitiesOfClass(net.minecraft.world.entity.monster.Monster.class,
                                new net.minecraft.world.phys.AABB(p).inflate(10))
                            .isEmpty())
                        clue = "near the creatures guarding the hollow";
                    return new HidingPlace(p, clue);
                }
            }
        }
        return null;
    }

    private ChestBlockEntity create(ServerLevel level, HidingPlace site, UUID id) {
        if (site == null)
            return null;
        BlockPos p = site.pos;
        var old = level.getBlockState(p);
        var state =
            Blocks.CHEST.defaultBlockState().setValue(ChestBlock.WATERLOGGED, old.getFluidState().is(FluidTags.WATER));
        if (!level.setBlock(p, state, 3))
            return null;
        if (level.getBlockEntity(p) instanceof ChestBlockEntity chest) {
            ItemStack marker = new ItemStack(Blocks.CHEST);
            marker.set(DataComponents.CUSTOM_NAME, Component.literal("Lost property · " + id));
            chest.applyComponentsFromItemStack(marker);
            return chest;
        }
        level.setBlock(p, old, 3);
        return null;
    }

    boolean take(ServerPlayer p, Ledger l, boolean wantBed, boolean costume) {
        if (!l.chestDim.isEmpty())
            return false;
        ServerLevel level = p.level();
        if (level.getGameTime() < l.searchRetryAt) return false;
        List<Integer> slots = new ArrayList<>();
        int best = -1, bestScore = -1;
        for (int i = 0; i < p.getInventory().getContainerSize(); i++) {
            ItemStack s = p.getInventory().getItem(i);
            if (s.isEmpty())
                continue;
            if (wantBed && s.is(ItemTags.BEDS)) {
                slots.add(i);
                break;
            }
            if (costume && !level.getGameRules().get(net.minecraft.world.level.gamerules.GameRules.KEEP_INVENTORY) && i >= 36 && i < 40)
                slots.add(i);
            int score = s.getRarity().ordinal() * 2000 + (s.isEnchanted() ? 1000 : 0) + (s.isDamageableItem() ? 500 : 0)
                + Math.min(s.getMaxDamage(), 400) + s.getCount();
            if (score > bestScore) {
                bestScore = score;
                best = i;
            }
        }
        BlockPos bed = null;
        if (wantBed && slots.isEmpty()) {
            var respawn = p.getRespawnConfig();
            bed = respawn == null ? null : respawn.respawnData().pos();
            if (bed == null || respawn.respawnData().dimension() != level.dimension() || !level.hasChunkAt(bed)
                || protectedAt(d, level, bed) || !level.getBlockState(bed).is(BlockTags.BEDS))
                return false;
        } else if (slots.isEmpty() && best >= 0)
            slots.add(best);
        if (slots.isEmpty() && bed == null)
            return false;
        boolean takesBed = wantBed || slots.stream().anyMatch(i -> p.getInventory().getItem(i).is(ItemTags.BEDS));
        if (takesBed && !d.bedScareAvailable())
            return false;
        BlockPos from = p.blockPosition();
        HidingPlace place = choose(level, from, null);
        ChestBlockEntity chest = create(level, place, p.getUUID());
        if (chest == null) {
            l.searchRetryAt = level.getGameTime() + 40;
            return false;
        }
        // Written to disk before anything moves, so a crash can't lose it (see Safekeeping).
        List<ItemStack> moving = new ArrayList<>();
        for (int i : slots) moving.add(p.getInventory().getItem(i).copy());
        if (bed != null) moving.add(new ItemStack(level.getBlockState(bed).getBlock()));
        Safekeeping.before(d, p.getUUID(), "lost-property", level, place.pos.asLong(),
            dev.understudy.data.Custody.NO_POS, moving);
        for (int i = 0; i < slots.size(); i++) chest.setItem(i, p.getInventory().removeItemNoUpdate(slots.get(i)));
        if (bed != null) {
            var state = level.getBlockState(bed);
            chest.setItem(0, new ItemStack(state.getBlock()));
            // Keep a usable respawn next to the missing bed, including across a restart.
            BlockPos safe =
                BedBlock.findStandUpPosition(p.getType(), level, bed, state.getValue(BedBlock.FACING), p.getYRot())
                    .map(BlockPos::containing)
                    .orElse(p.blockPosition());
            p.setRespawnPosition(new ServerPlayer.RespawnConfig(
                net.minecraft.world.level.storage.LevelData.RespawnData.of(level.dimension(), safe, p.getYRot(), 0F), true), false);
            level.removeBlock(bed, false);
        }
        chest.setChanged();
        p.getInventory().setChanged();
        l.origin = from.asLong();
        l.chestDim = level.dimension().identifier().toString();
        l.chest = place.pos.asLong();
        l.clue = place.description;
        l.moved = d.data().dues.dawn;
        if (takesBed)
            d.markBedScare();
        l.clueDue = costume;
        l.bed = takesBed;
        l.contents = contents(level, chest);
        l.costume = costume;
        l.healthLeft = 12;
        l.exactClue = DebtRules.stage(l.debt) <= 2;
        d.data().setDirty();
        p.sendSystemMessage(Component.literal("Lost property took " + chest.getItem(0).getHoverName().getString()
            + (takesBed ? ". Your friends can sleep without you." : ". Your property is in a chest.")));
        clue(p, l);
        level.updateSleepingPlayerList();
        return true;
    }

    private ServerLevel world(Ledger l) {
        return d.server().getLevel(ResourceKey.create(Registries.DIMENSION, Identifier.parse(l.chestDim)));
    }
    private static String contents(ServerLevel level, ChestBlockEntity chest) {
        try {
            var hash = java.security.MessageDigest.getInstance("SHA-256");
            for (int slot = 0; slot < chest.getContainerSize(); slot++) {
                var stack = chest.getItem(slot);
                if (stack.isEmpty())
                    continue;
                hash.update((byte) slot);
                hash.update(
                    dev.understudy.Mc.save(stack, level.registryAccess()).toString().getBytes(java.nio.charset.StandardCharsets.UTF_8));
            }
            return HexFormat.of().formatHex(hash.digest());
        } catch (java.security.NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }
    private ChestBlockEntity marked(ServerLevel level, BlockPos pos, UUID id) {
        if (level.getBlockEntity(pos) instanceof ChestBlockEntity chest && chest.getCustomName() != null
            && chest.getCustomName().getString().equals("Lost property · " + id))
            return chest;
        return null;
    }
    String hint(ServerPlayer p, Ledger l) {
        BlockPos at = BlockPos.of(l.chest), from = BlockPos.of(l.origin);
        String dim = l.chestDim.replace("minecraft:", "");
        if (l.exactClue)
            return "In the " + dim + " at " + DuesContext.coords(at) + ", " + l.clue + ".";
        String reference = "where the item was taken (" + DuesContext.coords(from) + ")";
        if (DebtRules.stage(l.debt) >= 4) {
            var member = d.data().cast.get(p.getUUID());
            var known = member == null ? null : member.cells.get(l.chestDim);
            if (known != null && !known.isEmpty()) {
                int[] cell = Collections.max(known.values(), Comparator.comparingInt(c -> c[3]));
                from = new BlockPos(cell[0], cell[1], cell[2]);
                reference = "your well-worn path at " + DuesContext.coords(from);
            }
        }
        int dx = at.getX() - from.getX(), dz = at.getZ() - from.getZ();
        String compass = (Math.abs(dz) > Math.abs(dx) * 0.4 ? dz > 0 ? "south" : "north" : "")
            + (Math.abs(dx) > Math.abs(dz) * 0.4 ? dx > 0 ? "east" : "west" : "");
        if (DebtRules.stage(l.debt) >= 4)
            return "Where your footsteps remember " + reference + ", turn " + compass + ". What sleeps " + l.clue
                + " about " + 10 * Math.round(Math.hypot(dx, dz) / 10) + " paces away? Seek it in the " + dim + ".";
        return "From " + reference + ", count about " + 10 * Math.round(Math.hypot(dx, dz) / 10) + " blocks " + compass
            + " in the " + dim + ". Look " + l.clue + ".";
    }
    void clue(ServerPlayer p, Ledger l) {
        Books.give(p, Dues.book("Lost property", hint(p, l)));
    }

    void check(ServerPlayer p, Ledger l, boolean canMove) {
        if (l.chestDim.isEmpty())
            return;
        BlockPos pos = BlockPos.of(l.chest);
        ServerLevel level = world(l);
        if (level == null || !level.hasChunkAt(pos))
            return;
        ChestBlockEntity chest = marked(level, pos, p.getUUID());
        if (chest == null || chest.isEmpty()) {
            clear(p, l);
            p.sendSystemMessage(Component.literal("Your lost-property chest is empty or has been removed."));
        } else if ((canMove || l.moveRetryAt <= level.getGameTime()) && d.data().dues.dawn - l.moved >= 2) {
            l.moveRetryAt = level.getGameTime() + 1200;
            if (!protectedAt(d, level, pos) && l.contents.equals(contents(level, chest))
                    && move(p.getUUID(), l, level, pos, chest)) {
                p.sendSystemMessage(Component.literal("Your lost property moved. A new clue arrived."));
                clue(p, l);
            }
        }
    }
    void relocateOffline(UUID owner, Ledger l) {
        if (d.data().dues.dawn - l.moved < 2)
            return;
        ServerLevel level = world(l);
        BlockPos pos = BlockPos.of(l.chest);
        if (level == null || !level.hasChunkAt(pos) || protectedAt(d, level, pos))
            return;
        var chest = marked(level, pos, owner);
        if (chest != null && !chest.isEmpty() && l.contents.equals(contents(level, chest))
            && move(owner, l, level, pos, chest))
            l.clueDue = true;
    }
    private boolean move(UUID owner, Ledger l, ServerLevel level, BlockPos pos, ChestBlockEntity chest) {
        HidingPlace site = choose(level, BlockPos.of(l.origin), pos);
        ChestBlockEntity next = create(level, site, owner);
        if (next == null)
            return false;
        List<ItemStack> moving = new ArrayList<>();
        for (int i = 0; i < chest.getContainerSize(); i++) moving.add(chest.getItem(i).copy());
        Safekeeping.before(d, owner, "relocation", level, site.pos.asLong(), pos.asLong(), moving);
        for (int i = 0; i < chest.getContainerSize(); i++) next.setItem(i, chest.removeItemNoUpdate(i));
        chest.setChanged();
        next.setChanged();
        // Restore water when moving an underwater chest.
        level.setBlockAndUpdate(pos, chest.getBlockState().getFluidState().createLegacyBlock());
        l.chest = site.pos.asLong();
        l.clue = site.description;
        l.moved = d.data().dues.dawn;
        d.data().setDirty();
        return true;
    }
    void clear(ServerPlayer p, Ledger l) {
        dismiss(p.getUUID());
        l.chestDim = "";
        l.bed = false;
        l.costume = false;
        p.level().updateSleepingPlayerList();
        d.data().setDirty();
    }
    void dismiss(UUID id) {
        var actor = actors.remove(id);
        if (actor != null)
            actor.discard();
    }
    boolean showActor(ServerPlayer p, Ledger l) {
        if (!l.costume || l.chestDim.isEmpty() || actors.containsKey(p.getUUID()))
            return false;
        ServerLevel level = world(l);
        if (level != p.level() || !level.hasChunkAt(BlockPos.of(l.chest)))
            return false;
        var chest = marked(level, BlockPos.of(l.chest), p.getUUID());
        if (chest == null || chest.isEmpty())
            return false;
        var actor = UnderstudyMod.UNDERSTUDY.create(level, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
        if (actor == null)
            return false;
        var member = d.data().cast.get(p.getUUID());
        if (member != null && member.isCast())
            actor.setCast(p.getUUID(), p.getGameProfile().name());
        else
            actor.revealTrueForm();
        BlockPos start =
            level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, p.blockPosition().offset(8, 0, 8));
        actor.snapTo(start.getX() + 0.5, start.getY(), start.getZ() + 0.5, 0, 0);
        for (int i = 0; i < chest.getContainerSize(); i++) {
            ItemStack item = chest.getItem(i);
            if (!item.isEmpty()) {
                EquipmentSlot slot = actor.getEquipmentSlotForItem(item);
                actor.setItemSlot(slot, item.copy());
                actor.setDropChance(slot, 0);
            }
        }
        if (!level.addFreshEntity(actor))
            return false;
        actors.put(p.getUUID(), actor);
        p.sendSystemMessage(Component.literal("It wears your property. Spotlight it or bring it down to reclaim it."));
        return true;
    }
    void walk(ServerPlayer p) {
        var actor = actors.get(p.getUUID());
        if (actor == null)
            return;
        if (!actor.isAlive() || !p.level().isDarkOutside() || d.unmaskingActive()) {
            dismiss(p.getUUID());
            return;
        }
        if (!actor.getNavigation().isDone())
            return;
        var member = d.data().cast.get(p.getUUID());
        var cells = member == null ? null : member.cells.get(p.level().dimension().identifier().toString());
        if (cells == null || cells.isEmpty()) {
            actor.getNavigation().moveTo(p, 0.75);
            return;
        }
        List<int[]> near =
            cells.values().stream().filter(c -> actor.distanceToSqr(c[0], c[1], c[2]) < 64 * 64).toList();
        if (!near.isEmpty()) {
            int[] point = near.get(random.nextInt(near.size()));
            actor.getNavigation().moveTo(point[0] + 0.5, point[1], point[2] + 0.5, 0.8);
        }
    }
    boolean hit(UnderstudyEntity body, float damage, boolean light) {
        for (var entry : List.copyOf(actors.entrySet()))
            if (entry.getValue() == body) {
                var p = d.server().getPlayerList().getPlayer(entry.getKey());
                if (p == null) {
                    dismiss(entry.getKey());
                    return true;
                }
                Ledger l = d.data().dues.of(p.getUUID());
                l.healthLeft -= Math.max(1, (int) damage);
                d.data().setDirty();
                if (light || l.healthLeft <= 0) {
                    ServerLevel level = world(l);
                BlockPos pos = BlockPos.of(l.chest);
                var chest = level != null && level.hasChunkAt(pos) ? marked(level, pos, p.getUUID()) : null;
                    if (chest != null && l.contents.equals(contents(world(l), chest))) {
                        List<ItemStack> moving = new ArrayList<>();
                        for (int i = 0; i < chest.getContainerSize(); i++) moving.add(chest.getItem(i).copy());
                        Safekeeping.before(d, p.getUUID(), "return", level, dev.understudy.data.Custody.NO_POS,
                            pos.asLong(), moving);
                    }
                    if (chest != null && l.contents.equals(contents(world(l), chest)))
                        for (int i = 0; i < chest.getContainerSize(); i++) {
                            ItemStack stack = chest.getItem(i);
                            if (!stack.isEmpty())
                                p.getInventory().add(stack);
                        }
                    if (chest != null)
                        chest.setChanged();
                    dismiss(p.getUUID());
                    l.costume = false;
                    l.exactClue = true;
                    p.sendSystemMessage(
                        Component.literal("The costume falls away. Anything you couldn't carry stays in the chest."));
                    clue(p, l);
                    check(p, l, false);
                }
                return true;
            }
        return false;
    }
}
