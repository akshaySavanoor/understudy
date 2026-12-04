package dev.understudy.speech;

import java.util.UUID;

/**
 * One player as the server thread last saw them. Immutable, so a map of these can be handed to Simple Voice Chat's
 * thread as a snapshot. Times are {@link System#currentTimeMillis()}, {@link RoleRules#NEVER} for never.
 */
public record Presence(UUID id, String dimension, double x, double y, double z,
                       long joinedAt, long lastHurt, boolean hostileNear, float health) {

    public double distanceTo(Presence other) {
        double dx = x - other.x, dy = y - other.y, dz = z - other.z;
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }
}
