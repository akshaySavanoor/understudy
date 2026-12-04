package dev.understudy.director;

import dev.understudy.data.CastMember;
import dev.understudy.data.PlaybillEntry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * Real danger, with rules that keep it fair:
 * <ul>
 *   <li>Only ever breaks or places <b>natural</b> blocks (stone, deepslate, dirt...), never near anyone's builds or spawn.</li>
 *   <li>Only targets a player who is alone, has played long enough, and hasn't been hit recently.</li>
 *   <li>At most a few dangerous traps per player per session; round 1 traps hurt but can't kill.</li>
 * </ul>
 */
public final class Traps {
    public enum Kind {
        COLLAPSE, ORE, LIGHTSOUT, SEALED;

        public String id() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    static final int MIN_DROP = 5;
    static final int MAX_SAFE_DROP = 14;
    static final int MAX_LETHAL_DROP = 40;
    private static final int BAIT_TICKS = 1800;
    private static final int FALL_PROTECTION_TICKS = 200;
    private static final int LIGHTS_RADIUS = 16;
    private static final int LIGHTS_OUT_TICKS = 1200;

    private final Director director;
    private final RandomSource random = RandomSource.create();
    private final Map<UUID, Long> lastHauntMillis = new HashMap<>();
    private final Map<UUID, Integer> dangerousThisSession = new HashMap<>();
    private final Map<UUID, Victim> victims = new HashMap<>();
    private long collapseGeneration;
    @Nullable private Bait bait;

    private record Victim(long untilTick, boolean lethal) {}

    private record Plan(List<BlockPos> toBreak, int drop) {}

    private static final class Bait {
        final UUID targetId;
        final String targetName;
        final ServerLevel level;
        final BlockPos wall;
        final BlockPos stand;
        final long expires;
        final boolean lethal;
        @Nullable final String castName;

        Bait(ServerPlayer target, ServerLevel level, BlockPos wall, BlockPos stand, long expires, boolean lethal, @Nullable String castName) {
            this.targetId = target.getUUID();
            this.targetName = target.getGameProfile().getName();
            this.level = level;
            this.wall = wall;
            this.stand = stand;
            this.expires = expires;
            this.lethal = lethal;
            this.castName = castName;
        }
    }

    Traps(Director director) {
        this.director = director;
    }

    boolean busy() {
        return bait != null;
    }

    // ---------------------------------------------------------------- eligibility

    /** Alone, played long enough, not near spawn, and not haunted recently. Forced cues skip all of that. */
    boolean canHaunt(ServerPlayer player) {
        if (!Stagecraft.vulnerable(player) || !Stagecraft.alone(player)) return false;
        CastMember member = director.data().cast.get(player.getUUID());
        if (member == null || member.playTicks < director.data().intensity.minPlayTicks) return false;
        if (Stagecraft.nearSpawn((ServerLevel) player.level(), player.blockPosition())) return false;
        Long last = lastHauntMillis.get(player.getUUID());
        return last == null || System.currentTimeMillis() - last >= director.data().intensity.trapCooldownMillis;
    }

    boolean dangerousBudgetLeft(ServerPlayer player) {
        return dangerousThisSession.getOrDefault(player.getUUID(), 0) < director.data().intensity.trapsPerSession;
    }

    void markHaunted(UUID id) {
        lastHauntMillis.put(id, System.currentTimeMillis());
    }

    // ---------------------------------------------------------------- collapse

    /** The natural floor under the player cracks and gives way into the cave below. */
    @Nullable
    String collapse(ServerPlayer target, boolean lethal, boolean forced) {
        ServerLevel level = (ServerLevel) target.level();
        if (!target.onGround()) return target.getGameProfile().getName() + " isn't standing on the ground.";
        Plan plan = planCollapse(level, floorUnder(target), lethal, forced);
        if (plan == null) return "There's no natural floor with a " + MIN_DROP + "-" + (lethal ? MAX_LETHAL_DROP : MAX_SAFE_DROP)
                + " block drop under " + target.getGameProfile().getName() + ". Stand on natural stone or dirt right above a cave"
                + " (not near builds or spawn), then cue it again.";
        execute(level, plan, target, lethal);
        dangerousThisSession.merge(target.getUUID(), 1, Integer::sum);
        note(target, null, "the floor gave way (" + plan.drop() + " blocks)");
        return null;
    }

