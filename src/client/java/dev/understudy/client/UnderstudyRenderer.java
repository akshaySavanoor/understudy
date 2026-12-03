package dev.understudy.client;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.understudy.entity.UnderstudyEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.layers.ItemInHandLayer;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.client.resources.PlayerSkin;
import net.minecraft.resources.ResourceLocation;

import java.util.UUID;

/** Renders the stand-in with the real skin of whoever it is playing, wide or slim arms included. */
public class UnderstudyRenderer extends LivingEntityRenderer<UnderstudyEntity, PlayerModel<UnderstudyEntity>> {
    private static final ResourceLocation TRUE_FORM = ResourceLocation.fromNamespaceAndPath("understudy", "textures/entity/true_form.png");
    private final PlayerModel<UnderstudyEntity> wide;
    private final PlayerModel<UnderstudyEntity> slim;

    public UnderstudyRenderer(EntityRendererProvider.Context ctx) {
        super(ctx, new PlayerModel<>(ctx.bakeLayer(ModelLayers.PLAYER), false), 0.5F);
        this.wide = this.model;
        this.slim = new PlayerModel<>(ctx.bakeLayer(ModelLayers.PLAYER_SLIM), true);
        addLayer(new ItemInHandLayer<>(this, ctx.getItemInHandRenderer()));
    }

    private static PlayerSkin skinFor(UnderstudyEntity entity) {
        UUID id = entity.getCastId().orElse(entity.getUUID());
        ClientPacketListener connection = Minecraft.getInstance().getConnection();
        PlayerInfo info = connection == null ? null : connection.getPlayerInfo(id);
        return info != null ? info.getSkin() : DefaultPlayerSkin.get(id);
    }

    @Override
    public void render(UnderstudyEntity entity, float yaw, float partialTick, PoseStack poseStack,
                       MultiBufferSource buffers, int light) {
        this.model = !entity.isTrueForm() && skinFor(entity).model() == PlayerSkin.Model.SLIM ? slim : wide;
        super.render(entity, yaw, partialTick, poseStack, buffers, light);
    }

    @Override
    public ResourceLocation getTextureLocation(UnderstudyEntity entity) {
        return entity.isTrueForm() ? TRUE_FORM : skinFor(entity).texture();
    }

    @Override
    protected void scale(UnderstudyEntity entity, PoseStack poseStack, float partialTick) {
        // A real player renders at 0.9375. Out of costume it stands a little too tall.
        float s = entity.isTrueForm() ? 1.08F : 0.9375F;
        poseStack.scale(s, s, s);
    }
}
