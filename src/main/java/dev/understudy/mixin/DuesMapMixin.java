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

@Mixin(EmptyMapItem.class)
abstract class DuesMapMixin {
    @Redirect(method = "use",
        at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/item/MapItem;create(Lnet/minecraft/server/level/ServerLevel;IIBZZ)Lnet/minecraft/"
                     + "world/item/ItemStack;"))
    private ItemStack
    map(net.minecraft.server.level.ServerLevel level, int x, int z, byte scale, boolean track, boolean unlimited, Level usedLevel, Player player,
        net.minecraft.world.InteractionHand hand) {
        ItemStack map = MapItem.create(level, x, z, scale, track, unlimited);
        if (player instanceof ServerPlayer p && UnderstudyMod.director() != null)
            UnderstudyMod.director().dues().newMap(p, map);
        return map;
    }
}