    private static List<BlockPos> floorUnder(ServerPlayer player) {
        AABB box = player.getBoundingBox();
        int y = (int) Math.floor(box.minY - 0.01);
        List<BlockPos> floor = new ArrayList<>();
        for (BlockPos p : BlockPos.betweenClosed((int) Math.floor(box.minX), y, (int) Math.floor(box.minZ),
                (int) Math.floor(box.maxX - 1e-4), y, (int) Math.floor(box.maxZ - 1e-4))) {
            if (!player.level().getBlockState(p).getCollisionShape(player.level(), p).isEmpty()) floor.add(p.immutable());
        }
        return floor;
    }

    @Nullable
    private Plan planCollapse(ServerLevel level, List<BlockPos> floor, boolean lethal, boolean forced) {
        if (floor.isEmpty()) return null;
        List<BlockPos> toBreak = new ArrayList<>();
        int drop = 0;
        for (BlockPos top : floor) {
            if (Stagecraft.protectedBuild(director.data(), level, top)) return null;
            if (!level.isLoaded(top) || Stagecraft.nearSpawn(level, top)) return null;
            BlockPos cur = top;
            int thickness = 0;
            while (thickness < 2 && Stagecraft.isNatural(level.getBlockState(cur))) {
                toBreak.add(cur);
                thickness++;
                cur = cur.below();
                if (open(level, cur)) break;
            }
            if (thickness == 0 || !open(level, cur)) return null;
            int air = 0;
            while (air <= MAX_LETHAL_DROP && open(level, cur)) {
                air++;
                cur = cur.below();
            }
            if (!safeLanding(level.getBlockState(cur))) return null;
            drop = Math.max(drop, air + thickness);
        }
        if (drop < MIN_DROP || drop > (lethal ? MAX_LETHAL_DROP : MAX_SAFE_DROP)) return null;
        return new Plan(toBreak, drop);
    }

    private static boolean open(ServerLevel level, BlockPos pos) {
        if (!level.isLoaded(pos)) return false;
        BlockState s = level.getBlockState(pos);
        return s.getFluidState().isEmpty() && s.getCollisionShape(level, pos).isEmpty();
    }

    /** No lava, no water to make it pointless, no void, nothing cheap. */
    private static boolean safeLanding(BlockState s) {
        return !s.isAir() && s.getFluidState().isEmpty() && !s.is(Blocks.MAGMA_BLOCK) && !s.is(Blocks.POWDER_SNOW)
                && !s.is(Blocks.POINTED_DRIPSTONE) && !s.is(Blocks.COBWEB) && !s.is(Blocks.HAY_BLOCK)
                && !s.is(BlockTags.BEDS) && !s.is(Blocks.SLIME_BLOCK) && !s.is(Blocks.HONEY_BLOCK);
    }

    /** Cracks spread for under a second (time to jump away), then the floor goes. */
    private void execute(ServerLevel level, Plan plan, ServerPlayer target, boolean lethal) {
        execute(level, plan, target, lethal, false);
    }

    /**
     * Cracks, then breaks the plan's floor. With {@code follow}, the floor under wherever the target stands when it
     * breaks goes too: someone still walking up to the bait doesn't get a hole behind them.
     */
    private void execute(ServerLevel level, Plan plan, ServerPlayer target, boolean lethal, boolean follow) {
        int breakerBase = -100_000 - random.nextInt(100_000);
        List<BlockPos> blocks = plan.toBreak();
        for (int stage = 0; stage < 3; stage++) {
            int progress = 3 + stage * 3;
            director.schedule(stage * 5, () -> {
                for (int i = 0; i < blocks.size(); i++) level.destroyBlockProgress(breakerBase - i, blocks.get(i), progress);
                level.playSound(null, blocks.get(0), SoundEvents.STONE_HIT, SoundSource.BLOCKS, 1.0F, 0.5F + random.nextFloat() * 0.2F);
            });
        }
        UUID id = target.getUUID();
        long generation = collapseGeneration;
        director.scheduleCleanup(16, () -> {
            for (int i = 0; i < blocks.size(); i++) level.destroyBlockProgress(breakerBase - i, blocks.get(i), -1);
            if (generation != collapseGeneration || !director.running() || director.unmaskingActive()
                    || director.danger() == dev.understudy.data.Danger.OFF || target.level() != level
                    || !Stagecraft.vulnerable(target) || director.server().getPlayerList().getPlayer(id) != target) return;
            if (blocks.stream().anyMatch(pos -> !level.isLoaded(pos) || Stagecraft.nearSpawn(level, pos)
                    || Stagecraft.protectedBuild(director.data(), level, pos)
                    || !Stagecraft.isNatural(level.getBlockState(pos)))) return;
            for (BlockPos pos : blocks) level.destroyBlock(pos, false);
            if (follow && !target.isRemoved() && target.level() == level) {
                Plan now = planCollapse(level, floorUnder(target), lethal, true);
                if (now != null) {
                    for (BlockPos pos : now.toBreak()) {
                        if (Stagecraft.isNatural(level.getBlockState(pos))) level.destroyBlock(pos, false);
                    }
                }
            }
            level.playSound(null, blocks.get(0), SoundEvents.DEEPSLATE_BREAK, SoundSource.BLOCKS, 1.4F, 0.5F);
            victims.put(id, new Victim(director.ticks() + FALL_PROTECTION_TICKS, lethal));
        });
    }

