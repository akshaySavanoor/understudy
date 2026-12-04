package dev.understudy.item;

import dev.understudy.UnderstudyMod;
import dev.understudy.director.Director;
import dev.understudy.entity.UnderstudyEntity;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Shine it on someone you suspect. If it's the Understudy, it's forced out of costume.
 * If it's your real friend, the Understudy enjoys the show.
 */
public class SpotlightItem extends Item {
    private static final double RANGE = 32.0;
    private static final int COOLDOWN_TICKS = 1200;
    private static final int HUNT_COOLDOWN_TICKS = 100;

    public SpotlightItem(Properties properties) {
        super(properties);
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (level.isClientSide() || !(player instanceof ServerPlayer accuser)) {
            return InteractionResultHolder.sidedSuccess(stack, level.isClientSide());
        }
        level.playSound(null, player.blockPosition(), SoundEvents.BEACON_ACTIVATE, SoundSource.PLAYERS, 0.8F, 1.6F);
        Director active = UnderstudyMod.director();
        // In the finale hunt it recharges in 5 seconds instead of a minute.
        player.getCooldowns().addCooldown(this, active != null && active.huntActive() ? HUNT_COOLDOWN_TICKS : COOLDOWN_TICKS);

        Vec3 eye = player.getEyePosition();
        Vec3 end = eye.add(player.getViewVector(1.0F).scale(RANGE));
        double reach = RANGE;
        HitResult block = level.clip(new ClipContext(eye, end, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, player));
        if (block.getType() != HitResult.Type.MISS) reach = block.getLocation().distanceTo(eye);

        AABB box = player.getBoundingBox().expandTowards(player.getViewVector(1.0F).scale(reach)).inflate(1.0);
        EntityHitResult hit = ProjectileUtil.getEntityHitResult(player, eye, eye.add(player.getViewVector(1.0F).scale(reach)), box,
                e -> isSuspect(e, accuser), reach * reach);

        Director director = UnderstudyMod.director();
        if (hit != null && director != null) {
            Entity target = hit.getEntity();
            if (target instanceof UnderstudyEntity body) director.onSpotlightCaught(accuser, body);
            else if (target instanceof ServerPlayer accused) director.onSpotlightWrong(accuser, accused);
        }
        return InteractionResultHolder.consume(stack);
    }

    private static boolean isSuspect(Entity e, ServerPlayer accuser) {
        if (e == accuser || e.isSpectator()) return false;
        if (e instanceof UnderstudyEntity body) return body.isVisibleTo(accuser);
        return e instanceof Player;
    }
}
