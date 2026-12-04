package dev.understudy.client;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.understudy.entity.UnderstudyEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.HumanoidMobRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.PlayerModelType;
import net.minecraft.world.entity.player.PlayerSkin;

import java.util.UUID;

/** Renders the stand-in with the real skin of whoever it is playing, wide or slim arms included. */
public class UnderstudyRenderer extends HumanoidMobRenderer<UnderstudyEntity, AvatarRenderState, PlayerModel> {
    private static final Identifier TRUE_FORM = Identifier.fromNamespaceAndPath("understudy", "textures/entity/true_form.png");
    private final PlayerModel wide;
    private final PlayerModel slim;

    /** A player's render state, plus whether it's out of costume. (PlayerModel only takes AvatarRenderState.) */
    public static class State extends AvatarRenderState {
        boolean trueForm;
    }

    private static boolean trueForm(AvatarRenderState state) {
        return state instanceof State s && s.trueForm;
    }

    public UnderstudyRenderer(EntityRendererProvider.Context ctx) {
        // HumanoidMobRenderer adds the held-item layer (and head and wings, as for any humanoid).
        super(ctx, new PlayerModel(ctx.bakeLayer(ModelLayers.PLAYER), false), 0.5F);
        this.wide = this.model;
        this.slim = new PlayerModel(ctx.bakeLayer(ModelLayers.PLAYER_SLIM), true);
    }

    private static PlayerSkin skinFor(UnderstudyEntity entity) {
        UUID id = entity.getCastId().orElse(entity.getUUID());
        ClientPacketListener connection = Minecraft.getInstance().getConnection();
        PlayerInfo info = connection == null ? null : connection.getPlayerInfo(id);
        return info != null ? info.getSkin() : DefaultPlayerSkin.get(id);
    }

    @Override
    public AvatarRenderState createRenderState() {
        return new State();
    }

    @Override
    public void extractRenderState(UnderstudyEntity entity, AvatarRenderState state, float partialTicks) {
        super.extractRenderState(entity, state, partialTicks);
        if (state instanceof State s) s.trueForm = entity.isTrueForm();
        state.skin = skinFor(entity);
    }

    @Override
    public void submit(AvatarRenderState state, PoseStack poseStack, SubmitNodeCollector collector, CameraRenderState camera) {
        // Each submission carries the model it was given, so switching here is safe per entity.
        this.model = !trueForm(state) && state.skin.model() == PlayerModelType.SLIM ? slim : wide;
        super.submit(state, poseStack, collector, camera);
    }

    @Override
    public Identifier getTextureLocation(AvatarRenderState state) {
        return trueForm(state) ? TRUE_FORM : state.skin.body().texturePath();
    }

    @Override
    protected void scale(AvatarRenderState state, PoseStack poseStack) {
        // A real player renders at 0.9375. Out of costume it stands a little too tall.
        float s = trueForm(state) ? 1.08F : 0.9375F;
        poseStack.scale(s, s, s);
    }
}
