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

@Mixin(net.minecraft.advancements.criterion.PlayerInteractTrigger.class)
abstract class DuesInteractMixin {
    @Inject(method = "trigger(Lnet/minecraft/server/level/ServerPlayer;Lnet/minecraft/world/item/ItemStack;Lnet/"
                     + "minecraft/world/entity/Entity;)V",
        at = @At("HEAD"))
    private void
    interaction(ServerPlayer p, ItemStack original, Entity target, CallbackInfo ci) {
        var d = UnderstudyMod.director();
        if (d == null)
            return;
        if (target instanceof net.minecraft.world.entity.animal.sheep.Sheep s && s.isSheared() && original.is(Items.SHEARS))
            d.dues().event(p, "shear", "sheep", 1);
        if (target instanceof net.minecraft.world.entity.animal.cow.Cow && original.is(Items.BUCKET))
            d.dues().event(p, "milk", "cow", 1);
        if (target instanceof net.minecraft.world.entity.monster.piglin.Piglin && original.is(Items.GOLD_INGOT))
            d.dues().event(p, "barter", "piglin", 1);
    }
}
