package dev.understudy.dues;

import static dev.understudy.dues.DuesData.Ledger;

import dev.understudy.data.*;
import dev.understudy.director.*;
import java.util.*;
import java.util.function.BooleanSupplier;
import net.minecraft.core.*;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.*;
import net.minecraft.sounds.*;
import net.minecraft.tags.*;
import net.minecraft.world.effect.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.animal.*;
import net.minecraft.world.entity.monster.*;
import net.minecraft.world.entity.monster.piglin.Piglin;
import net.minecraft.world.item.*;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.Vec3;

final class Consequences {
    enum Trigger { FOOD, DRINK, BUCKET, PLACE, MINE, CHEST, BED, CAVE, SWIM, NIGHT, PORTAL }
    private final Director d;
    private final LostProperty property;
    final Pursuit pursuit;
    private final Map<Mob, Long> watchers = new HashMap<>();
    private final Random random = new Random();
    Consequences(Director d, LostProperty property) {
        this.d = d;
        this.property = property;
        pursuit = new Pursuit(d);
    }

    void tick() {
        pursuit.tick();
        watchers.entrySet().removeIf(entry -> {
            Mob mob = entry.getKey();
            if (!mob.isAlive() || d.unmaskingActive() || !d.data().enabled || !d.data().dues.enabled
                || mob.level().getGameTime() >= entry.getValue()) {
                mob.discard();
                return true;
            }
            return false;
        });
    }
    void clear() {
        pursuit.clear();
        watchers.keySet().forEach(Entity::discard);
        watchers.clear();
    }

    boolean fire(ServerPlayer p, Trigger trigger, BlockPos pos, ItemStack item) {
        DuesData data = d.data().dues;
        Ledger l = data.players.get(p.getUUID());
        if (l == null || !data.enabled || !d.data().enabled || d.unmaskingActive() || p.isCreative() || p.isSpectator())
            return false;
        int stage = DebtRules.stage(l.debt);
        if (stage == 0 || random.nextDouble() >= 0.10 + 0.18 * stage)
            return false;
        return d.duesScare(p, () -> apply(p, l, stage, trigger, pos, item));
    }

