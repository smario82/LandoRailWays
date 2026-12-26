package com.landonfire.lrw.rails;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import net.minecraft.commands.arguments.FloatArgument;
import com.landonfire.lrw.station.LrwPermissions;
import com.mojang.brigadier.CommandDispatcher;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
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

    private static final List<String> TIERS = List.of("copper", "emerald", "diamond", "netherite");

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
                                .requires(Commands.hasPermission(LrwPermissions.GAMEMASTER))
                                .executes(context -> {
                                    LrwRailConfig.load();
                                    context.getSource().sendSuccess(() -> Component.translatable("command.lrw.reload"), true);
                                    return 1;
                                }))
                        .then(setCommand())));
    }

    /**
     * /lrw binari set <copper|emerald|diamond|netherite> <velocita>
     * 26.4: gli argomenti di Brigadier e i suggerimenti a lambda mandano in crash il mondo al caricamento,
     * quindi il materiale è un literal (si completa da solo con Tab) e la velocità usa FloatArgument di vanilla.
     */
    private static LiteralArgumentBuilder<CommandSourceStack> setCommand() {
        LiteralArgumentBuilder<CommandSourceStack> set = Commands.literal("set")
                .requires(Commands.hasPermission(LrwPermissions.GAMEMASTER));
        for (String tier : TIERS) {
            set.then(Commands.literal(tier)
                    .then(Commands.argument("velocita", FloatArgument.floatArg(0.1F, 10.0F))
                            .executes(context -> setSpeed(context.getSource(), tier,
                                    FloatArgument.getFloat(context, "velocita")))));
        }
        return set;
    }

    private static int setSpeed(CommandSourceStack source, String tier, double speed) {
        switch (tier) {
            case "copper" -> LrwRailConfig.DATA.copper_speed = speed;
            case "emerald" -> LrwRailConfig.DATA.emerald_speed = speed;
            case "diamond" -> LrwRailConfig.DATA.diamond_speed = speed;
            case "netherite" -> LrwRailConfig.DATA.netherite_speed = speed;
            default -> {
                source.sendFailure(Component.translatable("command.lrw.set.invalid"));
                return 0;
            }
        }
        LrwRailConfig.save();
        source.sendSuccess(() -> Component.translatable("command.lrw.set.success", tier, fmt(speed)), true);
        return 1;
    }

    private static String fmt(double v) {
        return String.format(Locale.ROOT, "%.2f", v);
    }
}
