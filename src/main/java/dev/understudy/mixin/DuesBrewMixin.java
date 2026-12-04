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

@Mixin(net.minecraft.advancements.critereon.BrewedPotionTrigger.class)
abstract class DuesBrewMixin {
    @Inject(method = "trigger(Lnet/minecraft/server/level/ServerPlayer;Lnet/minecraft/core/Holder;)V", at = @At("HEAD"))
    private void brew(ServerPlayer p, Holder<net.minecraft.world.item.alchemy.Potion> potion, CallbackInfo ci) {
        if (UnderstudyMod.director() != null)
            potion.unwrapKey().ifPresent(
                k -> UnderstudyMod.director().dues().event(p, "brew", k.location().toString(), 1));
    }
}
