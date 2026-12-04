package dev.understudy.mixin;

import dev.understudy.UnderstudyMod;
import net.minecraft.core.*;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;

@Mixin(BucketItem.class)
abstract class DuesBucketMixin {
    @Inject(method = "emptyContents", at = @At("HEAD"), cancellable = true)
    private void contents(net.minecraft.world.entity.LivingEntity player, Level level, BlockPos destination, net.minecraft.world.phys.BlockHitResult hit,
        CallbackInfoReturnable<Boolean> result) {
        var d = UnderstudyMod.director();
        if ((Object) this == Items.WATER_BUCKET && player instanceof ServerPlayer p && d != null
            && d.dues().bucket(p, destination))
            result.setReturnValue(true);
    }
}
