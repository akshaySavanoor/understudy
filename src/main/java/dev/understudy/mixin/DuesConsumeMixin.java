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

@Mixin(ItemStack.class)
abstract class DuesConsumeMixin {
    @Inject(method = "finishUsingItem", at = @At("HEAD"))
    private void consume(Level level, LivingEntity eater, CallbackInfoReturnable<ItemStack> result) {
        ItemStack item = (ItemStack) (Object) this;
        var d = UnderstudyMod.director();
        if (eater instanceof ServerPlayer p && d != null
            && (item.getUseAnimation() == ItemUseAnimation.EAT || item.getUseAnimation() == ItemUseAnimation.DRINK))
            d.dues().consumed(p, item);
    }
}
