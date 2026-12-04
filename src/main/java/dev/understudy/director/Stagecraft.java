package dev.understudy.director;

import dev.understudy.data.CastMember;
import dev.understudy.data.UnderstudyData;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.network.protocol.game.ClientboundStopSoundPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/** Small shared rules and effects: what counts as untouched ground, who is alone, sounds only one player hears. */
public final class Stagecraft {
    /** Nothing that breaks or places blocks may happen this close to anywhere a player builds. */
    static final double BASE_RADIUS = 20;
    static final double SPAWN_RADIUS = 48;
    static final double ALONE_RADIUS = 48;

    private Stagecraft() {}

    /** Untouched natural ground: stone, deepslate, tuff, dirt, netherrack... never anything a player would build with. */
    public static boolean isNatural(BlockState state) {
        return state.is(BlockTags.BASE_STONE_OVERWORLD) || state.is(BlockTags.BASE_STONE_NETHER)
                || state.is(BlockTags.SUBSTRATE_OVERWORLD) || state.is(Blocks.CALCITE) || state.is(Blocks.SANDSTONE)
                || state.is(Blocks.SMOOTH_BASALT);
    }

    /** True if {@code pos} is near anything anyone has built in this dimension, or a cast member's build site. */
    public static boolean inBaseZone(UnderstudyData data, ServerLevel level, BlockPos pos) {
        String dim = level.dimension().identifier().toString();
        if (data.bases.near(dim, pos)) return true;
        for (CastMember m : data.cast.values()) {
            for (CastMember.BuildSite site : m.buildSites) {
                if (site.dimension().equals(dim) && site.pos().closerThan(pos, BASE_RADIUS)) return true;
            }
        }
        return false;
    }

    /** Terrain-changing scares also protect isolated player placements. */
    public static boolean protectedBuild(UnderstudyData data, ServerLevel level, BlockPos pos) {
        return data.bases.anyPlacementNear(level.dimension().identifier().toString(), pos) || inBaseZone(data, level, pos);
    }

    /** Beds, chests, furnaces, signs and other blocks with contents or a job, crafting tables, doors: a base. */
    static boolean isImportant(net.minecraft.world.level.block.Block block) {
        return block instanceof net.minecraft.world.level.block.EntityBlock
                || block instanceof net.minecraft.world.level.block.CraftingTableBlock
                || block instanceof net.minecraft.world.level.block.DoorBlock
                || block instanceof net.minecraft.world.level.block.TrapDoorBlock
                || block instanceof net.minecraft.world.level.block.AnvilBlock;
    }

    static boolean nearSpawn(ServerLevel level, BlockPos pos) {
        if (level.dimension() != Level.OVERWORLD) return false;
        BlockPos spawn = level.getRespawnData().pos();
        return Math.hypot(spawn.getX() - pos.getX(), spawn.getZ() - pos.getZ()) <= SPAWN_RADIUS;
    }

    /** No other (non-spectator) player within {@link #ALONE_RADIUS}: nobody nearby can confirm what they saw. */
    public static boolean alone(ServerPlayer player) {
        for (ServerPlayer other : ((ServerLevel) player.level()).players()) {
            if (other != player && !other.isSpectator() && other.distanceTo(player) < ALONE_RADIUS) return false;
        }
        return true;
    }

    public static boolean underground(ServerPlayer player) {
        BlockPos eye = BlockPos.containing(player.getEyePosition());
        return player.level().getBrightness(LightLayer.SKY, eye) == 0;
    }

    /** Can this player be targeted by anything that hurts? */
    public static boolean vulnerable(ServerPlayer player) {
        return !player.isSpectator() && !player.isCreative() && player.isAlive();
    }

    public static void soundFor(ServerPlayer player, SoundEvent sound, SoundSource source, Vec3 at, float volume, float pitch) {
        soundFor(player, BuiltInRegistries.SOUND_EVENT.wrapAsHolder(sound), source, at, volume, pitch);
    }

    static void soundFor(ServerPlayer player, Holder<SoundEvent> sound, SoundSource source, Vec3 at, float volume, float pitch) {
        player.connection.send(new ClientboundSoundPacket(sound, source, at.x, at.y, at.z, volume, pitch,
                player.getRandom().nextLong()));
    }

