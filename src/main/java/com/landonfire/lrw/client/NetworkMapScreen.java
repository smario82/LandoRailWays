package com.landonfire.lrw.client;

import com.landonfire.lrw.client.MapLayout.Cluster;
import com.landonfire.lrw.client.MapLayout.Link;
import com.landonfire.lrw.client.MapLayout.Stub;
import com.landonfire.lrw.network.NetworkMapPayload;
import com.landonfire.lrw.network.NetworkMapPayload.MapEdge;
import com.landonfire.lrw.network.NetworkMapPayload.MapNode;
import com.landonfire.lrw.routing.NetworkGraph.EdgeStatus;
import com.landonfire.lrw.station.LrwDimension;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.input.KeyEvent;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.Level;
import org.lwjgl.sdl.SDLMouse;

import java.nio.FloatBuffer;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.Set;

/**
 * Mappa sinottica della rete LRW.
 * - trascina con il tasto sinistro per spostarti, rotellina per lo zoom;
 * - clic su una stazione = partenza, clic su un'altra = arrivo: il percorso si illumina;
 * - clic destro = cancella il percorso; clic su un portale = va al portale gemello nell'altra dimensione.
 */
public class NetworkMapScreen extends Screen {

    private static final int HEADER_ROW = 26;
    private static final int HEADER_TWO_ROWS = 48;
    private static final int COLOR_BG = 0xFF1B1D24;
    private static final int COLOR_GRID = 0xFF252833;
    private static final int COLOR_LINE = 0xFF4FA3E0;
    private static final int COLOR_BAD = 0xFFE04848;
    private static final int COLOR_ROUTE = 0xFFFFD640;
    private static final int COLOR_PORTAL = 0xFFB25CFF;
    private static final int COLOR_STATION = 0xFFFFFFFF;
    private static final int COLOR_JUNCTION = 0xFF9AA0B0;
    private static final int COLOR_CARGO = 0xFFE0A050;
    private static final int COLOR_SPLIT = 0xFF5FD35F;
    private static final int COLOR_MERGE = 0xFFFFA040;
    /** Da questo zoom in su i punti si "aprono" e si vedono i singoli nodi. */
    private static final float DETAIL_SCALE = 3.0F;
    private static final float MAX_SCALE = 40.0F;

    private NetworkMapPayload data;
    private final Map<String, MapLayout> layouts = new HashMap<>();
    private String dim;

    private float scale = 1.0F;
    private float panX;
    private float panY;
    private boolean needsFit = true;

    private boolean pressed = false;
    private boolean pressHandled = false;
    /** Ultima posizione del mouse vista durante il disegno (stesse coordinate del tooltip). */
    private int lastMouseX = -1;
    private int lastMouseY = -1;

    // Percorso evidenziato (indici dei nodi)
    private int routeFrom = -1;
    private int routeTo = -1;
    private final Set<Integer> routeEdges = new HashSet<>();
    private Component routeInfo = Component.empty();

    public NetworkMapScreen(NetworkMapPayload data) {
        super(Component.translatable("gui.lrw.map.title"));
        Minecraft mc = Minecraft.getInstance();
        boolean nether = mc.player != null && mc.player.level().dimension() == Level.NETHER;
        this.dim = nether ? LrwDimension.NETHER.code() : LrwDimension.OVERWORLD.code();
        setData(data);
    }

    /** Nuovi dati dal server (apertura o "Aggiorna"). */
    public void setData(NetworkMapPayload data) {
        this.data = data;
        this.layouts.clear();
        if (this.searchText != null && !this.searchText.isEmpty()) {
            onSearchChanged(this.searchText);
        }
        if (this.originNode >= 0) {
            this.originNode = -1;
            for (int i = 0; i < data.nodes().size(); i++) {
                if (data.nodes().get(i).id().equals("st:" + this.originStation)) this.originNode = i;
            }
        }
        if (this.routeFrom >= data.nodes().size() || this.routeTo >= data.nodes().size()) {
            clearRoute();
        } else if (this.routeFrom >= 0 && this.routeTo >= 0) {
            computeRoute();
        }
    }

    private MapLayout layout() {
        return this.layouts.computeIfAbsent(this.dim, d -> new MapLayout(this.data, d));
    }

    // ------------------------------------------------------------------ ricerca stazione

    @Nullable
    private EditBox searchBox;
    private String searchText = "";
    private final List<Integer> searchResults = new ArrayList<>();
    private int searchIndex = 0;
    /** Stazione trovata dalla ricerca (indice del nodo) o -1. */
    private int searchHit = -1;

    private void onSearchChanged(String text) {
        this.searchText = text;
        this.searchResults.clear();
        this.searchIndex = 0;
        this.searchHit = -1;
        String q = text.trim().toLowerCase(java.util.Locale.ROOT);
        if (q.isEmpty()) return;
        List<MapNode> nodes = this.data.nodes();
        for (int i = 0; i < nodes.size(); i++) {
            MapNode n = nodes.get(i);
            if (NetworkMapPayload.isStationType(n.type()) && n.label().toLowerCase(java.util.Locale.ROOT).contains(q)) {
                this.searchResults.add(i);
            }
        }
        this.searchResults.sort((a, b) -> nodes.get(a).label().compareToIgnoreCase(nodes.get(b).label()));
        showSearchResult();
    }

    private void showSearchResult() {
        if (this.searchResults.isEmpty()) return;
        this.searchHit = this.searchResults.get(this.searchIndex % this.searchResults.size());
        centerOnNode(this.searchHit);
    }

    /** Invio nel campo di ricerca = stazione trovata successiva. */
    @Override
    public boolean keyPressed(KeyEvent event) {
        if (this.searchBox != null && this.searchBox.isFocused()
                && (event.key() == InputConstants.KEY_RETURN || event.key() == InputConstants.KEY_NUMPADENTER)) {
            if (!this.searchResults.isEmpty()) {
                this.searchIndex = (this.searchIndex + 1) % this.searchResults.size();
                showSearchResult();
            }
            return true;
        }
        // Mentre si scrive, i tasti non devono fare altro (es. chiudere con il tasto dell'inventario)
        if (this.searchBox != null && this.searchBox.isFocused() && !event.isEscape()) {
            return this.searchBox.keyPressed(event) || this.searchBox.canConsumeInput();
        }
        return super.keyPressed(event);
    }

