package com.landonfire.lrw.client;

import com.landonfire.lrw.network.NetworkMapPayload;
import com.landonfire.lrw.network.NetworkMapPayload.MapEdge;
import com.landonfire.lrw.network.NetworkMapPayload.MapNode;
import com.landonfire.lrw.routing.NetworkGraph.EdgeStatus;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Impaginazione SCHEMATICA della rete di una dimensione:
 * 1. i nodi vicini (stazione + suoi deviatori, coppie di deviatori del doppio binario) diventano un
 *    unico "punto" della mappa;
 * 2. le coordinate X e Z vengono compresse separatamente: l'ordine (est/ovest, nord/sud) resta quello
 *    vero, ma le distanze diventano quasi uniformi, come nelle cartine della metropolitana;
 * 3. i collegamenti si disegnano solo in orizzontale, verticale e a 45°.
 */
public final class MapLayout {

    /** Nodi più vicini di così (blocchi) diventano un unico punto. */
    private static final double CLUSTER_DISTANCE = 24.0;
    /** Nodi collegati da un tratto più corto di così diventano un unico punto. */
    private static final int CLUSTER_EDGE_LENGTH = 32;
    /** Coordinate più vicine di così finiscono sulla stessa colonna/riga. */
    private static final double SAME_LINE = 16.0;
    /** Distanza base (pixel a zoom 1) fra due colonne/righe vicine. */
    public static final float UNIT = 40.0F;

    public static final class Cluster {
        public final List<Integer> nodes = new ArrayList<>();
        public final List<Integer> stations = new ArrayList<>();
        public final List<Integer> portals = new ArrayList<>();
        public int deviations = 0;
        public double worldX;
        public double worldZ;
        public float sx;
        public float sy;
        /** Tratti con problemi che partono da qui. */
        public final List<MapEdge> problems = new ArrayList<>();
    }

    /** Collegamento fra due punti: uno o due versi (doppio binario). */
    public static final class Link {
        public final Cluster a;
        public final Cluster b;
        public boolean forward;   // a -> b esiste
        public boolean backward;  // b -> a esiste
        public boolean forwardBad;
        public boolean backwardBad;

        Link(Cluster a, Cluster b) {
            this.a = a;
            this.b = b;
        }
    }

    /** Tratto che non arriva a un nodo: "moncone" rosso nella direzione in cui finisce. */
    public record Stub(Cluster from, float dirX, float dirY, MapEdge edge) {}

    public final String dim;
    public final List<Cluster> clusters = new ArrayList<>();
    public final Map<Integer, Cluster> byNode = new HashMap<>();
    public final Map<Long, Link> links = new LinkedHashMap<>();
    public final List<Stub> stubs = new ArrayList<>();
    /** Vista di dettaglio: posizione schematica di ogni singolo nodo {x, y}. */
    public final Map<Integer, float[]> nodePos = new HashMap<>();

    private double[] rawX = new double[0];
    private float[] schemX = new float[0];
    private double[] rawZ = new double[0];
    private float[] schemZ = new float[0];

