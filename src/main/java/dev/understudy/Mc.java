package dev.understudy;

import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.Optional;
import java.util.Set;

/** Small wrappers for calls that 26.x removed or reshaped, so the rest of the code reads like before. */
public final class Mc {
    private Mc() {}

    /** A sound only this player hears, at their own position (what 1.21.1's playNotifySound did). */
    public static void notify(ServerPlayer p, SoundEvent sound, SoundSource source, float volume, float pitch) {
        notify(p, BuiltInRegistries.SOUND_EVENT.wrapAsHolder(sound), source, volume, pitch);
    }

    public static void notify(ServerPlayer p, Holder<SoundEvent> sound, SoundSource source, float volume, float pitch) {
        p.connection.send(new ClientboundSoundPacket(sound, source, p.getX(), p.getY(), p.getZ(), volume, pitch,
                p.getRandom().nextLong()));
    }

    public static void teleport(ServerPlayer p, ServerLevel level, double x, double y, double z, float yaw, float pitch) {
        p.teleportTo(level, x, y, z, Set.of(), yaw, pitch, true);
    }

    public static Tag save(ItemStack stack, HolderLookup.Provider registries) {
        return ItemStack.CODEC.encodeStart(registries.createSerializationContext(NbtOps.INSTANCE), stack).getOrThrow();
    }

    public static Optional<ItemStack> parse(HolderLookup.Provider registries, Tag tag) {
        return ItemStack.CODEC.parse(registries.createSerializationContext(NbtOps.INSTANCE), tag).result();
    }

    /** The wooden tools that 1.21.1 called Tiers.WOOD. */
    public static boolean woodenTool(ItemStack s) {
        return s.is(Items.WOODEN_SWORD) || s.is(Items.WOODEN_PICKAXE) || s.is(Items.WOODEN_AXE)
                || s.is(Items.WOODEN_SHOVEL) || s.is(Items.WOODEN_HOE);
    }
}