    /** Centra la mappa su un nodo (cambiando dimensione se serve), con uno zoom minimo leggibile. */
    private void centerOnNode(int idx) {
        MapNode n = this.data.nodes().get(idx);
        this.dim = n.dim();
        this.needsFit = false;
        this.scale = Math.max(this.scale, 1.5F);
        float[] p = layout().nodePos.get(idx);
        if (p == null) return;
        this.panX = this.width / 2.0F - p[0] * this.scale;
        this.panY = (this.height + header()) / 2.0F - p[1] * this.scale;
    }

    /** Apertura dal pulsante "Mappa" della stazione: evidenzia il percorso from -> to (UUID). */
    public void focusRoute(String fromStation, String toStation) {
        int from = -1, to = -1;
        List<MapNode> nodes = this.data.nodes();
        for (int i = 0; i < nodes.size(); i++) {
            if (nodes.get(i).id().equals("st:" + fromStation)) from = i;
            if (!toStation.isEmpty() && nodes.get(i).id().equals("st:" + toStation)) to = i;
        }
        if (from < 0) return;
        this.originStation = fromStation;
        this.originNode = from;
        this.rebuildWidgets();
        this.routeFrom = from;
        this.routeTo = to;
        this.routeEdges.clear();
        if (to >= 0) {
            computeRoute();
        } else {
            this.routeInfo = Component.translatable("gui.lrw.map.route_from", nodes.get(from).label());
        }
        centerOnNode(from);
    }

    /** Anello azzurro attorno alla stazione trovata dalla ricerca. */
    private void drawSearchHit(GuiGraphicsExtractor g, MapLayout l) {
        if (this.searchHit < 0) return;
        float[] p = null;
        if (isDetail()) {
            p = l.nodePos.get(this.searchHit);
        } else {
            Cluster c = l.byNode.get(this.searchHit);
            if (c != null) p = new float[]{c.sx, c.sy};
        }
        if (p == null) return;
        int x = (int) sx(p[0]), y = (int) sy(p[1]);
        int r = 8;
        int col = 0xFF40E0FF;
        g.fill(x - r, y - r, x + r, y - r + 2, col);
        g.fill(x - r, y + r - 2, x + r, y + r, col);
        g.fill(x - r, y - r, x - r + 2, y + r, col);
        g.fill(x + r - 2, y - r, x + r, y + r, col);
    }

    // ------------------------------------------------------------------ "modalità stazione" (aperta dalla GUI della stazione)

    /** Stazione da cui è stata aperta la mappa (UUID) e suo nodo, oppure "" / -1. */
    private String originStation = "";
    private int originNode = -1;
    @Nullable
    private Button departButton;

    private int header() {
        return this.originNode >= 0 ? HEADER_TWO_ROWS : HEADER_ROW;
    }

    /** In modalità stazione la partenza resta fissa: un clic su una stazione sceglie solo la destinazione. */
    private boolean pickStation(int station) {
        if (this.originNode >= 0) {
            if (station != this.originNode) {
                this.routeFrom = this.originNode;
                this.routeTo = station;
                computeRoute();
            }
            return true;
        }
        if (this.routeFrom < 0 || this.routeTo >= 0) {
            this.routeFrom = station;
            this.routeTo = -1;
            this.routeEdges.clear();
            this.routeInfo = Component.translatable("gui.lrw.map.route_from", this.data.nodes().get(station).label());
        } else if (station != this.routeFrom) {
            this.routeTo = station;
            computeRoute();
        }
        return true;
    }

    /** Pulsante "Parti": il server fa partire il vagonetto dalla stazione d'origine verso la destinazione scelta. */
    private void depart() {
        if (this.originNode < 0 || this.routeTo < 0) return;
        String dest = this.data.nodes().get(this.routeTo).id();
        if (!dest.startsWith("st:")) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.getConnection() != null) {
            mc.getConnection().send(new net.minecraft.network.protocol.common.ServerboundCustomPayloadPacket(
                    new com.landonfire.lrw.network.MapDepartPayload(this.originStation, dest.substring(3))));
        }
        this.onClose();
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    // ------------------------------------------------------------------ pulsanti

    @Override
    protected void init() {
        super.init();
        this.addRenderableWidget(Button.builder(Component.translatable("gui.lrw.map.overworld"), b -> switchDim(LrwDimension.OVERWORLD.code(), null))
                .bounds(4, 4, 70, 18).build());
        this.addRenderableWidget(Button.builder(Component.translatable("gui.lrw.map.nether"), b -> switchDim(LrwDimension.NETHER.code(), null))
                .bounds(76, 4, 70, 18).build());
        this.addRenderableWidget(Button.builder(Component.translatable("gui.lrw.map.center"), b -> centerOnPlayer())
                .bounds(148, 4, 70, 18).build());
        this.addRenderableWidget(Button.builder(Component.translatable("gui.lrw.map.refresh"), b -> ClientMapHandler.request())
                .bounds(220, 4, 70, 18).build());
        this.cartsButton = this.addRenderableWidget(Button.builder(cartsLabel(), b -> toggleCarts())
                .bounds(410, 4, 96, 18).build());
        this.searchBox = new EditBox(this.font, 296, 5, 110, 16, Component.translatable("gui.lrw.map.search"));
        this.searchBox.setHint(Component.translatable("gui.lrw.map.search"));
        this.searchBox.setMaxLength(32);
        this.searchBox.setValue(this.searchText);
        this.searchBox.setResponder(this::onSearchChanged);
        this.addRenderableWidget(this.searchBox);
        if (this.originNode >= 0) {
            this.departButton = this.addRenderableWidget(Button.builder(Component.translatable("gui.lrw.station.depart"), b -> depart())
                    .bounds(4, 27, 100, 18).build());
        } else {
            this.departButton = null;
        }
    }

    private void switchDim(String newDim, @Nullable Cluster focus) {
        if (!newDim.equals(this.dim)) {
            this.dim = newDim;
            this.needsFit = focus == null;
        }
        if (focus != null) {
            this.panX = this.width / 2.0F - focus.sx * this.scale;
            this.panY = (this.height + header()) / 2.0F - focus.sy * this.scale;
            this.needsFit = false;
        }
    }

