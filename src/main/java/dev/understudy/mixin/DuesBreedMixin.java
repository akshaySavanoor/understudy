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

@Mixin(net.minecraft.advancements.critereon.BredAnimalsTrigger.class)
abstract class DuesBreedMixin {
    @Inject(method = "trigger(Lnet/minecraft/server/level/ServerPlayer;Lnet/minecraft/world/entity/animal/Animal;Lnet/"
                     + "minecraft/world/entity/animal/Animal;Lnet/minecraft/world/entity/AgeableMob;)V",
        at = @At("HEAD"))
    private void
    breed(ServerPlayer p, net.minecraft.world.entity.animal.Animal a, net.minecraft.world.entity.animal.Animal b,
        AgeableMob child, CallbackInfo ci) {
        if (UnderstudyMod.director() != null)
            UnderstudyMod.director().dues().animal(p, "breed", a);
    }
}