    private static final float SAFE_FALL_HEALTH = 8.0F;

    /**
     * Called for every damage event. A fall caused by a non-lethal trap never takes a player below four hearts, so
     * nobody is left on one heart in a dark cave.
     * @return false to cancel the damage
     */
    boolean allowFallDamage(ServerPlayer player, DamageSource source, float amount) {
        if (!source.is(DamageTypes.FALL)) return true;
        Victim v = victims.get(player.getUUID());
        if (v == null) return true;
        if (director.ticks() > v.untilTick()) {
            victims.remove(player.getUUID());
            return true;
        }
        victims.remove(player.getUUID());
        if (director.danger() == dev.understudy.data.Danger.OFF) return false;
        if (v.lethal() && director.lethalTraps() || player.getHealth() - amount >= SAFE_FALL_HEALTH) return true;
        if (player.getHealth() > SAFE_FALL_HEALTH) player.setHealth(SAFE_FALL_HEALTH);
        return false;
    }

    // ---------------------------------------------------------------- fake ore (bait)

    /**
     * Only {@code target} sees diamonds in a cave wall. The natural floor in front of them is hollow:
     * step up to mine them, and it gives way.
     */
    @Nullable
    String bait(ServerPlayer target, boolean lethal, boolean forced, @Nullable String castName) {
        if (bait != null) return "A bait is already set.";
        ServerLevel level = (ServerLevel) target.level();
        BlockPos origin = target.blockPosition();
        for (int attempt = 0; attempt < 400; attempt++) {
            int dx = random.nextInt(21) - 10;
            int dz = random.nextInt(21) - 10;
            if (dx * dx + dz * dz < 9) continue;
            BlockPos stand = origin.offset(dx, random.nextInt(7) - 3, dz);
            if (!Director.standable(level, stand)) continue;
            Plan plan = planCollapse(level, List.of(stand.below()), lethal, forced);
            if (plan == null) continue;
            BlockPos wall = wallBeside(level, stand);
            if (wall == null) continue;
            BlockState real = level.getBlockState(wall);
            BlockState ore = real.is(Blocks.DEEPSLATE) || real.is(Blocks.TUFF) || wall.getY() < 0
                    ? Blocks.DEEPSLATE_DIAMOND_ORE.defaultBlockState() : Blocks.DIAMOND_ORE.defaultBlockState();
            director.illusions().show(target, wall, ore);
            bait = new Bait(target, level, wall, stand, director.ticks() + BAIT_TICKS, lethal, castName);
            dangerousThisSession.merge(target.getUUID(), 1, Integer::sum);
            return null;
        }
        return "No hollow natural floor next to a stone wall within 10 blocks of " + target.getGameProfile().getName()
                + ". Try it in a cave with natural stone walls and a cave or drop under the floor.";
    }

    @Nullable
    private BlockPos wallBeside(ServerLevel level, BlockPos stand) {
        List<Direction> dirs = new ArrayList<>(Direction.Plane.HORIZONTAL.stream().toList());
        Collections.shuffle(dirs, new java.util.Random(random.nextLong()));
        for (Direction d : dirs) {
            for (int h = 0; h <= 1; h++) {
                BlockPos wall = stand.relative(d).above(h);
                if (level.isLoaded(wall) && Stagecraft.isNatural(level.getBlockState(wall))
                        && !Stagecraft.protectedBuild(director.data(), level, wall)) return wall;
            }
        }
        return null;
    }

