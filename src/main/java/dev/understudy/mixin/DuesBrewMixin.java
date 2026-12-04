package dev.understudy.mixin;

import dev.understudy.UnderstudyMod;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;

/**
 * A potion taken out of a brewing stand's output slot (click or shift-click). Dues only counts it if that stand brewed
 * it for this player: see BrewLedger. Vanilla's "brewed potion" trigger also fires for potions put in from outside.
 */
@Mixin(targets = "net.minecraft.world.inventory.BrewingStandMenu$PotionSlot")
abstract class DuesBrewMixin extends Slot {
    private DuesBrewMixin(Container container, int slot, int x, int y) {
        super(container, slot, x, y);
    }

    @Inject(method = "onTake", at = @At("HEAD"))
    private void understudy$taken(Player player, ItemStack stack, CallbackInfo ci) {
        if (!(player instanceof ServerPlayer p) || !(container instanceof BlockEntity stand)
                || UnderstudyMod.director() == null) return;
        stack.getOrDefault(DataComponents.POTION_CONTENTS, PotionContents.EMPTY).potion()
                .flatMap(h -> h.unwrapKey())
                .ifPresent(k -> UnderstudyMod.director().dues().potionTaken(p, stand.getBlockPos(),
                        k.identifier().toString()));
    }
}
