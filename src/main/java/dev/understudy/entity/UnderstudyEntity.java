package dev.understudy.entity;

import dev.understudy.UnderstudyMod;
import dev.understudy.director.Director;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.OpenDoorGoal;
import net.minecraft.world.entity.ai.navigation.GroundPathNavigation;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

import java.util.Optional;
import java.util.UUID;

/**
 * The body the Understudy wears. It renders with the skin of the cast member it is playing
 * (looked up client-side from the tab list by {@link #getCastId()}).
 */
public class UnderstudyEntity extends PathfinderMob {
    // 26.x has no plain UUID serializer; an entity reference carries just the UUID, which is all this needs.
    private static final EntityDataAccessor<Optional<net.minecraft.world.entity.EntityReference<net.minecraft.world.entity.LivingEntity>>> CAST_ID =
            SynchedEntityData.defineId(UnderstudyEntity.class, EntityDataSerializers.OPTIONAL_LIVING_ENTITY_REFERENCE);
    private static final EntityDataAccessor<Boolean> TRUE_FORM =
            SynchedEntityData.defineId(UnderstudyEntity.class, EntityDataSerializers.BOOLEAN);

    /** Server-side only. When set, this body exists for exactly one player (Act III scenes). */
    @Nullable private UUID onlyVisibleTo;
    @Nullable private UUID hiddenFrom;

    public UnderstudyEntity(EntityType<? extends PathfinderMob> type, Level level) {
        super(type, level);
        setPersistenceRequired();
        if (getNavigation() instanceof GroundPathNavigation nav) {
            nav.setCanOpenDoors(true);
        }
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Mob.createMobAttributes()
                .add(Attributes.MAX_HEALTH, 20.0)
                .add(Attributes.MOVEMENT_SPEED, 0.25)
                .add(Attributes.ATTACK_DAMAGE, 4.0)
                .add(Attributes.FOLLOW_RANGE, 64.0);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(CAST_ID, Optional.empty());
        builder.define(TRUE_FORM, false);
    }

    @Override
    protected void registerGoals() {
        // Walks like a player through doors and closes them behind itself. Routes come from the Director.
        goalSelector.addGoal(1, new OpenDoorGoal(this, true));
    }

    public void setCast(UUID castId, String castName) {
        entityData.set(CAST_ID, Optional.of(net.minecraft.world.entity.EntityReference.of(castId)));
        setCustomName(Component.literal(castName));
        setCustomNameVisible(true);
    }

    public Optional<UUID> getCastId() {
        return entityData.get(CAST_ID).map(net.minecraft.world.entity.EntityReference::getUUID);
    }

    /**
     * Makes this body private to one player. Must be called before the entity is added to the level:
     * the server then never sends it to anyone else. It is also silent (no footsteps others could hear),
     * can't push anyone, and won't open doors (a door swinging on its own would be seen by everyone).
     */
    public void setOnlyVisibleTo(UUID viewer) {
        onlyVisibleTo = viewer;
        setSilent(true);
        blocksBuilding = false;   // nobody else is told it's there, so it mustn't stop them placing blocks
        if (getNavigation() instanceof GroundPathNavigation nav) nav.setCanOpenDoors(false);
    }

    /**
     * Hides this body from one player: a Stand-In covering for a friend who is online but away is never shown to
     * that friend, so the impression only works on everyone else.
     */
    public void hideFrom(UUID player) {
        hiddenFrom = player;
    }

    public boolean isPrivate() {
        return onlyVisibleTo != null;
    }

    public boolean isVisibleTo(ServerPlayer player) {
        if (hiddenFrom != null && hiddenFrom.equals(player.getUUID())) return false;
        return onlyVisibleTo == null || onlyVisibleTo.equals(player.getUUID());
    }

