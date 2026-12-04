package dev.understudy.director;

import com.mojang.authlib.GameProfile;
import com.mojang.authlib.properties.Property;
import dev.understudy.data.CastMember;
import dev.understudy.mixin.PlayerInfoUpdatePacketAccessor;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.protocol.game.ClientboundPlayerInfoRemovePacket;
import net.minecraft.network.protocol.game.ClientboundPlayerInfoUpdatePacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.GameType;

import java.util.EnumSet;
import java.util.List;
import java.util.UUID;

/** Join/leave messages and tab-list rows for a cast member who isn't really connected. */
public final class FakePresence {
    private FakePresence() {}

    /** Matches the click, hover and insertion styling vanilla gives a real player's name. */
    public static MutableComponent playerName(UUID id, String name) {
        return Component.literal(name).withStyle(style -> style
                .withClickEvent(new ClickEvent.SuggestCommand("/tell " + name + " "))
                .withHoverEvent(new HoverEvent.ShowEntity(
                        new HoverEvent.EntityTooltipInfo(EntityType.PLAYER, id, Component.literal(name))))
                .withInsertion(name));
    }

    public static void announceJoin(MinecraftServer server, CastMember member) {
        server.getPlayerList().broadcastSystemMessage(Component.translatable("multiplayer.player.joined",
                playerName(member.id, member.name)).withStyle(ChatFormatting.YELLOW), false);
    }

    public static void announceLeave(MinecraftServer server, CastMember member) {
        server.getPlayerList().broadcastSystemMessage(Component.translatable("multiplayer.player.left",
                playerName(member.id, member.name)).withStyle(ChatFormatting.YELLOW), false);
    }

    public static ClientboundPlayerInfoUpdatePacket addRow(CastMember member, int latency) {
        return addRow(member, latency, true);
    }

    /** @param listed false adds the player's profile (so their skin resolves) without showing a tab-list row */
    public static ClientboundPlayerInfoUpdatePacket addRow(CastMember member, int latency, boolean listed) {
        GameProfile profile = member.skinValue == null ? new GameProfile(member.id, member.name)
                : new GameProfile(member.id, member.name, new com.mojang.authlib.properties.PropertyMap(
                        com.google.common.collect.ImmutableMultimap.of("textures",
                                new Property("textures", member.skinValue, member.skinSignature))));
        ClientboundPlayerInfoUpdatePacket packet = new ClientboundPlayerInfoUpdatePacket(EnumSet.of(
                ClientboundPlayerInfoUpdatePacket.Action.ADD_PLAYER,
                ClientboundPlayerInfoUpdatePacket.Action.UPDATE_LISTED,
                ClientboundPlayerInfoUpdatePacket.Action.UPDATE_LATENCY,
                ClientboundPlayerInfoUpdatePacket.Action.UPDATE_GAME_MODE), List.of());
        ((PlayerInfoUpdatePacketAccessor) packet).understudy$setEntries(List.of(
                new ClientboundPlayerInfoUpdatePacket.Entry(member.id, profile, listed, latency, GameType.SURVIVAL, null, true, 0, null)));
        return packet;
    }

    public static void showRow(MinecraftServer server, CastMember member, int latency) {
        server.getPlayerList().broadcastAll(addRow(member, latency));
    }

    public static void showRowTo(ServerPlayer viewer, CastMember member, int latency) {
        showRowTo(viewer, member, latency, true);
    }

    public static void showRowTo(ServerPlayer viewer, CastMember member, int latency, boolean listed) {
        viewer.connection.send(addRow(member, latency, listed));
    }

    /** A real connection's ping wanders. A frozen number in the tab list is a tell. */
    public static ClientboundPlayerInfoUpdatePacket latencyUpdate(CastMember member, int latency) {
        ClientboundPlayerInfoUpdatePacket packet = new ClientboundPlayerInfoUpdatePacket(
                EnumSet.of(ClientboundPlayerInfoUpdatePacket.Action.UPDATE_LATENCY), List.of());
        ((PlayerInfoUpdatePacketAccessor) packet).understudy$setEntries(List.of(
                new ClientboundPlayerInfoUpdatePacket.Entry(member.id, null, true, latency, GameType.SURVIVAL, null, true, 0, null)));
        return packet;
    }

    public static void hideRow(MinecraftServer server, UUID id) {
        server.getPlayerList().broadcastAll(new ClientboundPlayerInfoRemovePacket(List.of(id)));
    }
}
