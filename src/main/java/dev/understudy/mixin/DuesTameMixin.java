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

@Mixin(net.minecraft.advancements.critereon.TameAnimalTrigger.class)
abstract class DuesTameMixin {
    @Inject(method = "trigger(Lnet/minecraft/server/level/ServerPlayer;Lnet/minecraft/world/entity/animal/Animal;)V",
        at = @At("HEAD"))
    private void
    tame(ServerPlayer p, net.minecraft.world.entity.animal.Animal animal, CallbackInfo ci) {
        if (UnderstudyMod.director() != null)
            UnderstudyMod.director().dues().animal(p, "tame", animal);
    }
}