    boolean canHurt(ServerPlayer p) {
        var member = d.data().cast.get(p.getUUID());
        return d.danger() != Danger.OFF && member != null && member.playTicks >= d.data().intensity.minPlayTicks;
    }
    private boolean apply(ServerPlayer p, Ledger l, int stage, Trigger trigger, BlockPos at, ItemStack item) {
        ServerLevel level = p.level();
        boolean safe = !LostProperty.protectedAt(d, level, at);
        boolean hurt = canHurt(p);
        boolean lethal = hurt && d.data().season.lethalTraps(d.danger());
        if (trigger == Trigger.BED && stage >= 3 && d.bedScareAvailable() && property.take(p, l, true, false)) {
            return true;
        }
        if (trigger == Trigger.CHEST && stage >= 3 && property.take(p, l, false, false))
            return true;
        if (trigger == Trigger.NIGHT && l.costume && property.showActor(p, l))
            return true;
        if (trigger == Trigger.NIGHT && stage >= 4 && l.lastCalled != d.data().dues.dawn) {
            List<String> scares = new ArrayList<>(List.of("follower", "behind-you"));
            if (hurt)
                scares.add("lure");
            Collections.shuffle(scares, random);
            if (scares.stream().anyMatch(scare -> d.duesAppearance(p, scare))) {
                l.lastCalled = d.data().dues.dawn;
                d.data().setDirty();
                return tell(p, "Called to stage. Something has come for you.");
            }
        }
        if (trigger == Trigger.NIGHT && stage >= 2 && !l.costumePending && l.chestDim.isEmpty()
            && random.nextInt(5) == 0) {
            l.costumePending = true;
            d.data().setDirty();
            return tell(p, "Your costume is marked. If you die owing dues, look for someone wearing your gear.");
        }
        if (trigger == Trigger.BUCKET) {
            // This hook receives BucketItem's resolved emptyContents destination, including its adjacent-block retry.
            if (stage < 2 || !lethal || !safe || !level.getBlockState(at).isAir() || !basin(level, at))
                return false;
            if (!level.setBlockAndUpdate(at, Blocks.LAVA.defaultBlockState()))
                return false;
            d.data().dues.place(level.dimension().identifier().toString(), at.asLong(), "lava");
            d.data().setDirty();
            return tell(p, "The water hissed. Your bucket poured lava into the hollow.");
        }
        if (trigger == Trigger.PLACE && stage >= 2 && safe && lethal && level.getBlockState(at).is(Blocks.DIRT)) {
            level.setBlockAndUpdate(at, Blocks.MAGMA_BLOCK.defaultBlockState());
            d.data().dues.place(level.dimension().identifier().toString(), at.asLong(), "magma");
            d.data().setDirty();
            return tell(p, "The dirt you placed cracked into hot magma.");
        }
        if (trigger == Trigger.FOOD || trigger == Trigger.DRINK) {
            if (hurt)
                ModEffects.give(p,
                    new MobEffectInstance(item.is(ItemTags.FISHES) ? MobEffects.POISON : MobEffects.HUNGER, 80, 0));
            return tell(p,
                item.is(ItemTags.FISHES) ? "Your fish tasted of pufferfish venom."
                                         : "Your mouth fills with the taste of rotten flesh.");
        }
        if (trigger == Trigger.MINE && hurt && item.isDamageableItem()
            && item.getDamageValue() + 2 < item.getMaxDamage()) {
            item.setDamageValue(item.getDamageValue() + 1);
            return tell(p, "A second nick appeared in your tool.");
        }
        if (!safe || trigger == Trigger.PLACE || trigger == Trigger.BED)
            return false;
        if (hurt && (trigger == Trigger.NIGHT || stage >= 2 && trigger == Trigger.PORTAL)) {
            Mob mob = pursuit.start(p, stage >= 2, lethal);
            if (mob != null)
                return tell(
                    p, "The Understudy turned a " + mob.getType().getDescription().getString() + " toward you.");
        }
        if (stage >= 2
            && (trigger == Trigger.CAVE || trigger == Trigger.SWIM || trigger == Trigger.PORTAL
                || trigger == Trigger.NIGHT)) {
            EntityType<? extends Mob> type = EntityType.ENDERMAN;
            if (trigger == Trigger.SWIM)
                type = EntityType.DROWNED;
            else if (level.dimension() == Level.NETHER)
                type = random.nextBoolean() ? EntityType.GHAST : EntityType.PIGLIN;
            else if (level.dimension() != Level.END && random.nextBoolean()) {
                var biome = level.getBiome(at);
                type = biome.is(net.minecraft.world.level.biome.Biomes.DESERT) ? EntityType.HUSK
                    : biome.value().coldEnoughToSnow(at, level.getSeaLevel())                       ? EntityType.STRAY
                                                                               : EntityType.ZOMBIE;
            }
            var mob = type.create(level, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
            if (mob != null) {
                BlockPos spot = at.offset(8, 0, 6);
                if (!LostProperty.protectedAt(d, level, spot) && level.getBlockState(spot).isAir()
                    && !level.getBlockState(spot.below()).isAir()) {
                    mob.snapTo(spot.getX() + 0.5, spot.getY(), spot.getZ() + 0.5, 0, 0);
                    if (!level.noCollision(mob))
                        return false;
                    // Staged mobs cannot loot, break blocks, or leave the encounter to harm another player.
                    mob.setNoAi(true);
                    mob.setCanPickUpLoot(false);
                    mob.setSilent(true);
                    mob.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES, p.getEyePosition());
                    if (!level.addFreshEntity(mob))
                        return false;
                    watchers.put(mob, level.getGameTime() + 160);
                    return tell(p, "A " + type.getDescription().getString() + " is standing there, watching you.");
                }
            }
        }
        if (trigger == Trigger.NIGHT || trigger == Trigger.CAVE || trigger == Trigger.CHEST || trigger == Trigger.PORTAL
            || trigger == Trigger.SWIM) {
            Stagecraft.soundFor(
                p, SoundEvents.ZOMBIE_AMBIENT, SoundSource.HOSTILE, p.position().add(-3, 0, 2), 0.8f, 0.65f);
            return tell(p, "Something heard what you owe. You hear it drawing closer.");
        }
        return false;
    }
    /**
     * Danger is off: turn the lava and magma Dues placed back into the water the player poured and the dirt they
     * placed. Only blocks that are still exactly what Dues made: a lava source (not lava that flowed from it), and
     * magma. Unloaded spots wait for a later pass.
     */
    int revertPlaced() {
        var placed = d.data().dues.placed;
        if (placed.isEmpty()) return 0;
        int reverted = 0;
        for (var it = placed.iterator(); it.hasNext(); ) {
            String[] e = it.next().split("\\|");
            ServerLevel level = e.length == 3 ? d.server().getLevel(net.minecraft.resources.ResourceKey.create(
                net.minecraft.core.registries.Registries.DIMENSION, net.minecraft.resources.Identifier.parse(e[0])))
                : null;
            if (level == null) {
                it.remove();
                continue;
            }
            BlockPos at = BlockPos.of(Long.parseLong(e[1]));
            if (!level.hasChunkAt(at))
                continue;
            var state = level.getBlockState(at);
            if (e[2].equals("lava") && state.is(Blocks.LAVA) && state.getFluidState().isSource()) {
                level.setBlockAndUpdate(at, level.environmentAttributes().getValue(net.minecraft.world.attribute.EnvironmentAttributes.WATER_EVAPORATES, at) ? Blocks.AIR.defaultBlockState()
                                                                               : Blocks.WATER.defaultBlockState());
                reverted++;
            } else if (e[2].equals("magma") && state.is(Blocks.MAGMA_BLOCK)) {
                level.setBlockAndUpdate(at, Blocks.DIRT.defaultBlockState());
                reverted++;
            }
            it.remove();
        }
        d.data().setDirty();
        return reverted;
    }
    private boolean basin(ServerLevel level, BlockPos p) {
        for (Direction side : Direction.values())
            if (side != Direction.UP
                && !level.getBlockState(p.relative(side)).isFaceSturdy(level, p.relative(side), side.getOpposite()))
                return false;
        for (BlockPos q : BlockPos.betweenClosed(p.offset(-3, -1, -3), p.offset(3, 4, 3)))
            if (LostProperty.protectedAt(d, level, q) || level.getBlockState(q).ignitedByLava())
                return false;
        return true;
    }
    private boolean tell(ServerPlayer p, String message) {
        p.sendSystemMessage(Component.literal("Dues · " + message));
        return true;
    }
}
