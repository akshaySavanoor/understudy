package dev.understudy.director;

import dev.understudy.data.CastMember;
import dev.understudy.entity.UnderstudyEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/** One Stand-In performance: the Understudy playing an offline cast member. */
final class Performance {
    final CastMember member;
    final ServerLevel level;
    final UnderstudyEntity body;
    final long startTick;
    final int durationTicks;
    int latency;
    final List<BlockPos> route;
    final BlockPos buildSite;
    final Set<String> witnesses = new LinkedHashSet<>();
    final List<String> said = new ArrayList<>();
    int linesLeft;
    long nextLineTick;
    int repliesLeft = 3;
    long nextRouteTick;
    int blocksPlaced;
    boolean evidenceDone;
    /** Act IV: this performance ends in the true-form reveal instead of quietly logging off. */
    boolean finale;
    /** The real player is online (finale only): no fake join/leave or tab row, so two of them can be seen at once. */
    boolean memberOnline;
    /** Covering for a friend who is online but away (AFK, far, another dimension): ends when they come back. */
    boolean coveringAway;
    boolean revealed;
    long revealTick;
    /** The borrowed name already "left the game" at the reveal. */
    boolean identityDropped;
    String revealCause = "";
    /** Act IV with danger on: the hunt that replaces the bow. */
    @org.jetbrains.annotations.Nullable Hunt hunt;
    /** What the Stand-In got up to (moved chests, opened doors), for the Playbill. */
    final List<String> mischief = new ArrayList<>();

    Performance(CastMember member, ServerLevel level, UnderstudyEntity body, long startTick, int durationTicks,
                int latency, List<BlockPos> route, BlockPos buildSite) {
        this.member = member;
        this.level = level;
        this.body = body;
        this.startTick = startTick;
        this.durationTicks = durationTicks;
        this.latency = latency;
        this.route = route;
        this.buildSite = buildSite;
    }
}
