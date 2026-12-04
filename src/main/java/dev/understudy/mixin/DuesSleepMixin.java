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

@Mixin(net.minecraft.server.players.SleepStatus.class)
abstract class DuesSleepMixin {
    /** Vanilla still owns deep sleep, the percentage, weather, waking and the daylight gamerule. */
    @ModifyVariable(method = "update", at = @At("HEAD"), argsOnly = true)
    private java.util.List<ServerPlayer> eligibleSleepers(java.util.List<ServerPlayer> players) {
        var d = UnderstudyMod.director();
        if (d == null || players.stream().noneMatch(d.dues()::exempt))
            return players;
        return players.stream().filter(p -> !d.dues().exempt(p)).toList();
    }
}