    /**
     * Sends {@code player} the real block at {@code pos} again (undoing something only they saw). Skipped if the
     * chunk has unloaded meanwhile: never load a chunk just for this, the client gets the real block when it reloads.
     */
    static void resend(ServerPlayer player, Level level, BlockPos pos) {
        if (player.level() == level && level.isLoaded(pos)) {
            player.connection.send(new net.minecraft.network.protocol.game.ClientboundBlockUpdatePacket(level, pos));
        }
    }

    /** The background music cuts out right before something happens. */
    static void stopMusic(ServerPlayer player) {
        player.connection.send(new ClientboundStopSoundPacket(null, SoundSource.MUSIC));
    }

    /** Torches and lanterns: the lights the Understudy can put out (on one screen). */
    static boolean isLight(BlockState s) {
        return s.is(Blocks.TORCH) || s.is(Blocks.WALL_TORCH) || s.is(Blocks.SOUL_TORCH) || s.is(Blocks.SOUL_WALL_TORCH)
                || s.is(Blocks.LANTERN) || s.is(Blocks.SOUL_LANTERN);
    }

    /**
     * The same light, guttering: a torch or lantern burning low with a weak blue soul flame (same facing, same hook).
     * A soul light has nothing lower to drop to, so it goes dark.
     */
    static BlockState guttering(BlockState s) {
        if (s.is(Blocks.TORCH)) return Blocks.SOUL_TORCH.defaultBlockState();
        if (s.is(Blocks.WALL_TORCH)) {
            return Blocks.SOUL_WALL_TORCH.defaultBlockState().setValue(net.minecraft.world.level.block.WallTorchBlock.FACING,
                    s.getValue(net.minecraft.world.level.block.WallTorchBlock.FACING));
        }
        if (s.is(Blocks.LANTERN)) {
            return Blocks.SOUL_LANTERN.defaultBlockState()
                    .setValue(net.minecraft.world.level.block.LanternBlock.HANGING, s.getValue(net.minecraft.world.level.block.LanternBlock.HANGING))
                    .setValue(net.minecraft.world.level.block.LanternBlock.WATERLOGGED, s.getValue(net.minecraft.world.level.block.LanternBlock.WATERLOGGED));
        }
        return Blocks.AIR.defaultBlockState();
    }

    /** Every torch or lantern within {@code radius} (and 8 blocks up or down). */
    static java.util.List<BlockPos> lightsNear(Level level, BlockPos center, int radius) {
        java.util.List<BlockPos> lights = new java.util.ArrayList<>();
        for (BlockPos p : BlockPos.betweenClosed(center.offset(-radius, -8, -radius), center.offset(radius, 8, radius))) {
            if (level.isLoaded(p) && isLight(level.getBlockState(p))) lights.add(p.immutable());
        }
        return lights;
    }

    /** Their view direction, flattened onto the ground. */
    static Vec3 flatLook(ServerPlayer player) {
        Vec3 look = player.getViewVector(1.0F);
        Vec3 flat = new Vec3(look.x, 0, look.z);
        return flat.lengthSqr() < 1e-4 ? new Vec3(0, 0, 1) : flat.normalize();
    }

    /** The step sound of whatever is underfoot at {@code at}. */
    static SoundEvent stepSound(Level level, Vec3 at) {
        BlockPos below = BlockPos.containing(at.x, at.y - 0.2, at.z);
        BlockState s = level.getBlockState(below);
        if (s.isAir()) s = level.getBlockState(below.below());
        return s.isAir() ? net.minecraft.sounds.SoundEvents.STONE_STEP : s.getSoundType().getStepSound();
    }

    /** A point {@code distance} blocks from {@code from} in the direction of {@code to}. */
    static Vec3 toward(Vec3 from, Vec3 to, double distance) {
        Vec3 dir = to.subtract(from);
        double len = dir.length();
        if (len < 1e-3) return to;
        return from.add(dir.scale(Math.min(distance, len) / len));
    }
}
