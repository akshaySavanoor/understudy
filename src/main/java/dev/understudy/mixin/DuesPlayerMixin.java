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

@Mixin(ServerPlayer.class)
abstract class DuesPlayerMixin {
    @Inject(method = "awardStat", at = @At("TAIL"))
    private void duesStat(net.minecraft.stats.Stat<?> stat, int amount, CallbackInfo ci) {
        var d = UnderstudyMod.director();
        if (d != null)
            d.dues().stat((ServerPlayer) (Object) this, stat, amount);
    }

    @Inject(method = "die", at = @At("HEAD"))
    private void secureCostume(net.minecraft.world.damagesource.DamageSource source, CallbackInfo ci) {
        var d = UnderstudyMod.director();
        if (d != null)
            d.dues().death((ServerPlayer) (Object) this, source);
    }
}
