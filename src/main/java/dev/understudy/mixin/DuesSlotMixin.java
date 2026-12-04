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

@Mixin(net.minecraft.world.inventory.Slot.class)
abstract class DuesSlotMixin {
    @Inject(method = "onTake", at = @At("HEAD"))
    private void take(Player player, ItemStack stack, CallbackInfo ci) {
        var d = UnderstudyMod.director();
        if (player instanceof ServerPlayer p && d != null
            && p.containerMenu instanceof net.minecraft.world.inventory.ChestMenu)
            d.dues().chestTaken(p, ((net.minecraft.world.inventory.Slot) (Object) this).container);
    }
}
