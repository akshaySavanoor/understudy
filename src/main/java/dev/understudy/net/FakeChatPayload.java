package dev.understudy.net;

import dev.understudy.UnderstudyMod;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

import java.util.UUID;

/**
 * A chat line the client draws exactly like real player chat. The server can't forge a player's
 * signed message, and a plain system message shows a grey bar, so the client mod draws it instead.
 */
public record FakeChatPayload(UUID senderId, String senderName, String text) implements CustomPacketPayload {
    public static final Type<FakeChatPayload> TYPE = new Type<>(UnderstudyMod.id("fake_chat"));
    public static final StreamCodec<RegistryFriendlyByteBuf, FakeChatPayload> CODEC = StreamCodec.composite(
            UUIDUtil.STREAM_CODEC, FakeChatPayload::senderId,
            ByteBufCodecs.STRING_UTF8, FakeChatPayload::senderName,
            ByteBufCodecs.STRING_UTF8, FakeChatPayload::text,
            FakeChatPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
