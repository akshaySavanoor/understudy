package dev.understudy.client;

import dev.understudy.director.FakePresence;
import dev.understudy.net.FakeChatPayload;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.ChatVisiblity;

/** Draws a stand-in's line in chat with no indicator bar, the same way verified player chat looks. */
final class FakeChat {
    private FakeChat() {}

    static void show(FakeChatPayload payload) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.options.chatVisibility().get() != ChatVisiblity.FULL) return;
        if (mc.getConnection() == null) return;
        Component line = Component.translatable("chat.type.text",
                FakePresence.playerName(payload.senderId(), payload.senderName()),
                Component.literal(payload.text()));
        mc.gui.getChat().addPlayerMessage(line, null, null);
    }
}
