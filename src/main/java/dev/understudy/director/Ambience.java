package dev.understudy.director;

import dev.understudy.data.PlaybillEntry;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.UUID;

/**
 * The echo: for a few seconds underground, a lone player's footsteps repeat a beat late, behind them,
 * on whatever they just walked on. Only they hear it. When they stop, one more step.
 */
final class Ambience {
    private static final int ECHO_TICKS = 240;
    private static final int STEP_DELAY = 7;

    private final Director director;
    @Nullable private Echo echo;

    private static final class Echo {
        final UUID targetId;
        final ServerLevel level;
        final long until;
        Vec3 lastStep;
        long lastMove;
        int steps;

        Echo(ServerPlayer target, long until) {
            this.targetId = target.getUUID();
            this.level = (ServerLevel) target.level();
            this.until = until;
            this.lastStep = target.position();
            this.lastMove = 0;
        }
    }

    Ambience(Director director) {
        this.director = director;
    }

    boolean busy() {
        return echo != null;
    }

    boolean targets(UUID id) {
        return echo != null && echo.targetId.equals(id);
    }

    @Nullable
    String echo(ServerPlayer target, boolean forced) {
        if (echo != null) return "An echo is already playing.";
        if (!forced && !Stagecraft.underground(target)) return target.getGameProfile().getName() + " isn't underground.";
        Stagecraft.stopMusic(target);
        echo = new Echo(target, director.ticks() + ECHO_TICKS);
        echo.lastMove = director.ticks();
        return null;
    }

    void tick() {
        Echo e = echo;
        if (e == null) return;
        ServerPlayer target = director.server().getPlayerList().getPlayer(e.targetId);
        long now = director.ticks();
        if (target == null || target.level() != e.level) {
            echo = null;
            return;
        }
        Vec3 here = target.position();
        double moved = Math.hypot(here.x - e.lastStep.x, here.z - e.lastStep.z);
        if (target.onGround() && moved >= 1.6) {
            Vec3 at = e.lastStep;
            e.lastStep = here;
            e.lastMove = now;
            e.steps++;
            director.schedule(STEP_DELAY, () -> step(e, at, 0.35F));
        }
        boolean stoppedAWhile = e.steps > 0 && now - e.lastMove > 20;
        if (now >= e.until || stoppedAWhile) {
            // One more step after they stop, just behind them.
            Vec3 behind = here.subtract(target.getViewVector(1.0F).multiply(1.5, 0, 1.5));
            director.schedule(12, () -> step(e, behind, 0.45F));
            String name = target.getGameProfile().getName();
            if (e.steps > 0) director.data().addPlaybill(new PlaybillEntry(System.currentTimeMillis(), "nobody", List.of(name), List.of(), 0,
                    "only " + name + " (echo): their footsteps followed them " + e.steps + " times"), false);
            echo = null;
        }
    }

    private void step(Echo e, Vec3 at, float volume) {
        ServerPlayer t = director.server().getPlayerList().getPlayer(e.targetId);
        if (t == null || t.level() != e.level) return;
        BlockPos below = BlockPos.containing(at.x, at.y - 0.2, at.z);
        var sound = e.level.getBlockState(below).getSoundType().getStepSound();
        Stagecraft.soundFor(t, sound, SoundSource.PLAYERS, at, volume, 0.9F);
    }

    void onPlayerLeft(UUID id) {
        if (echo != null && echo.targetId.equals(id)) echo = null;
    }
}
