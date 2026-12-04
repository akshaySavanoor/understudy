package dev.understudy.director;

import dev.understudy.UnderstudyMod;
import dev.understudy.data.CastMember;
import dev.understudy.data.PlaybillEntry;
import dev.understudy.data.Season;
import dev.understudy.data.UnderstudyData;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSetSubtitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitlesAnimationPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.storage.LevelResource;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * The show around the scares: a title card at nightfall, "Previously on..." when you join (with a promise about
 * tonight that it keeps), and an event log with real timestamps for whoever edits the video.
 */
public final class Programme {
    private static final String[] ACTS = {"ACT I", "ACT II", "ACT III", "ACT IV"};
    private static final long RECAP_EVERY_MILLIS = 30L * 60 * 1000;

    private final Director director;
    private final RandomSource random = RandomSource.create();
    private final Map<UUID, Long> lastRecap = new HashMap<>();

    Programme(Director director) {
        this.director = director;
    }

    /** Which act the story is in: rehearsals, performances, danger, and (after the first Unmasking) act IV. */
    String act() {
        Season.Stage stage = director.stage();
        if (stage == Season.Stage.DANGEROUS && director.data().season.unmaskings > 0) return ACTS[3];
        return ACTS[stage.ordinal()];
    }

    /** Once per night, a title card for everyone online. */
    void nightfall(long night) {
        UnderstudyData data = director.data();
        if (data.lastTitledNight >= night || director.unmaskingActive()) return;
        data.lastTitledNight = night;
        data.setDirty();
        String act = act();
        String sub = "Night " + (night + 1);
        for (ServerPlayer p : director.server().getPlayerList().getPlayers()) {
            if (!Stagecraft.vulnerable(p)) continue;
            p.connection.send(new ClientboundSetTitlesAnimationPacket(30, 70, 30));
            p.connection.send(new ClientboundSetSubtitleTextPacket(Component.literal(sub).withStyle(ChatFormatting.GRAY)));
            p.connection.send(new ClientboundSetTitleTextPacket(Component.literal(act).withStyle(ChatFormatting.DARK_RED)));
            Stagecraft.soundFor(p, SoundEvents.BELL_BLOCK, SoundSource.MASTER, p.position(), 0.5F, 0.5F);
        }
        log(act + ", night " + (night + 1) + " begins");
    }

    // ---------------------------------------------------------------- Previously on...

    void onJoin(ServerPlayer player) {
        if (!director.running() || !Stagecraft.vulnerable(player)) return;
        UUID id = player.getUUID();
        long now = System.currentTimeMillis();
        if (now - lastRecap.getOrDefault(id, 0L) < RECAP_EVERY_MILLIS) return;
        CastMember me = director.data().cast.get(id);
        if (me == null || !me.isCast()) return;
        lastRecap.put(id, now);
        director.schedule(140, () -> {
            ServerPlayer p = director.server().getPlayerList().getPlayer(id);
            if (p != null && Stagecraft.vulnerable(p)) recap(p);
        });
    }

    private void recap(ServerPlayer p) {
        UnderstudyData data = director.data();
        List<String> lines = new ArrayList<>();
        List<PlaybillEntry> bill = data.playbill;
        for (int i = bill.size() - 1; i >= 0 && lines.size() < 2; i--) {
            String line = vague(bill.get(i));
            if (line != null && !lines.contains(line)) lines.add(0, line);
        }
        CastMember hook = director.stage() == Season.Stage.REHEARSAL ? null : nextRole(p.getUUID());
        if (lines.isEmpty() && hook == null) return;
        p.sendSystemMessage(Component.literal("Previously on Understudy...").withStyle(ChatFormatting.DARK_RED, ChatFormatting.ITALIC));
        for (String l : lines) p.sendSystemMessage(Component.literal("  " + l).withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC));
        if (hook != null) {
            p.sendSystemMessage(Component.literal("Tonight it plays: ").withStyle(ChatFormatting.DARK_GRAY, ChatFormatting.ITALIC)
                    .append(Component.literal(hook.name).withStyle(ChatFormatting.RED, ChatFormatting.ITALIC)));
        }
    }

    /** One line, no spoilers: who it was, who saw. Private scenes stay private. */
    @Nullable
    private static String vague(PlaybillEntry e) {
        if (e.exit().startsWith("only ")) return null;
        if ("nobody".equals(e.castName())) {
            return e.witnesses().isEmpty() ? null : String.join(" and ", e.witnesses()) + " had a long night.";
        }
        if (e.witnesses().isEmpty()) return "It played " + e.castName() + ". Nobody noticed.";
        return "It played " + e.castName() + ". " + String.join(" and ", e.witnesses()) + " saw.";
    }

    /** The promised next part: kept until it's played. Someone absent it has learned enough about. */
    @Nullable
    private CastMember nextRole(UUID joining) {
        UnderstudyData data = director.data();
        CastMember current = data.nextRole == null ? null : data.cast.get(data.nextRole);
        if (current != null && current.isCast()) return current;
        List<CastMember> options = new ArrayList<>();
        for (CastMember m : data.cast.values()) {
            if (m.isCast() && !m.id.equals(joining) && m.samples >= data.intensity.minSamples
                    && director.server().getPlayerList().getPlayer(m.id) == null) options.add(m);
        }
        if (options.isEmpty()) return null;
        CastMember pick = options.get(random.nextInt(options.size()));
        data.nextRole = pick.id;
        data.setDirty();
        return pick;
    }

    // ---------------------------------------------------------------- event log

    /** {@code <world>/understudy/events.log}: real time, game day, what happened. For editing the video. */
    void log(String what) {
        try {
            Path file = director.server().getWorldPath(LevelResource.ROOT).resolve("understudy").resolve("events.log");
            Files.createDirectories(file.getParent());
            long day = director.server().overworld().getOverworldClockTime() / 24000L + 1;
            String line = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss").format(new Date()) + "  day " + day + "  " + what + "\n";
            Files.writeString(file, line, StandardCharsets.UTF_8, StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        } catch (IOException e) {
            UnderstudyMod.LOG.warn("Couldn't write the event log", e);
        }
    }

    void onPlaybill(PlaybillEntry e) {
        StringBuilder b = new StringBuilder();
        if (!"nobody".equals(e.castName())) b.append("[").append(e.castName()).append("] ");
        b.append(e.exit());
        if (!e.witnesses().isEmpty()) b.append("  (seen by ").append(String.join(", ", e.witnesses())).append(")");
        if (!e.lines().isEmpty()) b.append("  said: \"").append(String.join("\" / \"", e.lines())).append('"');
        log(b.toString());
    }

    void onPlayerLeft(UUID id) {
        // lastRecap stays: rejoining quickly shouldn't replay the recap.
    }
}
