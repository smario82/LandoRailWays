package com.landonfire.lrw.routing;

import com.landonfire.lrw.routing.NetworkGraph.EdgeRecord;
import com.landonfire.lrw.routing.NetworkGraph.EdgeStatus;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;

/**
 * Calcolo dei percorsi sul grafo della rete.
 * Per ogni stazione di destinazione esegue UN Dijkstra al contrario (dall'arrivo verso le partenze):
 * il risultato dice, per ogni nodo della rete, da quale lato uscire e quanto manca.
 * Le tabelle restano in cache finché il grafo non cambia.
 */
public final class Router {

    /** Costo aggiunto per ogni nodo attraversato: a parità di distanza preferisce meno deviazioni. */
    private static final int NODE_PENALTY = 8;

    /** Tabella per UNA destinazione. */
    public static final class RouteTable {
        /** nodo -> lato da cui uscire ("north"... o "departure"). */
        final Map<String, String> nextSide = new HashMap<>();
        /** nodo -> costo fino alla destinazione. */
        final Map<String, Integer> cost = new HashMap<>();
        /** nodo -> blocchi di binario fino alla destinazione (lungo il percorso scelto). */
        final Map<String, Integer> blocks = new HashMap<>();

        /** @return blocchi fino alla destinazione, oppure null se non raggiungibile. */
        @Nullable
        public Integer distance(String nodeId) {
            return this.blocks.get(nodeId);
        }

        @Nullable
        public String nextSide(String nodeId) {
            return this.nextSide.get(nodeId);
        }

        public boolean reaches(String nodeId) {
            return this.cost.containsKey(nodeId);
        }
    }

    private static final Map<String, RouteTable> CACHE = new HashMap<>();
    /** to -> tratti OK che arrivano lì (grafo al contrario), costruito alla prima richiesta. */
    @Nullable
    private static Map<String, List<EdgeRecord>> reverse = null;

    private Router() {}

    /** Il grafo è cambiato: tutte le tabelle vanno rifatte. */
    public static void clear() {
        CACHE.clear();
        reverse = null;
    }

    /** @return la tabella dei percorsi verso la stazione indicata (UUID come stringa). */
    public static RouteTable tableFor(String destinationStationId) {
        return CACHE.computeIfAbsent(destinationStationId, Router::compute);
    }

    /** true se dalla stazione {@code from} esiste un percorso conosciuto fino a {@code to}. */
    public static boolean isReachable(String fromStationId, String toStationId) {
        return tableFor(toStationId).reaches(NetworkGraph.stationNodeId(fromStationId));
    }

    private static Map<String, List<EdgeRecord>> reverseGraph() {
        if (reverse == null) {
            reverse = new HashMap<>();
            for (EdgeRecord e : NetworkGraph.get().edges) {
                if (e.status == EdgeStatus.OK && e.to != null) {
                    reverse.computeIfAbsent(e.to, k -> new ArrayList<>()).add(e);
                }
            }
        }
        return reverse;
    }

    private record QueueItem(String node, int cost) {}

    private static RouteTable compute(String destinationStationId) {
        RouteTable table = new RouteTable();
        String target = NetworkGraph.stationNodeId(destinationStationId);
        Map<String, List<EdgeRecord>> rev = reverseGraph();

        PriorityQueue<QueueItem> queue = new PriorityQueue<>((a, b) -> Integer.compare(a.cost(), b.cost()));
        table.cost.put(target, 0);
        table.blocks.put(target, 0);
        queue.add(new QueueItem(target, 0));

        while (!queue.isEmpty()) {
            QueueItem item = queue.poll();
            Integer best = table.cost.get(item.node());
            if (best == null || item.cost() > best) continue;

            for (EdgeRecord e : rev.getOrDefault(item.node(), List.of())) {
                // Una stazione si attraversa solo se è "di transito" (casella nella sua GUI);
                // altrimenti è un capolinea
                if (!item.node().equals(target) && item.node().startsWith("st:")) {
                    NetworkGraph.NodeRecord st = NetworkGraph.get().nodes.get(item.node());
                    if (st == null || !st.transit) continue;
                }
                int c = item.cost() + Math.max(1, e.length) + NODE_PENALTY;
                Integer old = table.cost.get(e.from);
                if (old == null || c < old) {
                    table.cost.put(e.from, c);
                    table.blocks.put(e.from, table.blocks.getOrDefault(item.node(), 0) + e.length);
                    table.nextSide.put(e.from, e.fromSide);
                    queue.add(new QueueItem(e.from, c));
                }
            }
        }
        return table;
    }
}
