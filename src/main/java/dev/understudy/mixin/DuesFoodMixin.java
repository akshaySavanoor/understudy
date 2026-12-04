package dev.understudy.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import dev.understudy.UnderstudyMod;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

@Mixin(Player.class)
abstract class DuesFoodMixin {
    /** Replace only the serving being eaten. Keep the remainder of the stack and its bowl/bottle. */
    @ModifyVariable(method = "eat", at = @At("HEAD"), argsOnly = true)
    private FoodProperties spoilServing(FoodProperties food, Level level, ItemStack serving, FoodProperties original) {
        var director = UnderstudyMod.director();
        if (!((Object) this instanceof ServerPlayer p) || director == null)
            return food;
        return director.dues().food(p, serving, food);
    }
}
