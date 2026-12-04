package dev.understudy.dues;

import static net.minecraft.commands.Commands.*;

import com.mojang.brigadier.CommandDispatcher;
import dev.understudy.UnderstudyMod;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.Component;

public final class DuesCommands {
    private DuesCommands() {}
    public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        var dues =
            literal("dues")
                .executes(c -> reply(c.getSource(), active().read(c.getSource().getPlayerOrException(), true)))
                .then(literal("reroll").executes(c -> issue(c.getSource(), c.getSource().getPlayerOrException(), true)))
                .then(argument("player", EntityArgument.player())
                        .requires(s -> s.permissions().hasPermission(net.minecraft.server.permissions.Permissions.COMMANDS_GAMEMASTER))
                        .executes(
                            c -> reply(c.getSource(), active().read(EntityArgument.getPlayer(c, "player"), false))));
        var betrayal = literal("betrayal").requires(s -> s.permissions().hasPermission(net.minecraft.server.permissions.Permissions.COMMANDS_GAMEMASTER));
        for (boolean value : new boolean[] {true, false}) {
            String option = value ? "on" : "off";
            dues.then(literal(option)
                    .requires(s -> s.permissions().hasPermission(net.minecraft.server.permissions.Permissions.COMMANDS_GAMEMASTER))
                    .executes(c -> reply(c.getSource(), active().setting(false, value))));
            betrayal.then(literal(option).executes(c -> reply(c.getSource(), active().setting(true, value))));
        }
        dispatcher.register(literal("understudy")
                .then(dues.then(betrayal))
                .then(literal("cue")
                        .requires(s -> s.permissions().hasPermission(net.minecraft.server.permissions.Permissions.COMMANDS_GAMEMASTER))
                        .then(literal("dues").then(argument("player", EntityArgument.player())
                                .executes(c -> issue(c.getSource(), EntityArgument.getPlayer(c, "player"), false))))));
    }
    private static int issue(
        CommandSourceStack source, net.minecraft.server.level.ServerPlayer player, boolean reroll) {
        String message = active().issue(player, reroll);
        if (message.equals("A private task was issued."))
            return reply(source, message);
        source.sendFailure(Component.literal(message));
        return 0;
    }
    private static Dues active() {
        return UnderstudyMod.director().dues();
    }
    private static int reply(CommandSourceStack source, String text) {
        source.sendSuccess(() -> Component.literal(text), false);
        return 1;
    }
}