    /**
     * Drops the costume: a blank, faceless body a little too tall for a player, holding its script.
     * Its borrowed name disappears with the costume.
     */
    public void revealTrueForm() {
        entityData.set(TRUE_FORM, true);
        setCustomName(null);
        setCustomNameVisible(false);
        setItemSlot(net.minecraft.world.entity.EquipmentSlot.MAINHAND,
                new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.WRITABLE_BOOK));
        getNavigation().stop();
    }

    /** Puts a costume (back) on: a friend's face and name. Used by the Unmasking to keep switching faces. */
    public void wearCostume(UUID castId, String castName) {
        entityData.set(TRUE_FORM, false);
        setCast(castId, castName);
        setItemSlot(net.minecraft.world.entity.EquipmentSlot.MAINHAND, net.minecraft.world.item.ItemStack.EMPTY);
    }

    /**
     * The shared-flags value of {@code entity}, optionally with the invisible bit set. Sent to a single viewer, it
     * makes a real player invisible on that one screen (used when a real friend's face "slips").
     */
    public static SynchedEntityData.DataValue<Byte> sharedFlags(Entity entity, boolean invisible) {
        byte flags = entity.getEntityData().get(DATA_SHARED_FLAGS_ID);
        if (invisible) flags |= 1 << 5;
        return SynchedEntityData.DataValue.create(DATA_SHARED_FLAGS_ID, flags);
    }

    public boolean isTrueForm() {
        return entityData.get(TRUE_FORM);
    }

    @Override
    public boolean broadcastToPlayer(ServerPlayer player) {
        if (hiddenFrom != null && hiddenFrom.equals(player.getUUID())) return false;
        if (onlyVisibleTo == null) return super.broadcastToPlayer(player);
        return player.getUUID().equals(onlyVisibleTo);
    }

    /** A private body never presses pressure plates or trips tripwires: other players would see the door open. */
    @Override
    public boolean isIgnoringBlockTriggers() {
        return onlyVisibleTo != null || super.isIgnoringBlockTriggers();
    }

    /** ...and never sets off sculk sensors or wakes a warden. */
    @Override
    public boolean dampensVibrations() {
        return onlyVisibleTo != null || super.dampensVibrations();
    }

    /** Other players' arrows would stop in mid-air on something they can't see. */
    @Override
    public boolean canBeHitByProjectile() {
        return onlyVisibleTo == null && super.canBeHitByProjectile();
    }

    @Override
    public boolean isPushable() {
        return onlyVisibleTo == null && super.isPushable();
    }

    @Override
    protected void doPush(Entity entity) {
        if (onlyVisibleTo == null) super.doPush(entity);
    }

    /** Never written to disk: a stand-in only exists for the length of one performance. */
    @Override
    public boolean shouldBeSaved() {
        return false;
    }

    @Override
    public boolean removeWhenFarAway(double distanceToClosestPlayer) {
        return false;
    }

    @Override
    public boolean hurtServer(net.minecraft.server.level.ServerLevel level, DamageSource source, float amount) {
        // /kill and the void still remove it; the Director notices it's gone and wraps up the scene.
        if (source.is(net.minecraft.tags.DamageTypeTags.BYPASSES_INVULNERABILITY)) return super.hurtServer(level, source, amount);
        // Only a player hitting it counts as being "touched". Falls, fire, cactus and stray arrows do nothing.
        // A private body can only be touched by the one player who can see it (a friend's sweep attack doesn't count).
        if (!level().isClientSide()) {
            Director clone = UnderstudyMod.director();
            // The Unmasking's clone keeps its own health: it can only be hurt while the Spotlight has it exposed.
            if (clone != null && clone.onCloneHurt(this, source, amount)) return false;
        }
        if (!level().isClientSide() && source.getEntity() instanceof ServerPlayer attacker && isVisibleTo(attacker)) {
            Director director = UnderstudyMod.director();
            if (director != null) director.onStandInTouched(this);
        }
        return false;
    }

    @Override
    public boolean isInvulnerableTo(net.minecraft.server.level.ServerLevel level, DamageSource source) {
        return !source.is(net.minecraft.tags.DamageTypeTags.BYPASSES_INVULNERABILITY) && super.isInvulnerableTo(level, source);
    }
}