    public MapLayout(NetworkMapPayload data, String dim) {
        this.dim = dim;
        List<MapNode> nodes = data.nodes();

        // ---- 1. raggruppamento (union-find)
        List<Integer> mine = new ArrayList<>();
        for (int i = 0; i < nodes.size(); i++) {
            if (dim.equals(nodes.get(i).dim())) mine.add(i);
        }
        int[] parent = new int[nodes.size()];
        for (int i = 0; i < parent.length; i++) parent[i] = i;

        for (int a = 0; a < mine.size(); a++) {
            for (int b = a + 1; b < mine.size(); b++) {
                MapNode na = nodes.get(mine.get(a));
                MapNode nb = nodes.get(mine.get(b));
                double dx = na.x() - nb.x();
                double dz = na.z() - nb.z();
                if (dx * dx + dz * dz <= CLUSTER_DISTANCE * CLUSTER_DISTANCE) {
                    union(parent, mine.get(a), mine.get(b));
                }
            }
        }
        for (MapEdge e : data.edges()) {
            if (e.to() < 0 || e.statusEnum() != EdgeStatus.OK || e.length() > CLUSTER_EDGE_LENGTH) continue;
            if (dim.equals(nodes.get(e.from()).dim()) && dim.equals(nodes.get(e.to()).dim())) {
                union(parent, e.from(), e.to());
            }
        }

        Map<Integer, Cluster> byRoot = new LinkedHashMap<>();
        for (int i : mine) {
            Cluster c = byRoot.computeIfAbsent(find(parent, i), k -> {
                Cluster nc = new Cluster();
                this.clusters.add(nc);
                return nc;
            });
            c.nodes.add(i);
            this.byNode.put(i, c);
            MapNode n = nodes.get(i);
            switch (n.type()) {
                case NetworkMapPayload.STATION, NetworkMapPayload.CARGO -> c.stations.add(i);
                case NetworkMapPayload.PORTAL -> c.portals.add(i);
                default -> c.deviations++;
            }
        }
        for (Cluster c : this.clusters) {
            double sx = 0, sz = 0;
            for (int i : c.nodes) {
                sx += nodes.get(i).x();
                sz += nodes.get(i).z();
            }
            c.worldX = sx / c.nodes.size();
            c.worldZ = sz / c.nodes.size();
            c.stations.sort((x, y) -> nodes.get(x).label().compareToIgnoreCase(nodes.get(y).label()));
        }

        // ---- 2. compressione degli assi
        // Punti di controllo: TUTTI i nodi (così nel dettaglio i nodi vicini restano separati)
        double[] xs = new double[mine.size()];
        double[] zs = new double[mine.size()];
        for (int k = 0; k < xs.length; k++) {
            xs[k] = nodes.get(mine.get(k)).x() + 0.5;
            zs[k] = nodes.get(mine.get(k)).z() + 0.5;
        }
        compress(xs, true);
        compress(zs, false);
        for (Cluster c : this.clusters) {
            c.sx = mapX(c.worldX);
            c.sy = mapZ(c.worldZ);
        }
        separateOverlaps();

        // ---- 2b. vista di dettaglio: ogni nodo con la stessa mappa degli assi usata per i binari
        for (int i : mine) {
            MapNode n = nodes.get(i);
            this.nodePos.put(i, new float[]{mapX(n.x() + 0.5), mapZ(n.z() + 0.5)});
        }

        // ---- 3. collegamenti e problemi
        for (MapEdge e : data.edges()) {
            Cluster from = this.byNode.get(e.from());
            if (from == null) continue;
            boolean bad = e.statusEnum() != EdgeStatus.OK;
            if (bad) from.problems.add(e);

            Cluster to = e.to() < 0 ? null : this.byNode.get(e.to());
            if (to == null) {
                // Tratto interrotto (o verso un'altra dimensione, es. teletrasporto): moncone se è un problema
                if (bad && e.to() < 0) {
                    float dx = mapX(e.endX()) - from.sx;
                    float dy = mapZ(e.endZ()) - from.sy;
                    float len = (float) Math.sqrt(dx * dx + dy * dy);
                    if (len < 1.0E-3F) {
                        dx = 1;
                        dy = 0;
                        len = 1;
                    }
                    this.stubs.add(new Stub(from, dx / len, dy / len, e));
                }
                continue;
            }
            if (to == from) continue;

            int ia = this.clusters.indexOf(from);
            int ib = this.clusters.indexOf(to);
            boolean ordered = ia < ib;
            Cluster first = ordered ? from : to;
            Cluster second = ordered ? to : from;
            Link link = this.links.computeIfAbsent(linkKey(first, second), k -> new Link(first, second));
            if (ordered) {
                link.forward = true;
                link.forwardBad |= bad;
            } else {
                link.backward = true;
                link.backwardBad |= bad;
            }
        }
    }

    public long linkKey(Cluster a, Cluster b) {
        int ia = this.clusters.indexOf(a);
        int ib = this.clusters.indexOf(b);
        int lo = Math.min(ia, ib);
        int hi = Math.max(ia, ib);
        return ((long) lo << 32) | (hi & 0xFFFFFFFFL);
    }

    // ------------------------------------------------------------------ assi compressi

    /** Dentro una colonna/riga (pochi blocchi) le distanze restano vere, in questa scala (unità per blocco). */
    private static final float INNER_SLOPE = 0.8F;