    void tick() {
        if (director.ticks() % 20 == 0) victims.values().removeIf(v -> director.ticks() > v.untilTick());
        Bait b = bait;
        if (b == null) return;
        ServerPlayer target = director.server().getPlayerList().getPlayer(b.targetId);
        if (target == null || target.level() != b.level || director.ticks() > b.expires) {
            endBait(target, "the diamonds faded");
            return;
        }
        BlockPos feet = target.blockPosition();
        if (target.onGround() && feet.getY() == b.stand.getY() && Math.abs(feet.getX() - b.stand.getX()) <= 1
                && Math.abs(feet.getZ() - b.stand.getZ()) <= 1) {
            spring(b, target, "reached for diamonds that weren't there, and the floor gave way");
        }
    }

    /** They started mining the fake diamonds: the floor goes right under them, wherever they stand. */
    void onTouchBlock(ServerPlayer player, BlockPos pos) {
        Bait b = bait;
        if (b != null && b.targetId.equals(player.getUUID()) && b.wall.equals(pos) && player.level() == b.level) {
            spring(b, player, "started mining diamonds that weren't there, and the floor gave way");
        }
    }

    private void spring(Bait b, ServerPlayer target, String outcome) {
        Plan plan = planCollapse(b.level, floorUnder(target), b.lethal, true);
        if (plan == null) plan = planCollapse(b.level, List.of(b.stand.below()), b.lethal, true);
        if (plan == null) return;
        execute(b.level, plan, target, b.lethal, true);
        endBait(target, outcome);
    }

    private void endBait(@Nullable ServerPlayer target, String outcome) {
        Bait b = bait;
        if (b == null) return;
        bait = null;
        director.illusions().dispel(b.targetId, target, b.wall);
        director.data().addPlaybill(new PlaybillEntry(System.currentTimeMillis(), b.castName == null ? "nobody" : b.castName,
                List.of(b.targetName), List.of(), 0, "only " + b.targetName + " (trap): " + outcome));
    }

    void onPlayerLeft(UUID id) {
        if (bait != null && bait.targetId.equals(id)) endBait(null, "they left");
    }

    void end() {
        collapseGeneration++;
        if (bait != null) endBait(director.server().getPlayerList().getPlayer(bait.targetId), "cut");
    }

    // ---------------------------------------------------------------- lights out

    /** The torches around one player go out one by one, farthest first, on their screen only. Nobody else sees it. */
    @Nullable
    String lightsOut(ServerPlayer target) {
        ServerLevel level = (ServerLevel) target.level();
        BlockPos c = target.blockPosition();
        List<BlockPos> lights = Stagecraft.lightsNear(level, c, LIGHTS_RADIUS);
        if (lights.size() < 2) return "Fewer than 2 torches or lanterns within " + LIGHTS_RADIUS + " blocks of "
                + target.getGameProfile().getName() + ". Place a few torches nearby and cue it again.";
        lights.sort(Comparator.comparingDouble((BlockPos p) -> p.distSqr(c)).reversed());
        List<BlockPos> out = lights.subList(0, Math.min(24, lights.size()));
        UUID id = target.getUUID();
        Stagecraft.stopMusic(target);
        for (int i = 0; i < out.size(); i++) {
            BlockPos pos = out.get(i);
            director.schedule(i * 6, () -> {
                ServerPlayer t = director.server().getPlayerList().getPlayer(id);
                if (t != target || t.level() != level || !level.isLoaded(pos)
                        || !Stagecraft.isLight(level.getBlockState(pos))) return;
                // It burns low first (a weak blue flame), then goes out.
                director.illusions().show(t, pos, Stagecraft.guttering(level.getBlockState(pos)));
                director.schedule(8 + random.nextInt(8), () -> {
                    ServerPlayer t2 = director.server().getPlayerList().getPlayer(id);
                    if (t2 != target || t2.level() != level || !director.illusions().has(id, pos)) return;
                    director.illusions().show(t2, pos, Blocks.AIR.defaultBlockState());
                    Stagecraft.soundFor(t2, SoundEvents.FIRE_EXTINGUISH, SoundSource.BLOCKS, Vec3.atCenterOf(pos), 0.25F, 1.5F);
                });
            });
        }
        List<BlockPos> restore = List.copyOf(out);
        // They come back one by one, flickering up through the blue first.
        int back = LIGHTS_OUT_TICKS + out.size() * 6;
        for (int i = 0; i < restore.size(); i++) {
            BlockPos pos = restore.get(i);
            director.schedule(back + i * 4, () -> {
                ServerPlayer t = director.server().getPlayerList().getPlayer(id);
                if (t == null || t.level() != level || !director.illusions().has(id, pos)
                        || !Stagecraft.isLight(level.getBlockState(pos))) {
                    director.illusions().dispel(id, t, pos);
                    return;
                }
                director.illusions().show(t, pos, Stagecraft.guttering(level.getBlockState(pos)));
                director.schedule(5, () -> director.illusions().dispel(id, director.server().getPlayerList().getPlayer(id), pos));
            });
        }
        note(target, null, out.size() + " lights went out (only for them)");
        return null;
    }

