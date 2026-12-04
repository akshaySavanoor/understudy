package dev.understudy.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import dev.understudy.UnderstudyMod;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.food.FoodData;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(FoodProperties.class)
abstract class DuesFoodMixin {
    /** Replace only the serving being eaten. Keep the remainder of the stack and its bowl/bottle. */
    @WrapOperation(method = "onConsume", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/food/FoodData;eat(Lnet/minecraft/world/food/FoodProperties;)V"))
    private void spoilServing(FoodData data, FoodProperties food, Operation<Void> original,
                              @Local(argsOnly = true) LivingEntity user, @Local(argsOnly = true) ItemStack serving) {
        var director = UnderstudyMod.director();
        if (user instanceof ServerPlayer p && director != null) food = director.dues().food(p, serving, food);
        original.call(data, food);
    }
}
