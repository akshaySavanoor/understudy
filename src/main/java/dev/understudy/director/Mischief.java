package dev.understudy.director;

import dev.understudy.data.CastMember;
import dev.understudy.data.UnderstudyData;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.chunk.LevelChunk;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * What the Stand-In gets up to besides walking around: things that start arguments.
 * Items are only ever moved, never deleted or duplicated.
 */
final class Mischief {
    private static final double CHEST_RANGE = 10;

    private Mischief() {}

    /**
     * Moves a couple of stacks from a chest near another player's build site into a chest near the played member's.
     * Later, someone finds their stuff in the friend's chest.
     * @return a Playbill note, or null if nothing was moved
     */
    @Nullable
    static String frameChests(UnderstudyData data, ServerLevel level, CastMember framed, RandomSource random) {
        String dim = level.dimension().identifier().toString();
        Container into = null;
        BlockPos intoPos = null;
        for (CastMember.BuildSite site : framed.buildSites) {
            if (!site.dimension().equals(dim)) continue;
            intoPos = findContainer(level, site.pos(), random);
            if (intoPos != null) {
                into = (Container) level.getBlockEntity(intoPos);
                break;
            }
        }
        if (into == null) return null;

        final BlockPos target = intoPos;
        List<CastMember> others = new ArrayList<>(data.cast.values());
        others.removeIf(m -> m == framed);
        java.util.Collections.shuffle(others, new java.util.Random(random.nextLong()));
        for (CastMember victim : others) {
            for (CastMember.BuildSite site : victim.buildSites) {
                if (!site.dimension().equals(dim)) continue;
                BlockPos fromPos = findContainer(level, site.pos(), CHEST_RANGE, false, random, at -> !at.closerThan(target, 16));
                if (fromPos == null) continue;
                Container from = (Container) level.getBlockEntity(fromPos);
                if (from == null) continue;
                int moved = moveStacks(from, into, 1 + random.nextInt(2), random);
                if (moved > 0) {
                    from.setChanged();
                    into.setChanged();
                    return "moved " + moved + " stack(s) from " + victim.name + "'s chest into " + framed.name + "'s";
                }
            }
        }
        return null;
    }

    @Nullable
    private static BlockPos findContainer(ServerLevel level, BlockPos around, RandomSource random) {
        return findContainer(level, around, CHEST_RANGE, false, random);
    }

    /** A chest or barrel (or only chests) within {@code range}, in chunks that are already loaded. */
    @Nullable
    static BlockPos findContainer(ServerLevel level, BlockPos around, double range, boolean chestsOnly, RandomSource random) {
        return findContainer(level, around, range, chestsOnly, random, at -> true);
    }

    /** As above, but only containers that pass {@code accept} (picked at random among those). */
    @Nullable
    static BlockPos findContainer(ServerLevel level, BlockPos around, double range, boolean chestsOnly, RandomSource random,
                                  java.util.function.Predicate<BlockPos> accept) {
        List<BlockPos> found = new ArrayList<>();
        int r = (int) Math.ceil(range);
        for (int cx = SectionPos.blockToSectionCoord(around.getX() - r); cx <= SectionPos.blockToSectionCoord(around.getX() + r); cx++) {
            for (int cz = SectionPos.blockToSectionCoord(around.getZ() - r); cz <= SectionPos.blockToSectionCoord(around.getZ() + r); cz++) {
                LevelChunk chunk = level.getChunkSource().getChunkNow(cx, cz);
                if (chunk == null) continue;
                for (BlockEntity be : chunk.getBlockEntities().values()) {
                    boolean fits = be instanceof ChestBlockEntity || (!chestsOnly && be instanceof BarrelBlockEntity);
                    if (fits && be.getBlockPos().closerThan(around, range) && accept.test(be.getBlockPos())) {
                        found.add(be.getBlockPos());
                    }
                }
            }
        }
        return found.isEmpty() ? null : found.get(random.nextInt(found.size()));
    }

    /** Moves whole stacks into empty slots. Never splits, merges, deletes or duplicates. */
    static int moveStacks(Container from, Container into, int max, RandomSource random) {
        List<Integer> full = new ArrayList<>();
        for (int i = 0; i < from.getContainerSize(); i++) if (!from.getItem(i).isEmpty()) full.add(i);
        java.util.Collections.shuffle(full, new java.util.Random(random.nextLong()));
        int moved = 0;
        for (int slot : full) {
            if (moved >= max) break;
            int empty = -1;
            for (int j = 0; j < into.getContainerSize(); j++) {
                if (into.getItem(j).isEmpty()) {
                    empty = j;
                    break;
                }
            }
            if (empty < 0) break;
            ItemStack stack = from.removeItemNoUpdate(slot);
            into.setItem(empty, stack);
            moved++;
        }
        return moved;
    }

    /** At night, leaves up to two wooden doors open around the member's build site. */
    static int openDoors(ServerLevel level, BlockPos site) {
        if (!level.isDarkOutside()) return 0;
        int opened = 0;
        for (BlockPos p : BlockPos.betweenClosed(site.offset(-10, -3, -10), site.offset(10, 4, 10))) {
            if (opened >= 2) break;
            if (!level.isLoaded(p)) continue;
            BlockState s = level.getBlockState(p);
            if (s.getBlock() instanceof DoorBlock door && door.type().canOpenByHand()
                    && s.getValue(DoorBlock.HALF) == DoubleBlockHalf.LOWER && !s.getValue(DoorBlock.OPEN)) {
                door.setOpen(null, level, s, p.immutable(), true);
                opened++;
            }
        }
        return opened;
    }
}