    // ---------------------------------------------------------------- sealed in

    /** In a narrow tunnel, the way they came is quietly filled with the tunnel's own stone, behind their back. */
    @Nullable
    String seal(ServerPlayer target, boolean forced) {
        if (!Stagecraft.underground(target)) return target.getGameProfile().getName() + " isn't underground. Sealed needs a narrow"
                + " tunnel with rock overhead: walk 10+ blocks along it, then cue it within 20 seconds.";
        ServerLevel level = (ServerLevel) target.level();
        Vec3 here = target.position();
        Vec3 look = target.getViewVector(1.0F);
        long now = director.ticks();
        for (Director.TrailPoint point : director.trail(target.getUUID())) {
            long age = now - point.tick();
            if (age < 60 || age > 400 || !point.dimension().equals(level.dimension().location().toString())) continue;
            double d = point.pos().distanceTo(here);
            if (d < 5 || d > 12) continue;
            Vec3 dir = point.pos().subtract(here).normalize();
            if (look.dot(dir) > 0.2) continue;   // it happens behind them
            BlockPos center = BlockPos.containing(point.pos()).above();
            if (Stagecraft.protectedBuild(director.data(), level, center)) continue;
            if (Stagecraft.nearSpawn(level, center)) continue;
            if (openCount(level, center) > 40) continue;   // a cave room, not a tunnel: can't be sealed
            List<BlockPos> fill = new ArrayList<>();
            for (BlockPos p : BlockPos.betweenClosed(center.offset(-1, -1, -1), center.offset(1, 1, 1))) {
                if (!level.isLoaded(p) || Stagecraft.nearSpawn(level, p)
                        || Stagecraft.protectedBuild(director.data(), level, p)) continue;
                BlockState s = level.getBlockState(p);
                if (!s.isAir() || level.getBrightness(LightLayer.SKY, p) > 0) continue;
                if (Vec3.atCenterOf(p).distanceTo(target.getEyePosition()) < 3.5) continue;
                if (!level.getEntities(null, new AABB(p)).isEmpty()) continue;
                fill.add(p.immutable());
            }
            if (fill.size() < 3) continue;
            BlockState stone = commonNatural(level, center);
            for (BlockPos p : fill) level.setBlock(p, stone, Block.UPDATE_ALL);
            level.playSound(null, center, SoundEvents.DEEPSLATE_PLACE, SoundSource.BLOCKS, 1.0F, 0.5F);
            note(target, null, "the way back was sealed with " + fill.size() + " blocks of stone");
            return null;
        }
        return "No narrow tunnel behind " + target.getGameProfile().getName() + " in the last 20 seconds of their path. Walk 10+"
                + " blocks along a 1-3 block wide tunnel (not a big cave room), keep facing forward, and cue it within 20 seconds.";
    }

    private static int openCount(ServerLevel level, BlockPos center) {
        int n = 0;
        for (BlockPos p : BlockPos.betweenClosed(center.offset(-2, -2, -2), center.offset(2, 2, 2))) {
            if (!level.isLoaded(p) || level.getBlockState(p).isAir()) n++;
        }
        return n;
    }

    private static BlockState commonNatural(ServerLevel level, BlockPos center) {
        Map<Block, Integer> counts = new HashMap<>();
        for (BlockPos p : BlockPos.betweenClosed(center.offset(-2, -2, -2), center.offset(2, 2, 2))) {
            if (!level.isLoaded(p)) continue;
            BlockState s = level.getBlockState(p);
            if (Stagecraft.isNatural(s)) counts.merge(s.getBlock(), 1, Integer::sum);
        }
        return counts.entrySet().stream().max(Map.Entry.comparingByValue()).map(e -> e.getKey().defaultBlockState())
                .orElse(center.getY() < 0 ? Blocks.DEEPSLATE.defaultBlockState() : Blocks.STONE.defaultBlockState());
    }

    // ---------------------------------------------------------------- helpers

    private void note(ServerPlayer target, @Nullable String castName, String outcome) {
        String name = target.getGameProfile().getName();
        director.data().addPlaybill(new PlaybillEntry(System.currentTimeMillis(), castName == null ? "nobody" : castName,
                List.of(name), List.of(), 0, "only " + name + " (trap): " + outcome));
    }
}