    /** Adatta lo zoom per vedere tutta la rete della dimensione. */
    private void fitToScreen() {
        MapLayout l = layout();
        this.needsFit = false;
        if (l.clusters.isEmpty()) {
            this.scale = 1.0F;
            this.panX = this.width / 2.0F;
            this.panY = (this.height + header()) / 2.0F;
            return;
        }
        float minX = Float.MAX_VALUE, minY = Float.MAX_VALUE, maxX = -Float.MAX_VALUE, maxY = -Float.MAX_VALUE;
        for (Cluster c : l.clusters) {
            minX = Math.min(minX, c.sx);
            maxX = Math.max(maxX, c.sx);
            minY = Math.min(minY, c.sy);
            maxY = Math.max(maxY, c.sy);
        }
        float w = Math.max(1, maxX - minX);
        float h = Math.max(1, maxY - minY);
        this.scale = Math.max(0.2F, Math.min(3.0F, Math.min((this.width - 80) / w, (this.height - header() - 60) / h)));
        this.panX = this.width / 2.0F - (minX + maxX) / 2.0F * this.scale;
        this.panY = (this.height + header()) / 2.0F - (minY + maxY) / 2.0F * this.scale;
    }

    private void centerOnPlayer() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;
        boolean nether = mc.player.level().dimension() == Level.NETHER;
        String playerDim = nether ? LrwDimension.NETHER.code() : LrwDimension.OVERWORLD.code();
        this.dim = playerDim;
        MapLayout l = layout();
        this.panX = this.width / 2.0F - l.mapX(mc.player.getX()) * this.scale;
        this.panY = (this.height + header()) / 2.0F - l.mapZ(mc.player.getZ()) * this.scale;
        this.needsFit = false;
    }

    // ------------------------------------------------------------------ input

    // ------------------------------------------------------------------ mouse sulla mappa (lettura diretta)
    //
    // Nel 26.3 i clic sull'area della mappa non arrivano né alla schermata né a un widget, mentre la
    // posizione del mouse passata al disegno è sempre giusta (il tooltip funziona). Per questo lo stato
    // dei pulsanti del mouse si legge direttamente a ogni fotogramma: niente dipende dagli eventi.
    // I pulsanti della barra in alto continuano a usare gli eventi normali.

    private boolean leftDown = false;
    private boolean rightDown = false;
    private int dragLastX;
    private int dragLastY;

    private void pollMouse(int mx, int my) {
        // 26.3 usa SDL3 (non più GLFW): maschera dei tasti premuti, sinistro = 1, destro = 4
        int buttons = SDLMouse.SDL_GetMouseState((FloatBuffer) null, (FloatBuffer) null);
        boolean left = (buttons & 0x1) != 0;
        boolean right = (buttons & 0x4) != 0;

        if (left && !this.leftDown) {
            // Pressione: azione su stazione/portale, altrimenti inizia lo spostamento
            if (my >= header()) {
                this.pressHandled = onMapClick(mx, my);
                this.pressed = !this.pressHandled;
                this.dragLastX = mx;
                this.dragLastY = my;
            }
        } else if (left && this.pressed) {
            // Trascinamento
            this.panX += mx - this.dragLastX;
            this.panY += my - this.dragLastY;
            this.dragLastX = mx;
            this.dragLastY = my;
        } else if (!left && this.leftDown) {
            this.pressed = false;
            this.pressHandled = false;
        }

        if (right && !this.rightDown && my >= header()) {
            clearRoute();
            if (this.originNode >= 0) {
                this.routeFrom = this.originNode;
                this.routeInfo = Component.translatable("gui.lrw.map.route_from", this.data.nodes().get(this.originNode).label());
            }
        }
        this.leftDown = left;
        this.rightDown = right;
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (super.mouseScrolled(mouseX, mouseY, scrollX, scrollY)) return true;
        return zoom(mouseX, mouseY, scrollY);
    }

    private boolean zoom(double mouseX, double mouseY, double scrollY) {
        float old = this.scale;
        float factor = (float) Math.pow(1.15, scrollY);
        this.scale = Math.max(0.15F, Math.min(MAX_SCALE, this.scale * factor));
        // Zoom attorno al cursore
        float k = this.scale / old;
        this.panX = (float) (mouseX - (mouseX - this.panX) * k);
        this.panY = (float) (mouseY - (mouseY - this.panY) * k);
        return true;
    }

    /** @return true se il clic ha colpito una stazione o un portale. */
    private boolean onMapClick(double mx, double my) {
        if (isDetail()) {
            Integer idx = nodeAt(mx, my);
            return idx != null && onNodeClick(idx);
        }
        Cluster c = clusterAt(mx, my);
        if (c == null) return false;

        if (!c.stations.isEmpty()) {
            // In modalità stazione si sceglie la destinazione: preferisci una stazione diversa dall'origine
            int station = c.stations.get(0);
            for (int st : c.stations) {
                if (st != this.originNode) {
                    station = st;
                    break;
                }
            }
            return pickStation(station);
        }
        if (!c.portals.isEmpty()) {
            // Vai al portale gemello nell'altra dimensione
            MapNode portal = this.data.nodes().get(c.portals.get(0));
            if (portal.linked() >= 0) {
                MapNode twin = this.data.nodes().get(portal.linked());
                String otherDim = twin.dim();
                this.dim = otherDim;
                Cluster target = layout().byNode.get(portal.linked());
                switchDim(otherDim, target);
                return true;
            }
        }
        return false;
    }

    /** Clic su un singolo nodo (vista di dettaglio). */
    private boolean onNodeClick(int idx) {
        MapNode n = this.data.nodes().get(idx);
        if (NetworkMapPayload.isStationType(n.type())) {
            return pickStation(idx);
        } else if (n.type() == NetworkMapPayload.PORTAL && n.linked() >= 0) {
            MapNode twin = this.data.nodes().get(n.linked());
            this.dim = twin.dim();
            float[] p = layout().nodePos.get(n.linked());
            if (p != null) {
                this.panX = this.width / 2.0F - p[0] * this.scale;
                this.panY = (this.height + header()) / 2.0F - p[1] * this.scale;
                this.needsFit = false;
            }
            return true;
        }
        return false;
    }

    @Nullable
    private Cluster clusterAt(double mx, double my) {
        Cluster best = null;
        double bestD = 8 * 8;
        for (Cluster c : layout().clusters) {
            double dx = mx - (c.sx * this.scale + this.panX);
            double dy = my - (c.sy * this.scale + this.panY);
            double d = dx * dx + dy * dy;
            if (d <= bestD) {
                bestD = d;
                best = c;
            }
        }
        return best;
    }

    // ------------------------------------------------------------------ percorso (Dijkstra sul client)

    private void clearRoute() {
        this.routeFrom = -1;
        this.routeTo = -1;
        this.routeEdges.clear();
        this.routeInfo = Component.empty();
    }

    private record Item(int node, int cost) {}

    private void computeRoute() {
        this.routeEdges.clear();
        List<MapNode> nodes = this.data.nodes();
        List<MapEdge> edges = this.data.edges();
        Map<Integer, List<Integer>> out = new HashMap<>();
        for (int i = 0; i < edges.size(); i++) {
            MapEdge e = edges.get(i);
            if (e.to() >= 0 && e.statusEnum() == EdgeStatus.OK) {
                out.computeIfAbsent(e.from(), k -> new ArrayList<>()).add(i);
            }
        }
        Map<Integer, Integer> cost = new HashMap<>();
        Map<Integer, Integer> prevEdge = new HashMap<>();
        PriorityQueue<Item> queue = new PriorityQueue<>((a, b) -> Integer.compare(a.cost(), b.cost()));
        cost.put(this.routeFrom, 0);
        queue.add(new Item(this.routeFrom, 0));
        while (!queue.isEmpty()) {
            Item it = queue.poll();
            if (it.cost() > cost.getOrDefault(it.node(), Integer.MAX_VALUE)) continue;
            if (it.node() == this.routeTo) break;
            // Le stazioni si attraversano solo se sono di transito, altrimenti sono capolinea
            MapNode here = nodes.get(it.node());
            if (it.node() != this.routeFrom && NetworkMapPayload.isStationType(here.type()) && !here.transit()) continue;
            for (int ei : out.getOrDefault(it.node(), List.of())) {
                MapEdge e = edges.get(ei);
                int c = it.cost() + Math.max(1, e.length()) + 8;
                if (c < cost.getOrDefault(e.to(), Integer.MAX_VALUE)) {
                    cost.put(e.to(), c);
                    prevEdge.put(e.to(), ei);
                    queue.add(new Item(e.to(), c));
                }
            }
        }

        String from = nodes.get(this.routeFrom).label();
        String to = nodes.get(this.routeTo).label();
        if (!prevEdge.containsKey(this.routeTo)) {
            this.routeInfo = Component.translatable("gui.lrw.map.route_none", from, to);
            return;
        }
        int length = 0;
        int switches = 0;
        int cur = this.routeTo;
        while (cur != this.routeFrom) {
            int ei = prevEdge.get(cur);
            MapEdge e = edges.get(ei);
            this.routeEdges.add(ei);
            length += e.length();
            if (nodes.get(e.from()).type() == NetworkMapPayload.DEVIATION) switches++;
            cur = e.from();
        }
        this.routeInfo = Component.translatable("gui.lrw.map.route", from, to, length, switches);
    }

    // ------------------------------------------------------------------ disegno

    @Override
    public void extractBackground(GuiGraphicsExtractor g) {
        int mouseX = g.mouseX();
        int mouseY = g.mouseY();
        this.lastMouseX = mouseX;
        this.lastMouseY = mouseY;
        pollMouse(mouseX, mouseY);
        if (this.needsFit) fitToScreen();
        MapLayout l = layout();

        g.fill(0, 0, this.width, this.height, COLOR_BG);
        drawGrid(g);

        if (isDetail()) {
            Integer hoveredNode = mouseY > header() ? nodeAt(mouseX, mouseY) : null;
            drawDetail(g, l);
            drawSearchHit(g, l);
            drawStalled(g, l);
            drawCarts(g, l);
            drawPlayer(g, l);
            drawHeader(g);
            List<Component> cartTip = mouseY > header() ? cartTooltip(l, mouseX, mouseY) : null;
            if (cartTip != null) {
                g.setComponentTooltipForNextFrame(this.font, cartTip, mouseX, mouseY);
            } else if (hoveredNode != null) {
                g.setComponentTooltipForNextFrame(this.font, nodeTooltip(hoveredNode), mouseX, mouseY);
            }
            return;
        }

        // Collegamenti evidenziati dal percorso (fra punti diversi di questa dimensione)
        Set<Long> routeLinks = new HashSet<>();
        for (int ei : this.routeEdges) {
            MapEdge e = this.data.edges().get(ei);
            Cluster a = l.byNode.get(e.from());
            Cluster b = e.to() < 0 ? null : l.byNode.get(e.to());
            if (a != null && b != null && a != b) routeLinks.add(l.linkKey(a, b));
        }

        for (Map.Entry<Long, Link> entry : l.links.entrySet()) {
            Link link = entry.getValue();
            float x0 = sx(link.a.sx), y0 = sy(link.a.sy), x1 = sx(link.b.sx), y1 = sy(link.b.sy);
            if (offScreen(x0, y0, x1, y1)) continue;
            boolean route = routeLinks.contains(entry.getKey());
            float[] path = MapLayout.octilinear(x0, y0, x1, y1);
            // Ogni verso di marcia ha la sua corsia, a destra rispetto a chi viaggia:
            // con il doppio binario le due linee restano affiancate e non si sovrappongono
            float lane = link.forward && link.backward ? 2.5F : 0.0F;
            if (link.forward) {
                drawLane(g, path, lane, route ? 3 : 2, color(link.forwardBad, route));
            }
            if (link.backward) {
                drawLane(g, reverse(path), lane, route ? 3 : 2, color(link.backwardBad, route));
            }
        }

        // Monconi dei tratti interrotti
        for (Stub s : l.stubs) {
            float x0 = sx(s.from().sx), y0 = sy(s.from().sy);
            float x1 = x0 + s.dirX() * 16, y1 = y0 + s.dirY() * 16;
            line(g, (int) x0, (int) y0, (int) x1, (int) y1, 2, COLOR_BAD);
            g.text(this.font, Component.literal("✘"), (int) x1 - 2, (int) y1 - 4, COLOR_BAD, true);
        }

        // Punti
        Cluster hovered = mouseY > header() ? clusterAt(mouseX, mouseY) : null;
        for (Cluster c : l.clusters) {
            int x = (int) sx(c.sx), y = (int) sy(c.sy);
            if (x < -50 || y < -20 || x > this.width + 50 || y > this.height + 20) continue;
            boolean problem = !c.problems.isEmpty();
            if (!c.stations.isEmpty()) {
                boolean selected = c.stations.contains(this.routeFrom) || c.stations.contains(this.routeTo);
                MapNode first = this.data.nodes().get(c.stations.get(0));
                int col = first.type() == NetworkMapPayload.CARGO ? COLOR_CARGO : COLOR_STATION;
                square(g, x, y, 4, selected ? COLOR_ROUTE : col, problem ? COLOR_BAD : 0xFF000000);
                String label = first.label();
                if (c.stations.size() > 1) label += " +" + (c.stations.size() - 1);
                g.text(this.font, Component.literal(label), x + 7, y - 4, col, true);
            } else if (!c.portals.isEmpty()) {
                square(g, x, y, 4, COLOR_PORTAL, problem ? COLOR_BAD : 0xFF000000);
            } else {
                square(g, x, y, 2, problem ? COLOR_BAD : COLOR_JUNCTION, 0xFF000000);
            }
        }

        drawSearchHit(g, l);
        drawStalled(g, l);
        drawCarts(g, l);
        drawPlayer(g, l);
        drawHeader(g);

        List<Component> cartTip = mouseY > header() ? cartTooltip(l, mouseX, mouseY) : null;
        if (cartTip != null) {
            g.setComponentTooltipForNextFrame(this.font, cartTip, mouseX, mouseY);
        } else if (hovered != null) {
            g.setComponentTooltipForNextFrame(this.font, tooltip(hovered), mouseX, mouseY);
        }
    }

    // ------------------------------------------------------------------ vista di dettaglio

    private boolean isDetail() {
        return this.scale >= DETAIL_SCALE;
    }

    /** Ogni singolo nodo e ogni singolo tratto, con le posizioni vere in scala dentro il punto. */
    private void drawDetail(GuiGraphicsExtractor g, MapLayout l) {
        List<MapNode> nodes = this.data.nodes();
        List<MapEdge> edges = this.data.edges();
        Set<Integer> badNodes = new HashSet<>();

        for (int i = 0; i < edges.size(); i++) {
            MapEdge e = edges.get(i);
            float[] a = l.nodePos.get(e.from());
            if (a == null) continue;
            boolean bad = e.statusEnum() != EdgeStatus.OK;
            if (bad) badNodes.add(e.from());
            float x0 = sx(a[0]), y0 = sy(a[1]);

            // Forma vera del tracciato: nodo di partenza, punti del binario, nodo di arrivo
            List<Float> pts = new ArrayList<>();
            pts.add(x0);
            pts.add(y0);
            int[] path = e.path();
            for (int k = 0; k + 1 < path.length; k += 2) {
                pts.add(sx(l.mapX(path[k] + 0.5)));
                pts.add(sy(l.mapZ(path[k + 1] + 0.5)));
            }
            float[] b = e.to() >= 0 ? l.nodePos.get(e.to()) : null;
            if (b != null) {
                pts.add(sx(b[0]));
                pts.add(sy(b[1]));
            }
            float[] poly = new float[pts.size()];
            float minX = Float.MAX_VALUE, minY = Float.MAX_VALUE, maxX = -Float.MAX_VALUE, maxY = -Float.MAX_VALUE;
            for (int k = 0; k < poly.length; k++) {
                poly[k] = pts.get(k);
                if (k % 2 == 0) {
                    minX = Math.min(minX, poly[k]);
                    maxX = Math.max(maxX, poly[k]);
                } else {
                    minY = Math.min(minY, poly[k]);
                    maxY = Math.max(maxY, poly[k]);
                }
            }
            if (poly.length < 4 || offScreen(minX, minY, maxX, maxY)) continue;
            if (e.to() >= 0 && b == null) continue; // teletrasporto verso l'altra dimensione

            boolean route = this.routeEdges.contains(i);
            drawLane(g, poly, 0.0F, route ? 3 : 2, color(bad, route));
            if (bad && e.to() < 0) {
                // Dove il binario finisce
                g.text(this.font, Component.literal("✘"), Math.round(poly[poly.length - 2]) - 2,
                        Math.round(poly[poly.length - 1]) - 4, COLOR_BAD, true);
            }
        }

        for (Map.Entry<Integer, float[]> entry : l.nodePos.entrySet()) {
            int idx = entry.getKey();
            MapNode n = nodes.get(idx);
            int x = (int) sx(entry.getValue()[0]), y = (int) sy(entry.getValue()[1]);
            if (x < -60 || y < -20 || x > this.width + 60 || y > this.height + 20) continue;
            int border = badNodes.contains(idx) ? COLOR_BAD : 0xFF000000;
            switch (n.type()) {
                case NetworkMapPayload.STATION, NetworkMapPayload.CARGO -> {
                    boolean selected = idx == this.routeFrom || idx == this.routeTo;
                    int col = n.type() == NetworkMapPayload.CARGO ? COLOR_CARGO : COLOR_STATION;
                    square(g, x, y, 4, selected ? COLOR_ROUTE : col, border);
                    g.text(this.font, Component.literal(n.label()), x + 7, y - 4, col, true);
                }
                case NetworkMapPayload.PORTAL -> square(g, x, y, 4, COLOR_PORTAL, border);
                default -> {
                    boolean split = n.mode() == NetworkMapPayload.MODE_SPLIT;
                    // Trattino verso il lato speciale (entrata unica / uscita unica)
                    if (n.facing() >= 0) {
                        Direction f = Direction.from2DDataValue(n.facing());
                        line(g, x, y, x + f.getStepX() * 7, y + f.getStepZ() * 7, 1, 0xFFFFFFFF);
                    }
                    square(g, x, y, 3, split ? COLOR_SPLIT : COLOR_MERGE, border);
                }
            }
        }
    }

    @Nullable
    private Integer nodeAt(double mx, double my) {
        Integer best = null;
        double bestD = 7 * 7;
        for (Map.Entry<Integer, float[]> entry : layout().nodePos.entrySet()) {
            double dx = mx - sx(entry.getValue()[0]);
            double dy = my - sy(entry.getValue()[1]);
            double d = dx * dx + dy * dy;
            if (d <= bestD) {
                bestD = d;
                best = entry.getKey();
            }
        }
        return best;
    }

    private List<Component> nodeTooltip(int idx) {
        MapNode n = this.data.nodes().get(idx);
        String where = n.x() + " " + n.y() + " " + n.z();
        List<Component> lines = new ArrayList<>();
        switch (n.type()) {
            case NetworkMapPayload.STATION -> lines.add(Component.translatable("gui.lrw.map.tip.station", n.label(), where));
            case NetworkMapPayload.CARGO -> lines.add(Component.translatable("gui.lrw.map.tip.cargo", n.label(), where));
            case NetworkMapPayload.PORTAL -> lines.add(Component.translatable(
                    n.linked() >= 0 ? "gui.lrw.map.tip.portal" : "gui.lrw.map.tip.portal_unlinked", where));
            default -> {
                Component side = n.facing() >= 0
                        ? Component.translatable("gui.lrw.side." + Direction.from2DDataValue(n.facing()).getSerializedName())
                        : Component.literal("?");
                lines.add(Component.translatable(n.mode() == NetworkMapPayload.MODE_SPLIT
                        ? "gui.lrw.map.tip.split" : "gui.lrw.map.tip.merge", side, where));
            }
        }
        for (MapEdge e : this.data.edges()) {
            if (e.from() == idx && e.statusEnum() != EdgeStatus.OK) {
                lines.add(Component.literal("✘ ").append(Component.translatable("lrw.status." + e.statusEnum().name().toLowerCase()))
                        .append(Component.literal(" @ " + e.endX() + " " + e.endY() + " " + e.endZ())).withColor(COLOR_BAD));
            }
        }
        return lines;
    }

    private void drawHeader(GuiGraphicsExtractor g) {
        g.fill(0, 0, this.width, header(), 0xE0101218);
        if (this.originNode >= 0) {
            MapNode origin = this.data.nodes().get(this.originNode);
            Component line = this.routeTo >= 0
                    ? Component.translatable("gui.lrw.map.depart_to", origin.label(), this.data.nodes().get(this.routeTo).label())
                    : Component.translatable("gui.lrw.map.depart_pick", origin.label());
            g.text(this.font, line, 112, 32, 0xFFE0E0E0, false);
            if (this.departButton != null) this.departButton.active = this.routeTo >= 0;
        }
        int x = 512;
        Component dimName = Component.translatable(LrwDimension.NETHER.code().equals(this.dim) ? "gui.lrw.map.nether" : "gui.lrw.map.overworld");
        g.text(this.font, dimName, x, 9, 0xFFFFD640, true);
        x += this.font.width(dimName) + 10;
        Component info = this.routeInfo.getString().isEmpty() ? Component.translatable("gui.lrw.map.help") : this.routeInfo;
        g.text(this.font, info, x, 9, 0xFFE0E0E0, false);
        if (this.data.scanning()) {
            g.text(this.font, Component.translatable("msg.lrw.network.scanning"), 4, this.height - 12, 0xFFFFD640, true);
        }
        // Legenda in basso a destra
        drawLegend(g);
    }

    private record LegendItem(String key, int color, boolean triangle) {}

    /** Legenda in basso a destra: ogni simbolo e il suo testo con il colore usato sulla mappa. */
    private void drawLegend(GuiGraphicsExtractor g) {
        List<LegendItem> items = new ArrayList<>();
        items.add(new LegendItem("gui.lrw.map.lg.station", COLOR_STATION, false));
        items.add(new LegendItem("gui.lrw.map.lg.cargo", COLOR_CARGO, false));
        if (isDetail()) {
            items.add(new LegendItem("gui.lrw.map.lg.split", COLOR_SPLIT, false));
            items.add(new LegendItem("gui.lrw.map.lg.merge", COLOR_MERGE, false));
        } else {
            items.add(new LegendItem("gui.lrw.map.lg.switches", COLOR_JUNCTION, false));
        }
        items.add(new LegendItem("gui.lrw.map.lg.portal", COLOR_PORTAL, false));
        items.add(new LegendItem("gui.lrw.map.lg.route", COLOR_ROUTE, false));
        items.add(new LegendItem("gui.lrw.map.lg.problem", COLOR_BAD, false));
        if (showCarts) {
            items.add(new LegendItem("gui.lrw.map.lg.cart_passenger", COLOR_CART_PASSENGER, false));
            items.add(new LegendItem("gui.lrw.map.lg.cart_cargo", COLOR_CART_CARGO, false));
        }
        if (!this.data.stalled().isEmpty()) {
            items.add(new LegendItem("gui.lrw.map.lg.stalled", COLOR_BAD, false));
        }
        items.add(new LegendItem("gui.lrw.map.lg.you", 0xFF40FF60, false));
        items.add(new LegendItem("gui.lrw.map.lg.direction", 0xFFFFFFFF, true));

        int gap = 12;
        int total = 0;
        for (LegendItem it : items) total += 10 + this.font.width(Component.translatable(it.key())) + gap;
        int x = this.width - total;
        int y = this.height - 12;
        g.fill(x - 6, y - 4, this.width, this.height, 0xC0101218);
        for (LegendItem it : items) {
            if (it.triangle()) {
                triangle(g, x + 3, y + 4, 1, 0, it.color());
            } else {
                square(g, x + 3, y + 4, 3, it.color(), 0xFF000000);
            }
            Component text = Component.translatable(it.key());
            g.text(this.font, text, x + 10, y, it.color(), true);
            x += 10 + this.font.width(text) + gap;
        }
    }

    /** Vagonetti merci bloccati: quadratino rosso con "✘ merci". */
    // ------------------------------------------------------------------ vagonetti in viaggio

    /** Funzione attiva? Spenta di default; resta come la lasci finché non chiudi il gioco. */
    private static boolean showCarts = false;
    private static final int COLOR_CART_PASSENGER = 0xFF30E0E0;
    private static final int COLOR_CART_CARGO = 0xFFFF9020;

    @Nullable
    private Button cartsButton;
    private List<com.landonfire.lrw.network.CartsPayload.CartInfo> carts = List.of();
    private int cartsTimer = 0;

    private static Component cartsLabel() {
        return Component.translatable(showCarts ? "gui.lrw.map.carts_on" : "gui.lrw.map.carts_off");
    }

    private void toggleCarts() {
        showCarts = !showCarts;
        if (this.cartsButton != null) this.cartsButton.setMessage(cartsLabel());
        this.carts = List.of();
        this.cartsTimer = 0;
        if (showCarts) ClientMapHandler.requestCarts();
    }

    public void setCarts(List<com.landonfire.lrw.network.CartsPayload.CartInfo> carts) {
        if (showCarts) this.carts = carts;
    }

    /** Ogni mezzo secondo, solo con la funzione attiva, chiede al server le nuove posizioni. */
    @Override
    public void tick() {
        super.tick();
        if (showCarts && ++this.cartsTimer >= 10) {
            this.cartsTimer = 0;
            ClientMapHandler.requestCarts();
        }
    }

    private void drawCarts(GuiGraphicsExtractor g, MapLayout l) {
        if (!showCarts || l.clusters.isEmpty()) return;
        for (var c : this.carts) {
            if (!c.dim().equals(this.dim)) continue;
            int x = (int) sx(l.mapX(c.x()));
            int y = (int) sy(l.mapZ(c.z()));
            boolean cargo = c.kind() == com.landonfire.lrw.network.CartsPayload.CARGO;
            // Rombo: passeggeri azzurro, merci arancio
            int col = cargo ? COLOR_CART_CARGO : COLOR_CART_PASSENGER;
            g.fill(x - 1, y - 4, x + 1, y + 4, 0xFF000000);
            g.fill(x - 4, y - 1, x + 4, y + 1, 0xFF000000);
            for (int r = 0; r <= 3; r++) {
                g.fill(x - (3 - r), y - r, x + (3 - r) + 1, y - r + 1, col);
                g.fill(x - (3 - r), y + r, x + (3 - r) + 1, y + r + 1, col);
            }
        }
    }

    /** Vagonetto sotto il mouse (entro 5 pixel) o null. */
    @Nullable
    private List<Component> cartTooltip(MapLayout l, double mx, double my) {
        if (!showCarts) return null;
        for (var c : this.carts) {
            if (!c.dim().equals(this.dim)) continue;
            double dx = mx - sx(l.mapX(c.x()));
            double dy = my - sy(l.mapZ(c.z()));
            if (dx * dx + dy * dy > 25) continue;
            List<Component> lines = new ArrayList<>();
            if (c.kind() == com.landonfire.lrw.network.CartsPayload.CARGO) {
                lines.add(Component.translatable("gui.lrw.map.tip.cart_cargo", c.destination()).withColor(COLOR_CART_CARGO));
            } else if (c.rider().isEmpty()) {
                lines.add(Component.translatable("gui.lrw.map.tip.cart_empty", c.destination()).withColor(COLOR_CART_PASSENGER));
            } else {
                lines.add(Component.translatable("gui.lrw.map.tip.cart_player", c.rider(), c.destination()).withColor(COLOR_CART_PASSENGER));
            }
            lines.add(Component.literal((int) Math.floor(c.x()) + " " + (int) Math.floor(c.z())));
            return lines;
        }
        return null;
    }

    private void drawStalled(GuiGraphicsExtractor g, MapLayout l) {
        if (l.clusters.isEmpty()) return;
        for (NetworkMapPayload.StalledCart c : this.data.stalled()) {
            if (!c.dim().equals(this.dim)) continue;
            int x = (int) sx(l.mapX(c.x() + 0.5));
            int y = (int) sy(l.mapZ(c.z() + 0.5));
            square(g, x, y, 3, COLOR_BAD, 0xFF000000);
            g.text(this.font, Component.translatable("gui.lrw.map.stalled"), x + 6, y - 4, COLOR_BAD, true);
        }
    }

    private void drawPlayer(GuiGraphicsExtractor g, MapLayout l) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;
        boolean nether = mc.player.level().dimension() == Level.NETHER;
        String playerDim = nether ? LrwDimension.NETHER.code() : LrwDimension.OVERWORLD.code();
        if (!playerDim.equals(this.dim) || l.clusters.isEmpty()) return;
        int x = (int) sx(l.mapX(mc.player.getX()));
        int y = (int) sy(l.mapZ(mc.player.getZ()));
        square(g, x, y, 3, 0xFF40FF60, 0xFF000000);
        g.text(this.font, Component.translatable("gui.lrw.map.you"), x + 6, y + 2, 0xFF40FF60, true);
    }

    private List<Component> tooltip(Cluster c) {
        List<Component> lines = new ArrayList<>();
        for (int i : c.stations) {
            MapNode n = this.data.nodes().get(i);
            lines.add(Component.translatable(n.type() == NetworkMapPayload.CARGO ? "gui.lrw.map.tip.cargo" : "gui.lrw.map.tip.station",
                    n.label(), n.x() + " " + n.y() + " " + n.z()));
        }
        for (int i : c.portals) {
            MapNode n = this.data.nodes().get(i);
            lines.add(Component.translatable(n.linked() >= 0 ? "gui.lrw.map.tip.portal" : "gui.lrw.map.tip.portal_unlinked",
                    n.x() + " " + n.y() + " " + n.z()));
        }
        if (c.deviations > 0) {
            MapNode first = null;
            for (int i : c.nodes) {
                if (this.data.nodes().get(i).type() == NetworkMapPayload.DEVIATION) {
                    first = this.data.nodes().get(i);
                    break;
                }
            }
            lines.add(Component.translatable("gui.lrw.map.tip.switches", c.deviations,
                    first == null ? "" : first.x() + " " + first.y() + " " + first.z()));
        }
        for (MapEdge e : c.problems) {
            lines.add(Component.literal("✘ ").append(Component.translatable("lrw.status." + e.statusEnum().name().toLowerCase()))
                    .append(Component.literal(" @ " + e.endX() + " " + e.endY() + " " + e.endZ())).withColor(COLOR_BAD));
        }
        return lines;
    }

    // ------------------------------------------------------------------ primitive

    private float sx(float x) {
        return x * this.scale + this.panX;
    }

    private float sy(float y) {
        return y * this.scale + this.panY;
    }

    private boolean offScreen(float x0, float y0, float x1, float y1) {
        return Math.max(x0, x1) < 0 || Math.min(x0, x1) > this.width || Math.max(y0, y1) < header() || Math.min(y0, y1) > this.height;
    }

    private static int color(boolean bad, boolean route) {
        return route ? COLOR_ROUTE : bad ? COLOR_BAD : COLOR_LINE;
    }

    /** Polilinea percorsa al contrario. */
    private static float[] reverse(float[] p) {
        float[] r = new float[p.length];
        for (int i = 0; i < p.length; i += 2) {
            r[i] = p[p.length - 2 - i];
            r[i + 1] = p[p.length - 1 - i];
        }
        return r;
    }

    /**
     * Disegna una corsia: la polilinea spostata di {@code offset} pixel a destra del verso di marcia
     * (ogni segmento con la sua perpendicolare), più tre triangoli che indicano il verso:
     * alla partenza, a metà e all'arrivo.
     */
    private void drawLane(GuiGraphicsExtractor g, float[] p, float offset, int width, int color) {
        List<float[]> segs = new ArrayList<>();
        float total = 0;
        for (int i = 0; i + 3 < p.length; i += 2) {
            float ax = p[i], ay = p[i + 1], bx = p[i + 2], by = p[i + 3];
            float dx = bx - ax, dy = by - ay;
            float len = (float) Math.sqrt(dx * dx + dy * dy);
            if (len < 0.5F) continue;
            // destra del verso di marcia (asse y dello schermo verso il basso)
            float nx = -dy / len * offset, ny = dx / len * offset;
            segs.add(new float[]{ax + nx, ay + ny, bx + nx, by + ny, len});
            total += len;
        }
        for (float[] sg : segs) {
            line(g, Math.round(sg[0]), Math.round(sg[1]), Math.round(sg[2]), Math.round(sg[3]), width, color);
        }
        if (total < 30) return; // troppo corto per i triangoli

        float margin = Math.min(12, total / 4);
        float[] at = {margin, total / 2, total - margin};
        int arrow = color == COLOR_ROUTE ? 0xFF000000 : 0xFFFFFFFF;
        for (float t : at) {
            float walked = 0;
            for (float[] sg : segs) {
                if (t <= walked + sg[4]) {
                    float f = (t - walked) / sg[4];
                    float dx = (sg[2] - sg[0]) / sg[4], dy = (sg[3] - sg[1]) / sg[4];
                    triangle(g, sg[0] + (sg[2] - sg[0]) * f, sg[1] + (sg[3] - sg[1]) * f, dx, dy, arrow);
                    break;
                }
                walked += sg[4];
            }
        }
    }

    /** Triangolo pieno con la punta nella direzione (dx, dy), disegnato a righe orizzontali. */
    private void triangle(GuiGraphicsExtractor g, float cx, float cy, float dx, float dy, int color) {
        float size = 4.0F;
        float tipX = cx + dx * size, tipY = cy + dy * size;
        float baseX = cx - dx * size * 0.7F, baseY = cy - dy * size * 0.7F;
        float nx = -dy * size * 0.8F, ny = dx * size * 0.8F;
        float ax = baseX + nx, ay = baseY + ny;
        float bx = baseX - nx, by = baseY - ny;
        int minY = (int) Math.floor(Math.min(tipY, Math.min(ay, by)));
        int maxY = (int) Math.ceil(Math.max(tipY, Math.max(ay, by)));
        for (int y = minY; y <= maxY; y++) {
            float yc = y + 0.5F;
            float lo = Float.MAX_VALUE, hi = -Float.MAX_VALUE;
            float[][] edges = {{tipX, tipY, ax, ay}, {ax, ay, bx, by}, {bx, by, tipX, tipY}};
            for (float[] e : edges) {
                float y0 = e[1], y1 = e[3];
                if ((yc < Math.min(y0, y1)) || (yc > Math.max(y0, y1)) || y0 == y1) continue;
                float x = e[0] + (yc - y0) / (y1 - y0) * (e[2] - e[0]);
                lo = Math.min(lo, x);
                hi = Math.max(hi, x);
            }
            if (lo <= hi) {
                g.fill(Math.round(lo), y, Math.max(Math.round(lo) + 1, Math.round(hi)), y + 1, color);
            }
        }
    }

    /** Linea spessa fatta di rettangoli (orizzontale/verticale) o di quadratini (diagonale). */
    private void line(GuiGraphicsExtractor g, int x0, int y0, int x1, int y1, int w, int color) {
        int h = w / 2;
        if (x0 == x1 || y0 == y1) {
            g.fill(Math.min(x0, x1) - h, Math.min(y0, y1) - h, Math.max(x0, x1) - h + w, Math.max(y0, y1) - h + w, color);
            return;
        }
        int steps = Math.max(Math.abs(x1 - x0), Math.abs(y1 - y0));
        for (int i = 0; i <= steps; i++) {
            int x = x0 + (x1 - x0) * i / steps;
            int y = y0 + (y1 - y0) * i / steps;
            if (x < -w || y < -w || x > this.width + w || y > this.height + w) continue;
            g.fill(x - h, y - h, x - h + w, y - h + w, color);
        }
    }

    private static void square(GuiGraphicsExtractor g, int x, int y, int r, int fill, int border) {
        g.fill(x - r - 1, y - r - 1, x + r + 1, y + r + 1, border);
        g.fill(x - r, y - r, x + r, y + r, fill);
    }

    private void drawGrid(GuiGraphicsExtractor g) {
        float step = MapLayout.UNIT * this.scale;
        if (step < 8) return;
        float startX = this.panX % step;
        float startY = this.panY % step;
        for (float x = startX; x < this.width; x += step) {
            g.fill((int) x, header(), (int) x + 1, this.height, COLOR_GRID);
        }
        for (float y = startY; y < this.height; y += step) {
            if (y < header()) continue;
            g.fill(0, (int) y, this.width, (int) y + 1, COLOR_GRID);
        }
    }
}
