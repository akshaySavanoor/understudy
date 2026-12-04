package dev.understudy.mixin;

import dev.understudy.UnderstudyMod;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.NonNullList;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BrewingStandBlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;

/** A brewing stand finished a brew: remember what it made and who was at it (within 8 blocks). */
@Mixin(BrewingStandBlockEntity.class)
abstract class DuesBrewStandMixin {
    @Inject(method = "doBrew", at = @At("TAIL"))
    private static void understudy$brewed(Level level, BlockPos pos, NonNullList<ItemStack> items, CallbackInfo ci) {
        if (!(level instanceof ServerLevel server) || UnderstudyMod.director() == null) return;
        List<String> potions = new ArrayList<>();
        for (int i = 0; i < 3 && i < items.size(); i++) {
            items.get(i).getOrDefault(DataComponents.POTION_CONTENTS, PotionContents.EMPTY).potion()
                    .flatMap(h -> h.unwrapKey()).ifPresent(k -> potions.add(k.identifier().toString()));
        }
        List<UUID> brewers = new ArrayList<>();
        for (var p : server.players()) {
            if (p.distanceToSqr(pos.getCenter()) <= 8 * 8) brewers.add(p.getUUID());
        }
        UnderstudyMod.director().dues().standBrewed(server, pos, brewers, potions);
    }
}
