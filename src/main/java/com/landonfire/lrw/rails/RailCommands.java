package com.landonfire.lrw.rails;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.DoubleArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

import java.util.List;
import java.util.Locale;

/**
 * Comandi dei binari veloci (come /netro in NETro):
 * /lrw tachimetro                          – accende/spegne il tachimetro (tutti)
 * /lrw binari info                         – velocità attuali (tutti)
 * /lrw binari set <materiale> <velocita>   – cambia e salva una velocità (operatori)
 * /lrw binari ricarica                     – rilegge config/lrw_rails.json (operatori)
 */
public final class RailCommands {

    public static final String SPEEDOMETER_TAG = "lrw_speedometer_disabled";

    private static final SuggestionProvider<CommandSourceStack> TIER_SUGGESTIONS = (context, builder) ->
            SharedSuggestionProvider.suggest(List.of("copper", "emerald", "diamond", "netherite"), builder);

    private RailCommands() {}

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal("lrw")
                .then(Commands.literal("tachimetro")
                        .executes(context -> {
                            ServerPlayer player = context.getSource().getPlayerOrException();
                            var data = player.getPersistentData();
                            boolean disabled = data.getBooleanOr(SPEEDOMETER_TAG, false);
                            data.putBoolean(SPEEDOMETER_TAG, !disabled);
                            player.sendSystemMessage(Component.translatable(disabled
                                    ? "command.lrw.speedometer.enabled" : "command.lrw.speedometer.disabled"), false);
                            return 1;
                        }))
                .then(Commands.literal("binari")
                        .then(Commands.literal("info")
                                .executes(context -> {
                                    context.getSource().sendSuccess(() -> Component.translatable("command.lrw.info",
                                            fmt(LrwRailConfig.DATA.copper_speed), fmt(LrwRailConfig.DATA.emerald_speed),
                                            fmt(LrwRailConfig.DATA.diamond_speed), fmt(LrwRailConfig.DATA.netherite_speed)), false);
                                    return 1;
                                }))
                        .then(Commands.literal("ricarica")
                                .requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
                                .executes(context -> {
                                    LrwRailConfig.load();
                                    context.getSource().sendSuccess(() -> Component.translatable("command.lrw.reload"), true);
                                    return 1;
                                }))
                        .then(Commands.literal("set")
                                .requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
                                .then(Commands.argument("materiale", StringArgumentType.word())
                                        .suggests(TIER_SUGGESTIONS)
                                        .then(Commands.argument("velocita", DoubleArgumentType.doubleArg(0.1, 10.0))
                                                .executes(context -> {
                                                    String tier = StringArgumentType.getString(context, "materiale").toLowerCase(Locale.ROOT);
                                                    double speed = DoubleArgumentType.getDouble(context, "velocita");
                                                    switch (tier) {
                                                        case "copper" -> LrwRailConfig.DATA.copper_speed = speed;
                                                        case "emerald" -> LrwRailConfig.DATA.emerald_speed = speed;
                                                        case "diamond" -> LrwRailConfig.DATA.diamond_speed = speed;
                                                        case "netherite" -> LrwRailConfig.DATA.netherite_speed = speed;
                                                        default -> {
                                                            context.getSource().sendFailure(Component.translatable("command.lrw.set.invalid"));
                                                            return 0;
                                                        }
                                                    }
                                                    LrwRailConfig.save();
                                                    context.getSource().sendSuccess(() -> Component.translatable(
                                                            "command.lrw.set.success", tier, fmt(speed)), true);
                                                    return 1;
                                                }))))));
    }

    private static String fmt(double v) {
        return String.format(Locale.ROOT, "%.2f", v);
    }
}
