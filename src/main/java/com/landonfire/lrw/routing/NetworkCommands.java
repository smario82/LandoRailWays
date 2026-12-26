package com.landonfire.lrw.routing;

import com.landonfire.lrw.station.LrwPermissions;
import com.landonfire.lrw.routing.NetworkGraph.EdgeRecord;
import com.landonfire.lrw.routing.NetworkGraph.EdgeStatus;
import com.landonfire.lrw.routing.NetworkGraph.NodeRecord;
import com.landonfire.lrw.routing.NetworkGraph.NodeType;
import com.landonfire.lrw.station.LrwDimension;
import com.landonfire.lrw.station.StationRecord;
import com.landonfire.lrw.station.StationRegistry;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.context.CommandContext;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * /lrw rete stato        – riepilogo e problemi
 * /lrw rete dettagli     – ogni nodo con i suoi tratti in uscita
 * /lrw rete mappa        – apre la mappa sinottica
 * /lrw rete ricostruisci – nuova scansione completa (operatori)
 */
public final class NetworkCommands {

    private static final int MAX_PROBLEMS_SHOWN = 20;

    private NetworkCommands() {}

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal("lrw")
                .then(Commands.literal("rete")
                        .then(Commands.literal("stato").executes(NetworkCommands::status))
                        .then(Commands.literal("dettagli").executes(NetworkCommands::details))
                        .then(Commands.literal("mappa").executes(NetworkCommands::map))
                        .then(Commands.literal("ricostruisci")
                                .requires(Commands.hasPermission(LrwPermissions.GAMEMASTER))
                                .executes(NetworkCommands::rebuild))));
    }

    // ------------------------------------------------------------------ comandi

    private static int status(CommandContext<CommandSourceStack> ctx) {
        CommandSourceStack src = ctx.getSource();
        NetworkGraph.Data g = NetworkGraph.get();

        long stations = g.nodes.values().stream().filter(n -> n.type == NodeType.STATION).count();
        long deviations = g.nodes.values().stream().filter(n -> n.type == NodeType.DEVIATION).count();
        long portals = g.nodes.values().stream().filter(n -> n.type == NodeType.PORTAL).count();
        long ok = g.edges.stream().filter(e -> e.status == EdgeStatus.OK).count();

        src.sendSuccess(() -> Component.translatable("msg.lrw.network.summary", stations, deviations, ok)
                .withStyle(ChatFormatting.GOLD), false);
        src.sendSuccess(() -> Component.translatable("msg.lrw.network.portals", portals)
                .withStyle(ChatFormatting.GOLD), false);
        src.sendSuccess(() -> Component.translatable("msg.lrw.network.watched", NetworkGraph.watchedBlocks())
                .withStyle(ChatFormatting.GRAY), false);
        if (NetworkScanner.isRunning()) {
            src.sendSuccess(() -> Component.translatable("msg.lrw.network.scanning").withStyle(ChatFormatting.YELLOW), false);
        }

        // Stazioni senza binario di partenza
        Set<String> withDeparture = new HashSet<>();
        for (EdgeRecord e : g.edges) {
            if ("departure".equals(e.fromSide)) withDeparture.add(e.from);
        }
        for (NodeRecord n : g.nodes.values()) {
            if (n.type == NodeType.STATION && !withDeparture.contains(n.id)) {
                src.sendSuccess(() -> Component.translatable("msg.lrw.network.no_departure", nodeLabel(n))
                        .withStyle(ChatFormatting.RED), false);
            }
        }

        // Tratti con problemi
        List<EdgeRecord> problems = new ArrayList<>();
        for (EdgeRecord e : g.edges) {
            if (e.status != EdgeStatus.OK && e.status != EdgeStatus.NOT_CONNECTED) problems.add(e);
        }
        if (problems.isEmpty()) {
            src.sendSuccess(() -> Component.translatable("msg.lrw.network.no_problems").withStyle(ChatFormatting.GREEN), false);
        } else {
            src.sendSuccess(() -> Component.translatable("msg.lrw.network.problems", problems.size())
                    .withStyle(ChatFormatting.RED), false);
            for (int i = 0; i < Math.min(problems.size(), MAX_PROBLEMS_SHOWN); i++) {
                EdgeRecord e = problems.get(i);
                src.sendSuccess(() -> edgeLine(g, e), false);
            }
        }
        return 1;
    }

    private static int details(CommandContext<CommandSourceStack> ctx) {
        CommandSourceStack src = ctx.getSource();
        NetworkGraph.Data g = NetworkGraph.get();
        if (g.nodes.isEmpty()) {
            src.sendSuccess(() -> Component.translatable("msg.lrw.network.empty"), false);
            return 1;
        }
        for (NodeRecord n : g.nodes.values()) {
            MutableComponent header = Component.literal("■ ").append(nodeLabel(n));
            if (n.type == NodeType.DEVIATION) {
                header.append(Component.literal(" "))
                        .append(Component.translatable("in".equals(n.mode) ? "msg.lrw.network.mode_in" : "msg.lrw.network.mode_out",
                                sideLabel(n.facing)));
            }
            if (n.type == NodeType.PORTAL && n.linked == null) {
                header.append(Component.literal(" ")).append(Component.translatable("lrw.status.portal"));
            }
            src.sendSuccess(() -> header.withStyle(ChatFormatting.GOLD), false);
            for (EdgeRecord e : g.edges) {
                if (n.id.equals(e.from)) {
                    src.sendSuccess(() -> Component.literal("   ").append(edgeLine(g, e)), false);
                }
            }
        }
        return 1;
    }

    private static int map(CommandContext<CommandSourceStack> ctx) {
        CommandSourceStack src = ctx.getSource();
        if (!(src.getEntity() instanceof ServerPlayer player)) {
            src.sendFailure(Component.translatable("msg.lrw.network.map_players_only"));
            return 0;
        }
        com.landonfire.lrw.network.LrwNetwork.sendMap(player, "", "");
        return 1;
    }

    private static int rebuild(CommandContext<CommandSourceStack> ctx) {
        CommandSourceStack src = ctx.getSource();
        ServerPlayer player = src.getEntity() instanceof ServerPlayer p ? p : null;
        NetworkScanner.requestRebuild(src.getServer(), player);
        src.sendSuccess(() -> Component.translatable("msg.lrw.network.rebuild_started"), true);
        return 1;
    }

    // ------------------------------------------------------------------ testi

    /** "lato da → destinazione (stato, lunghezza)" */
    private static MutableComponent edgeLine(NetworkGraph.Data g, EdgeRecord e) {
        NodeRecord from = g.nodes.get(e.from);
        NodeRecord to = e.to == null ? null : g.nodes.get(e.to);

        MutableComponent line = Component.empty();
        if (from != null) line.append(nodeLabel(from)).append(Component.literal(" "));
        line.append(Component.literal("[")).append(sideLabel(e.fromSide)).append(Component.literal("] → "));
        if (to != null) {
            line.append(nodeLabel(to)).append(Component.literal(" [")).append(sideLabel(e.toSide)).append(Component.literal("]"));
        } else {
            line.append(Component.literal(e.endX + " " + e.endY + " " + e.endZ));
        }
        ChatFormatting color = switch (e.status) {
            case OK -> ChatFormatting.GREEN;
            case NOT_CONNECTED -> ChatFormatting.GRAY;
            case PORTAL -> ChatFormatting.LIGHT_PURPLE;
            default -> ChatFormatting.RED;
        };
        line.append(Component.literal("  "))
                .append(Component.translatable("lrw.status." + e.status.name().toLowerCase()).withStyle(color))
                .append(Component.literal(" (" + e.length + ")").withStyle(ChatFormatting.GRAY));
        return line;
    }

    private static Component nodeLabel(NodeRecord n) {
        LrwDimension dim = LrwDimension.fromCode(n.dim);
        String where = (dim == null ? "?" : dim.shortName()) + " " + n.x + " " + n.y + " " + n.z;
        if (n.type == NodeType.STATION) {
            StationRecord r = StationRegistry.get(StationRegistry.parse(n.stationId));
            String name = r == null ? "?" : r.name;
            return Component.translatable("msg.lrw.network.station", name, where);
        }
        if (n.type == NodeType.PORTAL) {
            return Component.translatable("msg.lrw.network.portal", where);
        }
        return Component.translatable("msg.lrw.network.deviation", where);
    }

    private static Component sideLabel(String side) {
        if (side == null) return Component.literal("?");
        if (side.startsWith("rail:")) {
            // "rail:x,y,z:dir" -> "uscita x y z"
            String coords = side.substring(5).split(":")[0].replace(',', ' ');
            return Component.translatable("lrw.side.portal_exit", coords);
        }
        if (side.startsWith("entry")) {
            return Component.translatable("lrw.side.portal_entry");
        }
        return switch (side) {
            case "teleport" -> Component.translatable("lrw.side.teleport");
            case "departure" -> Component.translatable("lrw.side.departure");
            case "arrival" -> Component.translatable("lrw.side.arrival");
            default -> Component.translatable("gui.lrw.side." + side);
        };
    }
}
