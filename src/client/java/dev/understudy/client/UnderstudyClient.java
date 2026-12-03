package dev.understudy.client;

import dev.understudy.UnderstudyMod;
import dev.understudy.net.FakeChatPayload;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;

public class UnderstudyClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        EntityRendererRegistry.register(UnderstudyMod.UNDERSTUDY, UnderstudyRenderer::new);
        ClientPlayNetworking.registerGlobalReceiver(FakeChatPayload.TYPE,
                (payload, context) -> context.client().execute(() -> FakeChat.show(payload)));
    }
}
