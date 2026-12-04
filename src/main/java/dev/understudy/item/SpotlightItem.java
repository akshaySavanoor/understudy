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
    /** In the Unmasking it recharges in 3 seconds instead of a minute. */
    private static final int UNMASKING_COOLDOWN_TICKS = 60;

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
        boolean unmasking = active != null && active.unmaskingActive();
        player.getCooldowns().addCooldown(this, unmasking ? UNMASKING_COOLDOWN_TICKS : COOLDOWN_TICKS);

        Vec3 eye = player.getEyePosition();
        Vec3 end = eye.add(player.getViewVector(1.0F).scale(RANGE));
        double reach = RANGE;
        HitResult block = level.clip(new ClipContext(eye, end, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, player));
        if (block.getType() != HitResult.Type.MISS) reach = block.getLocation().distanceTo(eye);

        AABB box = player.getBoundingBox().expandTowards(player.getViewVector(1.0F).scale(reach)).inflate(1.0);
        EntityHitResult hit = ProjectileUtil.getEntityHitResult(player, eye, eye.add(player.getViewVector(1.0F).scale(reach)), box,
                e -> isSuspect(e, accuser), reach * reach);

        // In the Unmasking everyone sees the beam: a line of light from the holder to whatever it hits.
        if (unmasking && level instanceof net.minecraft.server.level.ServerLevel server) {
            double length = hit != null ? hit.getLocation().distanceTo(eye) : reach;
            Vec3 dir = player.getViewVector(1.0F);
            Vec3 start = eye.add(dir.scale(0.6)).subtract(0, 0.2, 0);
            for (double d = 0; d < length; d += 0.5) {
                Vec3 at = start.add(dir.scale(d));
                server.sendParticles(net.minecraft.core.particles.ParticleTypes.END_ROD, at.x, at.y, at.z, 1, 0.02, 0.02, 0.02, 0.0);
            }
        }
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