    /**
     * Mappa monotòna di un asse: punti di controllo (valore reale -> valore schematico).
     * Ogni gruppo di valori vicini ha un tratto "in scala vera" (INNER_SLOPE); fra i gruppi le distanze
     * sono compresse. Essendo crescente su ogni asse, linee che nel mondo non si incrociano non si
     * incrociano nemmeno sulla mappa.
     */
    private void compress(double[] values, boolean isX) {
        double[] sorted = values.clone();
        Arrays.sort(sorted);
        List<Double> raw = new ArrayList<>();
        List<Float> schem = new ArrayList<>();
        int i = 0;
        float pos = 0;
        while (i < sorted.length) {
            double start = sorted[i];
            double end = start;
            while (i < sorted.length && sorted[i] - start <= SAME_LINE) {
                end = sorted[i];
                i++;
            }
            if (!raw.isEmpty()) {
                double gap = start - raw.get(raw.size() - 1);
                pos += UNIT * (1.0F + (float) Math.min(2.0, gap / 500.0));
            }
            raw.add(start);
            schem.add(pos);
            if (end > start) {
                pos += (float) (end - start) * INNER_SLOPE;
                raw.add(end);
                schem.add(pos);
            }
        }
        double[] r = new double[raw.size()];
        float[] sc = new float[raw.size()];
        for (int k = 0; k < r.length; k++) {
            r[k] = raw.get(k);
            sc[k] = schem.get(k);
        }
        if (isX) {
            this.rawX = r;
            this.schemX = sc;
        } else {
            this.rawZ = r;
            this.schemZ = sc;
        }
    }

    public float mapX(double worldX) {
        return interpolate(this.rawX, this.schemX, worldX);
    }

    public float mapZ(double worldZ) {
        return interpolate(this.rawZ, this.schemZ, worldZ);
    }

    /** Valore reale -> schematico, lineare fra i punti di controllo (fuori: scala vera). */
    private static float interpolate(double[] raw, float[] schem, double v) {
        if (raw.length == 0) return 0;
        if (v <= raw[0]) return schem[0] - (float) (raw[0] - v) * INNER_SLOPE;
        int last = raw.length - 1;
        if (v >= raw[last]) return schem[last] + (float) (v - raw[last]) * INNER_SLOPE;
        int lo = 0, hi = last;
        while (hi - lo > 1) {
            int mid = (lo + hi) >>> 1;
            if (raw[mid] <= v) lo = mid; else hi = mid;
        }
        double span = raw[hi] - raw[lo];
        double t = span <= 0 ? 0 : (v - raw[lo]) / span;
        return (float) (schem[lo] + t * (schem[hi] - schem[lo]));
    }

    /** Due punti finiti nella stessa posizione: li spostiamo un poco. */
    private void separateOverlaps() {
        for (int i = 0; i < this.clusters.size(); i++) {
            Cluster a = this.clusters.get(i);
            for (int j = i + 1; j < this.clusters.size(); j++) {
                Cluster b = this.clusters.get(j);
                if (Math.abs(a.sx - b.sx) < 6 && Math.abs(a.sy - b.sy) < 6) {
                    b.sx += 12;
                    b.sy += 12;
                }
            }
        }
    }

    // ------------------------------------------------------------------ union-find

    private static int find(int[] parent, int i) {
        while (parent[i] != i) {
            parent[i] = parent[parent[i]];
            i = parent[i];
        }
        return i;
    }

    private static void union(int[] parent, int a, int b) {
        int ra = find(parent, a);
        int rb = find(parent, b);
        if (ra != rb) parent[ra] = rb;
    }

    // ------------------------------------------------------------------ percorsi a 45°

    /**
     * Punti del collegamento in stile metropolitana: tratto dritto, diagonale a 45°, tratto dritto.
     * @return array {x0,y0, x1,y1, x2,y2, x3,y3}
     */
    public static float[] octilinear(float x0, float y0, float x1, float y1) {
        float dx = x1 - x0;
        float dy = y1 - y0;
        float adx = Math.abs(dx);
        float ady = Math.abs(dy);
        float diag = Math.min(adx, ady);
        float sx = Math.signum(dx);
        float sy = Math.signum(dy);
        float straightX = adx - diag;
        float straightY = ady - diag;
        // metà del tratto dritto prima della diagonale, metà dopo
        float hx = sx * straightX / 2.0F;
        float hy = sy * straightY / 2.0F;
        float ax = x0 + hx;
        float ay = y0 + hy;
        float bx = ax + sx * diag;
        float by = ay + sy * diag;
        return new float[]{x0, y0, ax, ay, bx, by, x1, y1};
    }
}
