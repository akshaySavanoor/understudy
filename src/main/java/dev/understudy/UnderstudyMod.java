package dev.understudy;

import dev.understudy.command.UnderstudyCommands;
import dev.understudy.director.Director;
import dev.understudy.director.Speech;
import dev.understudy.entity.UnderstudyEntity;
import dev.understudy.item.SpotlightItem;
import net.fabricmc.fabric.api.itemgroup.v1.ItemGroupEvents;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import dev.understudy.net.FakeChatPayload;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.entity.event.v1.EntitySleepEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerEntityWorldChangeEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.player.AttackBlockCallback;
import net.fabricmc.fabric.api.event.player.AttackEntityCallback;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.message.v1.ServerMessageEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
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
                    .build("understudy"));

    public static final Item SPOTLIGHT = Registry.register(BuiltInRegistries.ITEM, id("spotlight"),
            new SpotlightItem(new Item.Properties().stacksTo(1)));

    @Nullable
    private static Director director;

    public static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(MOD_ID, path);
    }

    /** The director for the running server, or null when no server is running. */
    @Nullable
    public static Director director() {
        return director;
    }

    @Override
    public void onInitialize() {
        FabricDefaultAttributeRegistry.register(UNDERSTUDY, UnderstudyEntity.createAttributes());
        PayloadTypeRegistry.playS2C().register(FakeChatPayload.TYPE, FakeChatPayload.CODEC);
        ItemGroupEvents.modifyEntriesEvent(CreativeModeTabs.TOOLS_AND_UTILITIES).register(entries -> entries.accept(SPOTLIGHT));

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

        // Recast players (during a finale hunt) can't be read by anyone.
        ServerMessageEvents.ALLOW_CHAT_MESSAGE.register((message, sender, params) ->
                director == null || director.allowChat(sender));

        // Keeps "hurts" danger non-lethal, and turns hunt deaths into being recast when killing isn't allowed.
        ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) ->
                director == null || director.allowDamage(entity, source, amount));
        ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
            if (director != null) director.onDeath(entity);
        });
        ServerPlayerEvents.AFTER_RESPAWN.register((oldPlayer, newPlayer, alive) -> {
            if (director != null) director.onRespawn(newPlayer);
        });

        // Evidence only exists on one screen: touching it shows the real (empty) block before the client's break
        // prediction is acknowledged, otherwise the fake block comes back.
        AttackBlockCallback.EVENT.register((player, level, hand, pos, direction) -> {
            if (director != null && !level.isClientSide && player instanceof net.minecraft.server.level.ServerPlayer sp) {
                director.onTouchBlock(sp, pos);
            }
            return InteractionResult.PASS;
        });
        UseBlockCallback.EVENT.register((player, level, hand, hit) -> {
            if (director != null && !level.isClientSide && player instanceof net.minecraft.server.level.ServerPlayer sp) {
                director.onTouchBlock(sp, hit.getBlockPos());
            }
            return InteractionResult.PASS;
        });

        // Cue cards watch for a tap on the shoulder (fires with PvP off too).
        AttackEntityCallback.EVENT.register((player, level, hand, entity, hit) -> {
            if (director != null && !level.isClientSide && player instanceof net.minecraft.server.level.ServerPlayer sp
                    && entity instanceof net.minecraft.server.level.ServerPlayer victim) {
                director.onPlayerHit(sp, victim);
            }
            return InteractionResult.PASS;
        });

        ServerEntityWorldChangeEvents.AFTER_PLAYER_CHANGE_WORLD.register((player, origin, destination) -> {
            if (director != null) director.onChangedDimension(player);
        });

        // Some nights, you can't sleep.
        EntitySleepEvents.ALLOW_SLEEPING.register((player, pos) ->
                director != null && player instanceof net.minecraft.server.level.ServerPlayer sp ? director.allowSleep(sp, pos) : null);

        // Only public chat is learned. /msg, /tell and other commands never reach this event.
        ServerMessageEvents.CHAT_MESSAGE.register((message, sender, params) -> {
            if (director != null) director.onPublicChat(sender, message.signedContent());
        });

        // Block placements are learned in BlockItemMixin, after a placement actually succeeds.

        CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) ->
                UnderstudyCommands.register(dispatcher));

        // Roles and heard ledger for learned lines and voice clips (after the Director's own listeners).
        Speech.registerEvents();

        LOG.info("Understudy loaded. The cast is assembling.");
    }
}
