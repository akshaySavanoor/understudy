package dev.understudy.director;

import dev.understudy.UnderstudyMod;
import dev.understudy.data.CastMember;
import dev.understudy.speech.ChatLines;
import dev.understudy.speech.ChatStyle;
import dev.understudy.speech.LineRole;
import dev.understudy.speech.RoleRules;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.message.v1.ServerMessageEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Enemy;
import org.jetbrains.annotations.Nullable;

import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.random.RandomGenerator;

/**
 * Context-aware chat: gives every learned line a role from what was happening (join, chat, damage, hostiles, health),
 * keeps the heard ledger, and picks what a cast member "says" so nobody gets the same replay twice.
 */
public final class Speech {
    private static final Map<UUID, Long> joined = new HashMap<>();
    private static final Map<UUID, Long> lastHurt = new HashMap<>();
    private static final Map<UUID, Long> lastChat = new HashMap<>();
    private static final RandomGenerator random = new java.util.Random();

    private Speech() {}

    /** Called once from the mod initializer. */
    public static void registerEvents() {
        ServerLifecycleEvents.SERVER_STARTED.register(server -> reset());
        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) ->
                joined.put(handler.getPlayer().getUUID(), System.currentTimeMillis()));
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
            UUID id = handler.getPlayer().getUUID();
            joined.remove(id);
            lastHurt.remove(id);
            lastChat.remove(id);
        });
        ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, base, taken, blocked) -> {
            if (entity instanceof ServerPlayer && taken > 0) lastHurt.put(entity.getUUID(), System.currentTimeMillis());
        });
        // Registered after the Director's own listener: a line's role only looks at other players' chat anyway.
        ServerMessageEvents.CHAT_MESSAGE.register((message, sender, params) ->
                lastChat.put(sender.getUUID(), System.currentTimeMillis()));
    }

    private static void reset() {
        joined.clear();
        lastHurt.clear();
        lastChat.clear();
    }

    private static boolean hostileNear(ServerPlayer p) {
        double r = RoleRules.HOSTILE_RANGE;
        return !p.level().getEntitiesOfClass(Mob.class, p.getBoundingBox().inflate(r),
                e -> e instanceof Enemy && e.isAlive() && e.distanceTo(p) <= r).isEmpty();
    }

    // ---------------------------------------------------------------- roles

    /** The role of a chat line {@code sender} is sending right now. */
    public static LineRole chatRole(ServerPlayer sender) {
        long now = System.currentTimeMillis();
        long lastOther = RoleRules.NEVER;
        for (Map.Entry<UUID, Long> e : lastChat.entrySet()) {
            if (!e.getKey().equals(sender.getUUID()) && e.getValue() > lastOther) lastOther = e.getValue();
        }
        return RoleRules.infer(new RoleRules.Moment(now, joined.getOrDefault(sender.getUUID(), RoleRules.NEVER), lastOther,
                lastHurt.getOrDefault(sender.getUUID(), RoleRules.NEVER), hostileNear(sender), sender.getHealth()));
    }

    /** Learns a public chat line with its role, heard by everyone online right now. */
    public static void learn(CastMember member, ServerPlayer sender, String line) {
        Set<UUID> heard = new HashSet<>();
        for (ServerPlayer p : sender.server.getPlayerList().getPlayers()) heard.add(p.getUUID());
        member.addLine(line, chatRole(sender), heard);
    }

    /** A whisper answers the viewer if they chatted in the last 10 s. */
    public static LineRole whisperRole(ServerPlayer viewer) {
        Long t = lastChat.get(viewer.getUUID());
        return t != null && RoleRules.within(System.currentTimeMillis(), t, RoleRules.WHISPER_ANSWER_MILLIS)
                ? LineRole.ANSWER : LineRole.GENERAL;
    }

    /** A Stand-In's first words after its fake join are a greeting. */
    static LineRole standInRole(Performance s) {
        return !s.memberOnline && s.said.isEmpty() ? LineRole.GREETING : LineRole.GENERAL;
    }

    /** 0-3: how wrong replays sound right now. */
    public static int storyStage(Director director) {
        return RoleRules.storyStage(director.stage(), director.data().season.rage, director.huntActive());
    }

    // ---------------------------------------------------------------- chat

    @Nullable
    public static String line(Director director, CastMember member, ServerPlayer listener, LineRole role) {
        return line(director, member, List.of(listener), role);
    }

    /**
     * What {@code member} says to these listeners (everyone who will see it): their own line nobody listening has seen,
     * or a template in their style, or (last resort) a line nobody listening has had replayed. Records the replay and
     * applies story-stage corruption.
     * @return the text, or null to stay silent
     */
    @Nullable
    public static String line(Director director, CastMember member, Collection<ServerPlayer> listeners, LineRole role) {
        if (!member.chatConsent) return null;
        Map<UUID, String> who = new LinkedHashMap<>();
        for (ServerPlayer p : listeners) {
            if (!p.getUUID().equals(member.id)) who.put(p.getUUID(), p.getGameProfile().getName());
        }
        // A scene that plays you to yourself (solo, or "two of you"): you are the audience.
        if (who.isEmpty()) {
            for (ServerPlayer p : listeners) who.put(p.getUUID(), p.getGameProfile().getName());
        }
        if (who.isEmpty()) return null;
        Set<String> names = new HashSet<>();
        for (CastMember m : director.data().cast.values()) names.add(m.name);
        for (ServerPlayer p : director.server().getPlayerList().getPlayers()) names.add(p.getGameProfile().getName());

        List<ChatLines.Line> lines = member.chatLines();
        // Calls already used by older lures count as replayed.
        for (ChatLines.Line l : lines) {
            if (l.role() != LineRole.CALL) continue;
            for (UUID id : who.keySet()) if (director.data().lureUsed(id, l.text())) l.ledger().played.add(id);
        }
        ChatLines.Choice choice = ChatLines.choose(lines, who, role, names, member.name,
                (text, id) -> member.templatePlayedTo(text, id) || director.data().lureUsed(id, text), random);
        if (choice == null) return null;
        member.markPlayed(choice.text(), who.keySet());
        director.data().setDirty();
        return ChatStyle.corrupt(choice.text(), choice.addressed(), storyStage(director),
                ChatStyle.habits(member.lines, names), random);
    }
}
