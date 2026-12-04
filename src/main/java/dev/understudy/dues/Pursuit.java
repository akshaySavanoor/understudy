package dev.understudy.dues;

import dev.understudy.data.Danger;
import dev.understudy.director.Director;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.NeutralMob;
import net.minecraft.world.entity.animal.Bee;
import net.minecraft.world.entity.animal.Wolf;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.entity.monster.piglin.Piglin;

/** Briefly redirect idle local mobs. Revoke the target on a safety/setting change, logout or shutdown. */
final class Pursuit {
    private record Chase(Mob mob, ServerPlayer target, long end, boolean lethal) {}
    private final Map<UUID, Chase> active = new HashMap<>();
    private final Director director;
    Pursuit(Director director) {
        this.director = director;
    }

    Mob start(ServerPlayer player, boolean includeWildlife, boolean lethal) {
        var level = player.serverLevel();
        var mobs = level.getEntitiesOfClass(Mob.class, player.getBoundingBox().inflate(24),
            m
            -> (m instanceof Zombie
                   || includeWildlife
                       && (m instanceof Bee || m instanceof Wolf w && !w.isTame() || m instanceof Piglin))
                && !m.isBaby() && m.getTarget() == null && !(m instanceof NeutralMob neutral && neutral.isAngry())
                && !LostProperty.protectedAt(director, level, m.blockPosition()));
        if (mobs.isEmpty())
            return null;
        Mob mob = mobs.get(player.getRandom().nextInt(mobs.size()));
        active.put(mob.getUUID(), new Chase(mob, player, level.getGameTime() + 160, lethal));
        mob.setTarget(player);
        mob.getNavigation().moveTo(player, 1.15);
        return mob;
    }
    boolean allow(LivingEntity entity, DamageSource source, float damage) {
        if (!(source.getEntity() instanceof Mob mob))
            return true;
        Chase chase = active.get(mob.getUUID());
        if (chase == null)
            return true;
        if (entity != chase.target || !valid(chase))
            return false;
        if (chase.lethal && director.data().season.lethalTraps(director.danger()))
            return true;
        // A controlled hit has no knockback, fire or secondary venom and leaves four hearts.
        if (entity.getHealth() > 8)
            entity.setHealth(Math.max(8, entity.getHealth() - damage));
        finish(chase);
        active.remove(mob.getUUID());
        return false;
    }
    private boolean valid(Chase c) {
        return director.data().enabled && director.data().dues.enabled && director.danger() != Danger.OFF
            && !director.unmaskingActive() && c.mob.isAlive() && c.target.isAlive() && !c.target.hasDisconnected()
            && c.target.level() == c.mob.level() && c.target.level().getGameTime() < c.end
            && !LostProperty.protectedAt(director, c.target.serverLevel(), c.target.blockPosition())
            && !LostProperty.protectedAt(director, c.target.serverLevel(), c.mob.blockPosition());
    }
    void tick() {
        Iterator<Chase> iter = active.values().iterator();
        while (iter.hasNext()) {
            var c = iter.next();
            if (!valid(c)) {
                finish(c);
                iter.remove();
            }
        }
    }
    private void finish(Chase c) {
        if (c.mob.getTarget() == c.target)
            c.mob.setTarget(null);
        c.mob.getNavigation().stop();
        if (c.mob instanceof NeutralMob n && c.target.getUUID().equals(n.getPersistentAngerTarget()))
            n.stopBeingAngry();
    }
    void clear() {
        active.values().forEach(this::finish);
        active.clear();
    }
}
