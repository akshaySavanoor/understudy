package dev.understudy;

import dev.understudy.command.UnderstudyCommands;
import dev.understudy.director.Director;
import dev.understudy.director.Speech;
import dev.understudy.entity.UnderstudyEntity;
import dev.understudy.item.SpotlightItem;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import dev.understudy.net.FakeChatPayload;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.entity.event.v1.EntitySleepEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerEntityLevelChangeEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.player.AttackBlockCallback;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.message.v1.ServerMessageEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class UnderstudyMod implements ModInitializer {
    public static final String MOD_ID = "understudy";
    public static final Logger LOG = LoggerFactory.getLogger("Understudy");

    public static final EntityType<UnderstudyEntity> UNDERSTUDY = Registry.register(
            BuiltInRegistries.ENTITY_TYPE,
            id("understudy"),
            EntityType.Builder.<UnderstudyEntity>of(UnderstudyEntity::new, MobCategory.MISC)
                    .sized(0.6F, 1.8F)
                    .eyeHeight(1.62F)
                    .clientTrackingRange(10)
                    .noSave()
                    .build(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.ENTITY_TYPE, id("understudy"))));

    public static final Item SPOTLIGHT = Registry.register(BuiltInRegistries.ITEM, id("spotlight"),
            new SpotlightItem(new Item.Properties().stacksTo(1)
                    .setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.ITEM, id("spotlight")))));

    @Nullable
    private static Director director;

    public static Identifier id(String path) {
        return Identifier.fromNamespaceAndPath(MOD_ID, path);
    }

    /** The director for the running server, or null when no server is running. */
    @Nullable
    public static Director director() {
        return director;
    }

    @Override
    public void onInitialize() {
        // Test harness only (bot-tests/lib.js sets it): its bots are vanilla clients, which Fabric API would turn away
        // because of our entity and item. Never set this on a real server; players need the mod anyway.
        if (Boolean.getBoolean("understudy.vanillaBots")) {
            net.fabricmc.fabric.api.event.registry.RegistryAttributeHolder.get(BuiltInRegistries.ENTITY_TYPE)
                    .addAttribute(net.fabricmc.fabric.api.event.registry.RegistryAttribute.OPTIONAL);
            net.fabricmc.fabric.api.event.registry.RegistryAttributeHolder.get(BuiltInRegistries.ITEM)
                    .addAttribute(net.fabricmc.fabric.api.event.registry.RegistryAttribute.OPTIONAL);
        }
        FabricDefaultAttributeRegistry.register(UNDERSTUDY, UnderstudyEntity.createAttributes());
        PayloadTypeRegistry.clientboundPlay().register(FakeChatPayload.TYPE, FakeChatPayload.CODEC);
        CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.TOOLS_AND_UTILITIES).register(output -> output.accept(SPOTLIGHT));

        ServerLifecycleEvents.SERVER_STARTED.register(server -> director = new Director(server));
        ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
            if (director != null) director.shutdown();
            director = null;
        });
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            if (director != null) director.tick();
        });

        // INIT runs before vanilla announces the join, so a stand-in can bow out first.
        ServerPlayConnectionEvents.INIT.register((handler, server) -> {
            if (director != null) director.onPlayerConnecting(handler.getPlayer());
        });
        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> {
            if (director != null) director.onPlayerJoined(handler.getPlayer());
        });
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
            if (director != null) director.onPlayerLeft(handler.getPlayer());
        });

        // Keeps "hurts" danger non-lethal, and turns a would-be death in the Unmasking into a blackout.
        ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) ->
                director == null || director.allowDamage(entity, source, amount));
        ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
            if (director != null) director.onDeath(entity);
        });

        // Evidence only exists on one screen: touching it shows the real (empty) block before the client's break
        // prediction is acknowledged, otherwise the fake block comes back.
        AttackBlockCallback.EVENT.register((player, level, hand, pos, direction) -> {
            if (director != null && !level.isClientSide() && player instanceof net.minecraft.server.level.ServerPlayer sp) {
                director.onTouchBlock(sp, pos);
            }
            return InteractionResult.PASS;
        });
        UseBlockCallback.EVENT.register((player, level, hand, hit) -> {
            if (director != null && !level.isClientSide() && player instanceof net.minecraft.server.level.ServerPlayer sp) {
                director.onTouchBlock(sp, hit.getBlockPos());
            }
            return InteractionResult.PASS;
        });

        ServerEntityLevelChangeEvents.AFTER_PLAYER_CHANGE_LEVEL.register((player, origin, destination) -> {
            if (director != null) director.onChangedDimension(player);
        });

        // Some nights, you can't sleep.
        EntitySleepEvents.ALLOW_SLEEPING.register((player, pos) ->
                director != null && player instanceof net.minecraft.server.level.ServerPlayer sp ? director.allowSleep(sp, pos) : null);

        net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents.AFTER.register((level, player, pos, state, blockEntity) -> {
            if (director != null && player instanceof net.minecraft.server.level.ServerPlayer p
                    && state.getBlock() instanceof net.minecraft.world.level.block.CropBlock crop && crop.isMaxAge(state))
                director.dues().event(p, "harvest", BuiltInRegistries.BLOCK.getKey(crop).toString(), 1);
        });

        // Only public chat is learned. /msg, /tell and other commands never reach this event.
        ServerMessageEvents.CHAT_MESSAGE.register((message, sender, params) -> {
            if (director != null) director.onPublicChat(sender, message.signedContent());
        });

        // Block placements are learned in BlockItemMixin, after a placement actually succeeds.

        CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) ->
                UnderstudyCommands.register(dispatcher));

        // Roles and heard ledger for learned chat lines (after the Director's own listeners).
        Speech.registerEvents();

        LOG.info("Understudy loaded. The cast is assembling.");
    }
}
