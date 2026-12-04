package dev.understudy.speech;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/** The heard ledger of one learned line or clip: its role, who heard the original, and who got a replay. */
public final class HeardRecord implements ReplayPicker.Candidate {
    public LineRole role;
    public final Set<UUID> heard = new HashSet<>();
    public final Set<UUID> played = new HashSet<>();

    public HeardRecord(LineRole role) {
        this.role = role;
    }

    @Override public LineRole role() { return role; }
    @Override public boolean heardBy(UUID listener) { return heard.contains(listener); }
    @Override public boolean playedTo(UUID listener) { return played.contains(listener); }
}
