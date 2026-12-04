package dev.understudy.command;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.BoolArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import dev.understudy.UnderstudyMod;
import dev.understudy.data.CastMember;
import dev.understudy.data.Danger;
import dev.understudy.data.Intensity;
import dev.understudy.data.Season;
import dev.understudy.data.PlaybillBook;
import dev.understudy.data.UnderstudyData;
import dev.understudy.director.Director;
import dev.understudy.director.SplitCast;
import dev.understudy.director.Traps;
import dev.understudy.voice.Voice;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.Filterable;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.WrittenBookContent;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.List;
import java.util.Optional;

import static net.minecraft.commands.Commands.argument;
import static net.minecraft.commands.Commands.literal;

/**
 * /understudy consent|forget|status are for every player.
 * cue/playbill/intensity/enabled are operator-only "stage manager" tools; their feedback is
 * shown only to whoever ran them, so a creator can cue scares without tipping off friends.
 */
public final class UnderstudyCommands {
    private UnderstudyCommands() {}

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(literal("understudy")
                .then(literal("consent")
                        .then(literal("all").executes(c -> consent(c, true, true)))
                        .then(literal("habits").executes(c -> consent(c, false, true)))
                        .then(literal("none").executes(c -> consent(c, false, false)))
                        .then(literal("voice")
                                .then(literal("on").executes(c -> voice(c, true)))
                                .then(literal("off").executes(c -> voice(c, false)))
                                .then(literal("self").executes(UnderstudyCommands::voiceSelf))))
                .then(literal("forget").then(literal("me").executes(UnderstudyCommands::forget)))
                .then(literal("cues")
                        .then(literal("on").executes(c -> cues(c, true)))
                        .then(literal("off").executes(c -> cues(c, false))))
                .then(literal("card").executes(c -> result(c, director(c).cues().reread(c.getSource().getPlayerOrException()), "The card is open."))
                        .then(literal("choose").then(argument("name", StringArgumentType.word())
                                .executes(c -> result(c, director(c).cues().choose(c.getSource().getPlayerOrException(),
                                        StringArgumentType.getString(c, "name")), "So be it. It goes after "
                                        + StringArgumentType.getString(c, "name") + " next.")))))
                .then(literal("status").executes(UnderstudyCommands::status))
                .then(literal("cue").requires(s -> s.hasPermission(2))
                        .then(literal("standin").then(argument("cast", StringArgumentType.word())
                                .suggests((c, b) -> SharedSuggestionProvider.suggest(
                                        director(c).data().cast.values().stream().filter(CastMember::isCast).map(m -> m.name), b))
                                .executes(UnderstudyCommands::cueStandIn)))
                        .then(literal("scene").then(argument("viewer", EntityArgument.player())
                                .then(argument("cast", StringArgumentType.word())
                                        .suggests((c, b) -> SharedSuggestionProvider.suggest(
                                                director(c).data().cast.values().stream().filter(CastMember::isCast).map(m -> m.name), b))
                                        .executes(c -> cueScene(c, null))
                                        .then(argument("kind", StringArgumentType.word())
                                                .suggests((c, b) -> SharedSuggestionProvider.suggest(
                                                        Arrays.stream(SplitCast.Kind.values()).map(SplitCast.Kind::id), b))
                                                .executes(c -> cueScene(c, StringArgumentType.getString(c, "kind")))))))
                        .then(literal("curtain").then(argument("cast", StringArgumentType.word())
                                .suggests((c, b) -> SharedSuggestionProvider.suggest(
                                        director(c).data().cast.values().stream().filter(CastMember::isCast).map(m -> m.name), b))
                                .executes(UnderstudyCommands::cueCurtain)))
                        .then(literal("trap").then(argument("target", EntityArgument.player())
                                .then(argument("kind", StringArgumentType.word())
                                        .suggests((c, b) -> SharedSuggestionProvider.suggest(
                                                Arrays.stream(Traps.Kind.values()).map(Traps.Kind::id), b))
                                        .executes(UnderstudyCommands::cueTrap))))
                        .then(literal("lure").then(argument("target", EntityArgument.player())
                                .then(argument("cast", StringArgumentType.word())
                                        .suggests((c, b) -> SharedSuggestionProvider.suggest(
                                                director(c).data().cast.values().stream().filter(CastMember::isCast).map(m -> m.name), b))
                                        .executes(UnderstudyCommands::cueLure))))
                        .then(literal("haunt").then(argument("target", EntityArgument.player())
                                .then(argument("scare", StringArgumentType.word())
                                        .suggests((c, b) -> SharedSuggestionProvider.suggest(Director.scareIds(), b))
                                        .executes(c -> result(c, director(c).cueScare(EntityArgument.getPlayer(c, "target"),
                                                StringArgumentType.getString(c, "scare")), "Cued, only for "
                                                + EntityArgument.getPlayer(c, "target").getGameProfile().getName() + ".")))))
                        .then(literal("bed").then(argument("target", EntityArgument.player())
                                .then(argument("kind", StringArgumentType.word())
                                        .suggests((c, b) -> SharedSuggestionProvider.suggest(Director.bedIds(), b))
                                        .executes(c -> {
                                            String kind = StringArgumentType.getString(c, "kind");
                                            String name = EntityArgument.getPlayer(c, "target").getGameProfile().getName();
                                            return result(c, director(c).cueBed(EntityArgument.getPlayer(c, "target"), kind),
                                                    kind.equalsIgnoreCase("steal") ? name + "'s bed is gone. Check the Playbill for where it went."
                                                            : "The next time " + name + " tries to sleep at night: " + kind + ".");
                                        }))))
                        .then(literal("comedy").then(argument("target", EntityArgument.player())
                                .executes(c -> result(c, director(c).cueComedy(EntityArgument.getPlayer(c, "target")), "Encore."))))
                        .then(literal("dare").then(argument("target", EntityArgument.player())
                                .executes(c -> result(c, director(c).cues().dare(EntityArgument.getPlayer(c, "target"), null),
                                        "Cue written for " + EntityArgument.getPlayer(c, "target").getGameProfile().getName() + "."))
                                .then(argument("kind", StringArgumentType.word())
                                        .suggests((c, b) -> SharedSuggestionProvider.suggest(dev.understudy.director.Cues.kindIds(), b))
                                        .executes(c -> result(c, director(c).cues().dare(EntityArgument.getPlayer(c, "target"),
                                                StringArgumentType.getString(c, "kind")), "Cue written for "
                                                + EntityArgument.getPlayer(c, "target").getGameProfile().getName() + ".")))))
                        .then(literal("echo").then(argument("target", EntityArgument.player())
                                .executes(c -> result(c, director(c).cueEcho(EntityArgument.getPlayer(c, "target")),
                                        "Their footsteps will follow them for a while."))))
                        .then(literal("end").executes(c -> {
                            director(c).splitCast().end("cut by stage manager");
                            director(c).cues().cancelAll();
                            director(c).endShow("cut by stage manager");
                            c.getSource().sendSuccess(() -> Component.literal("Curtain."), false);
                            return 1;
                        })))
                .then(literal("playbill").requires(s -> s.hasPermission(2)).executes(UnderstudyCommands::playbill))
                .then(literal("dread").requires(s -> s.hasPermission(2))
                        .executes(c -> {
                            Director d = director(c);
                            List<String> lines = d.server().getPlayerList().getPlayers().stream().map(d::describeTension).toList();
                            c.getSource().sendSuccess(() -> Component.literal(lines.isEmpty() ? "Nobody is online." : String.join("\n", lines)), false);
                            return 1;
                        })
                        .then(argument("target", EntityArgument.player()).executes(c -> {
                            String line = director(c).describeTension(EntityArgument.getPlayer(c, "target"));
                            c.getSource().sendSuccess(() -> Component.literal(line), false);
                            return 1;
                        })))
                .then(literal("intensity").requires(s -> s.hasPermission(2))
                        .then(argument("level", StringArgumentType.word())
                                .suggests((c, b) -> SharedSuggestionProvider.suggest(
                                        Arrays.stream(Intensity.values()).map(Intensity::id), b))
                                .executes(UnderstudyCommands::intensity)))
                .then(literal("danger").requires(s -> s.hasPermission(2))
                        .then(argument("level", StringArgumentType.word())
                                .suggests((c, b) -> SharedSuggestionProvider.suggest(Arrays.stream(Danger.values()).map(Danger::id), b))
                                .executes(UnderstudyCommands::danger)))
                .then(literal("rounds").requires(s -> s.hasPermission(2))
                        .then(argument("count", IntegerArgumentType.integer(1, 20)).executes(c -> {
                            UnderstudyData data = director(c).data();
                            data.rounds = IntegerArgumentType.getInteger(c, "count");
                            data.setDirty();
                            c.getSource().sendSuccess(() -> Component.literal("The true ending comes after " + data.rounds
                                    + " finale win(s)" + (data.endless ? " (but endless mode is on)." : ".")), false);
                            return 1;
                        })))
                .then(literal("fairplay").requires(s -> s.hasPermission(2))
                        .then(argument("value", BoolArgumentType.bool()).executes(c -> {
                            UnderstudyData data = director(c).data();
                            data.fairPlay = BoolArgumentType.getBool(c, "value");
                            data.setDirty();
                            c.getSource().sendSuccess(() -> Component.literal(data.fairPlay
                                    ? "Minimap fair play on: Xaero's radar and cave mode are switched off for players who join."
                                    : "Minimap fair play off (players already online keep it until they rejoin)."), false);
                            return 1;
                        })))
                .then(literal("endless").requires(s -> s.hasPermission(2))
                        .then(argument("value", BoolArgumentType.bool()).executes(c -> {
                            UnderstudyData data = director(c).data();
                            data.endless = BoolArgumentType.getBool(c, "value");
                            data.setDirty();
                            c.getSource().sendSuccess(() -> Component.literal(data.endless
                                    ? "Endless: it never leaves, and comes back stronger every round."
                                    : "Endless off: the true ending comes after " + data.rounds + " finale win(s)."), false);
                            return 1;
                        })))
                .then(literal("reset").requires(s -> s.hasPermission(2)).executes(c -> {
                    director(c).resetStory();
                    c.getSource().sendSuccess(() -> Component.literal("The story starts again from round 1 (what it learned about the cast is kept)."), false);
                    return 1;
                }))
                .then(literal("season").requires(s -> s.hasPermission(2)).executes(UnderstudyCommands::season))
                .then(literal("enabled").requires(s -> s.hasPermission(2))
                        .then(argument("value", BoolArgumentType.bool()).executes(c -> {
                            UnderstudyData data = director(c).data();
                            data.enabled = BoolArgumentType.getBool(c, "value");
                            data.setDirty();
                            c.getSource().sendSuccess(() -> Component.literal("Understudy " + (data.enabled ? "enabled." : "disabled.")), false);
                            return 1;
                        }))));
    }

    private static Director director(CommandContext<CommandSourceStack> c) {
        Director d = UnderstudyMod.director();
        if (d == null) throw new IllegalStateException("Understudy is not running");
        return d;
    }

    private static int consent(CommandContext<CommandSourceStack> c, boolean chat, boolean habits) throws CommandSyntaxException {
        ServerPlayer player = c.getSource().getPlayerOrException();
        director(c).setConsent(player, chat, habits);
        String msg = habits
                ? (chat ? "You joined the cast. The Understudy will learn your chat style and habits."
                        : "You joined the cast (habits only). The Understudy will never speak as you.")
                : "You declined. Nothing about you is recorded, and the Understudy will never play you.";
        c.getSource().sendSuccess(() -> Component.literal(msg + " Change anytime: /understudy consent all|habits|none, /understudy forget me"), false);
        return 1;
    }

    private static int voice(CommandContext<CommandSourceStack> c, boolean on) throws CommandSyntaxException {
        ServerPlayer player = c.getSource().getPlayerOrException();
        boolean result = director(c).setVoiceConsent(player, on);
        if (on && result) setVoiceSelfOnly(player, false);
        String msg;
        if (on && !result) msg = "Join the cast first (/understudy consent all or habits), then allow voice.";
        else if (on) msg = (Voice.available() ? "" : "Simple Voice Chat isn't installed on this server, so nothing will be recorded yet. ")
                + "Voice allowed: the Understudy may keep up to 16 short clips of your proximity voice (never groups or whispers). /understudy consent voice off deletes them.";
        else msg = "Voice off. All stored clips of your voice were deleted.";
        c.getSource().sendSuccess(() -> Component.literal(msg), false);
        return 1;
    }

    private static int cues(CommandContext<CommandSourceStack> c, boolean on) throws CommandSyntaxException {
        director(c).cues().setOptOut(c.getSource().getPlayerOrException().getUUID(), !on);
        c.getSource().sendSuccess(() -> Component.literal(on ? "You may get cues." : "You won't get cues. Nobody else is told."), false);
        return 1;
    }

    /** Voice on, but their clips are only ever played back to themselves. "/understudy consent voice on" undoes it. */
    private static int voiceSelf(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        ServerPlayer player = c.getSource().getPlayerOrException();
        if (!director(c).setVoiceConsent(player, true)) {
            c.getSource().sendFailure(Component.literal("Join the cast first (/understudy consent all or habits), then allow voice."));
            return 0;
        }
        setVoiceSelfOnly(player, true);
        c.getSource().sendSuccess(() -> Component.literal((Voice.available() ? "" : "Simple Voice Chat isn't installed on this server, so nothing will be recorded yet. ")
                + "Voice allowed, for your ears only: clips of your voice are only ever played back to you. "
                + "/understudy consent voice on shares them with the story, off deletes them."), false);
        return 1;
    }

    private static void setVoiceSelfOnly(ServerPlayer player, boolean selfOnly) {
        Director d = UnderstudyMod.director();
        if (d == null) return;
        CastMember m = d.data().member(player.getUUID(), player.getGameProfile().getName());
        m.voiceSelfOnly = selfOnly;
        Voice.setSelfOnly(m.id, selfOnly);
        d.data().setDirty();
    }

    private static int forget(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        ServerPlayer player = c.getSource().getPlayerOrException();
        director(c).forget(player);
        c.getSource().sendSuccess(() -> Component.literal("Everything the Understudy learned about you was deleted, and you are no longer in the cast."), false);
        return 1;
    }

    private static int status(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        ServerPlayer player = c.getSource().getPlayerOrException();
        CastMember m = director(c).data().cast.get(player.getUUID());
        if (m == null || !m.isCast()) {
            c.getSource().sendSuccess(() -> Component.literal("You are not in the cast. Nothing about you is recorded."), false);
            return 1;
        }
        int cells = m.cells.values().stream().mapToInt(java.util.Map::size).sum();
        c.getSource().sendSuccess(() -> Component.literal(String.format(
                "In the cast (chat: %s, voice: %s). Stored about you: %d chat lines, %d places, %d block types, %d build sites, %d movement samples, %d voice clips.",
                m.chatConsent ? "yes" : "no", m.voiceConsent ? "yes" : "no", m.lines.size(), cells, m.palette.size(),
                m.buildSites.size(), m.samples, Voice.CLIPS.clipCount(m.id))), false);
        return 1;
    }

    private static int cueStandIn(CommandContext<CommandSourceStack> c) {
        String name = StringArgumentType.getString(c, "cast");
        Director d = director(c);
        Optional<CastMember> member = d.data().byName(name);
        if (member.isEmpty()) {
            c.getSource().sendFailure(Component.literal("No cast member called " + name + "."));
            return 0;
        }
        String error = d.startStandIn(member.get(), true);
        if (error != null) {
            c.getSource().sendFailure(Component.literal(error));
            return 0;
        }
        c.getSource().sendSuccess(() -> Component.literal("Places, everyone. The Understudy is playing " + member.get().name + "."), false);
        return 1;
    }

    private static int cueScene(CommandContext<CommandSourceStack> c, String kindId) throws CommandSyntaxException {
        ServerPlayer viewer = EntityArgument.getPlayer(c, "viewer");
        String name = StringArgumentType.getString(c, "cast");
        Director d = director(c);
        Optional<CastMember> member = d.data().byName(name);
        if (member.isEmpty()) {
            c.getSource().sendFailure(Component.literal("No cast member called " + name + "."));
            return 0;
        }
        SplitCast.Kind kind = null;
        if (kindId != null) {
            try {
                kind = SplitCast.Kind.valueOf(kindId.toUpperCase(java.util.Locale.ROOT));
            } catch (IllegalArgumentException e) {
                c.getSource().sendFailure(Component.literal("Use watch, whisper, evidence, voice, flicker or mirror."));
                return 0;
            }
        }
        String error = d.splitCast().start(viewer, member.get(), kind, true);
        if (error != null) {
            c.getSource().sendFailure(Component.literal(error));
            return 0;
        }
        c.getSource().sendSuccess(() -> Component.literal("Scene cued: only " + viewer.getGameProfile().getName()
                + " will see " + member.get().name + "."), false);
        return 1;
    }

    private static int result(CommandContext<CommandSourceStack> c, String error, String success) {
        if (error != null) {
            c.getSource().sendFailure(Component.literal(error));
            return 0;
        }
        c.getSource().sendSuccess(() -> Component.literal(success), false);
        return 1;
    }

    private static int cueTrap(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        ServerPlayer target = EntityArgument.getPlayer(c, "target");
        String raw = StringArgumentType.getString(c, "kind");
        Traps.Kind kind;
        try {
            kind = Traps.Kind.valueOf(raw.toUpperCase(java.util.Locale.ROOT));
        } catch (IllegalArgumentException e) {
            c.getSource().sendFailure(Component.literal("Use collapse, ore, lightsout or sealed."));
            return 0;
        }
        String name = target.getGameProfile().getName();
        return result(c, director(c).cueTrap(target, kind), switch (kind) {
            case COLLAPSE -> "The floor under " + name + " is cracking.";
            case ORE -> "Diamonds only " + name + " can see are in a wall nearby. The floor in front of them is hollow.";
            case LIGHTSOUT -> "The lights around " + name + " are going out (only for them).";
            case SEALED -> "The tunnel behind " + name + " is sealed, and their lights are going out.";
        });
    }

    private static int cueLure(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        ServerPlayer target = EntityArgument.getPlayer(c, "target");
        String name = StringArgumentType.getString(c, "cast");
        Director d = director(c);
        Optional<CastMember> member = d.data().byName(name);
        if (member.isEmpty()) {
            c.getSource().sendFailure(Component.literal("No cast member called " + name + "."));
            return 0;
        }
        return result(c, d.startLure(target, member.get(), true), member.get().name + " is calling "
                + target.getGameProfile().getName() + " over to a place they often go.");
    }

    private static int danger(CommandContext<CommandSourceStack> c) {
        String raw = StringArgumentType.getString(c, "level");
        try {
            Danger level = Danger.parse(raw);
            Director d = director(c);
            d.data().danger = level;
            d.data().setDirty();
            String note = d.danger() != level ? " (in effect: " + d.danger().id() + ", because of the server's difficulty or PvP setting)" : "";
            c.getSource().sendSuccess(() -> Component.literal("Danger set to " + level.id() + note + "."), false);
            return 1;
        } catch (IllegalArgumentException e) {
            c.getSource().sendFailure(Component.literal("Use off, hurts or lethal."));
            return 0;
        }
    }

    private static int season(CommandContext<CommandSourceStack> c) {
        Director d = director(c);
        UnderstudyData data = d.data();
        Season s = data.season;
        String text = s.ended
                ? "The story is over on this world (closing night). /understudy reset starts it again."
                : String.format("Round %d of %s. Stage: %s (day %d of this round). Wins %d, losses %d, draws %d. Rage %d/%d. "
                                + "Finale after %d more performance(s). Danger: %s. Intensity: %s.",
                        s.round, data.endless ? "endless" : String.valueOf(data.rounds), d.stage().name().toLowerCase(java.util.Locale.ROOT),
                        s.daysIn(d.server().overworld().getDayTime() / 24000L), s.wins, s.losses, s.draws, s.rage, Season.MAX_RAGE,
                        Math.max(0, data.intensity.curtainAfter - data.performancesSinceCurtain), d.danger().id(), data.intensity.id());
        c.getSource().sendSuccess(() -> Component.literal(text), false);
        return 1;
    }

    private static int intensity(CommandContext<CommandSourceStack> c) {
        String raw = StringArgumentType.getString(c, "level");
        try {
            Intensity level = Intensity.parse(raw);
            UnderstudyData data = director(c).data();
            data.intensity = level;
            data.setDirty();
            c.getSource().sendSuccess(() -> Component.literal("Intensity set to " + level.id() + "."), false);
            return 1;
        } catch (IllegalArgumentException e) {
            c.getSource().sendFailure(Component.literal("Use subtle, standard or creator."));
            return 0;
        }
    }

    private static int playbill(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        ServerPlayer player = c.getSource().getPlayerOrException();
        ItemStack book = PlaybillBook.create(director(c).data());
        if (!player.getInventory().add(book)) player.drop(book, false);
        c.getSource().sendSuccess(() -> Component.literal("The Playbill is in your inventory."), false);
        return 1;
    }

    private static int cueCurtain(CommandContext<CommandSourceStack> c) {
        String name = StringArgumentType.getString(c, "cast");
        Director d = director(c);
        Optional<CastMember> member = d.data().byName(name);
        if (member.isEmpty()) {
            c.getSource().sendFailure(Component.literal("No cast member called " + name + "."));
            return 0;
        }
        String error = d.startStandIn(member.get(), true, true);
        if (error != null) {
            c.getSource().sendFailure(Component.literal(error));
            return 0;
        }
        c.getSource().sendSuccess(() -> Component.literal("Final act. The Understudy goes on as " + member.get().name
                + " and will not log off this time." + (d.danger() == Danger.OFF ? "" : " When it's found out, the hunt begins.")), false);
        return 1;
    }
}
