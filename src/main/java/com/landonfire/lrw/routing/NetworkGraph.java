package com.landonfire.lrw.routing;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;
import com.mojang.logging.LogUtils;
import it.unimi.dsi.fastutil.longs.Long2ByteOpenHashMap;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.storage.LevelResource;
import org.slf4j.Logger;

import java.io.IOException;
import java.io.Reader;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Grafo orientato della rete: nodi (deviatori e stazioni) e archi (tratti di binario a senso unico).
 * Salvato in <mondo>/lrw_network.json. Viene SOSTITUITO in blocco a ogni scansione completata.
 * Va usato solo dal thread del server.
 */
public final class NetworkGraph {

    private static final Logger LOGGER = LogUtils.getLogger();
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final String FILE_NAME = "lrw_network.json";

    // ------------------------------------------------------------------ dati (campi pubblici per Gson)

    public enum NodeType { DEVIATION, STATION, PORTAL }

    /** Esito della scansione di un tratto. */
    public enum EdgeStatus {
        /** Arriva a un nodo (deviatore o arrivo di stazione) nel verso giusto. */
        OK,
        /** Uscita del deviatore senza binario: lato non usato, non è un errore. */
        NOT_CONNECTED,
        /** Il binario finisce senza arrivare a un nodo. */
        DEAD_END,
        /** Arriva a un deviatore da un lato che per lui è un'uscita, o contro una partenza. */
        WRONG_WAY,
        /** Il binario torna su se stesso senza incontrare nodi. */
        LOOP,
        /** Supera la lunghezza massima configurata. */
        TOO_LONG,
        /** Portale senza un portale collegato nell'altra dimensione. */
        PORTAL
    }

    public static class NodeRecord {
        public String id;
        public NodeType type;
        public String dim;
        public int x;
        public int y;
        public int z;
        /** Solo stazioni: UUID della stazione. */
        public String stationId;
        /** Solo deviatori: lato speciale ("north"...) e modo ("in"/"out"). */
        public String facing;
        public String mode;
        /** Solo stazioni/terminali: di transito (attraversabile dai percorsi). */
        public boolean transit;
        /** Solo portali: id del portale collegato nell'altra dimensione (null se non trovato). */
        public String linked;
    }

    public static class EdgeRecord {
        public String from;
        /**
         * Lato del nodo di partenza da cui esce il tratto: "north"... (deviatori), "departure" (stazioni),
         * "teleport" (portale -> portale collegato), "rail:x,y,z:dir" (uscita da un portale).
         */
        public String fromSide;
        /** Nodo di arrivo, null se il tratto non arriva a un nodo. */
        public String to;
        /** Lato del nodo di arrivo da cui si entra ("north"... oppure "arrival" per le stazioni). */
        public String toSide;
        public EdgeStatus status;
        public int length;
        /** Dove si è fermata la scansione (utile per trovare l'errore). */
        public int endX;
        public int endY;
        public int endZ;
        /** Forma del tracciato per la mappa: coppie x,z dei punti dove il binario cambia direzione. */
        public int[] path;
    }

    public static class Data {
        public Map<String, NodeRecord> nodes = new LinkedHashMap<>();
        public List<EdgeRecord> edges = new ArrayList<>();
        /** Momento (ms) dell'ultima scansione completata. */
        public long builtAt = 0L;
    }

    private static Data data = new Data();
    private static Path file = null;
    /**
     * Blocchi "sorvegliati" per dimensione: posizione -> firma del binario al momento della scansione
     * (forma del binario, oppure -1 dove il binario finiva). Non viene salvato: si ricrea a ogni scansione.
     */
    private static Map<String, Long2ByteOpenHashMap> watch = new HashMap<>();

    private NetworkGraph() {}

    // ------------------------------------------------------------------ id dei nodi

    public static String deviationId(String dim, int x, int y, int z) {
        return "dev@" + dim + ":" + x + "," + y + "," + z;
    }

    public static String stationNodeId(String stationId) {
        return "st:" + stationId;
    }

    // ------------------------------------------------------------------ accesso

    public static Data get() {
        return data;
    }

    /** @return i blocchi sorvegliati della dimensione, oppure null se non ce ne sono. */
    public static Long2ByteOpenHashMap watch(String dimCode) {
        return watch.get(dimCode);
    }

    public static int watchedBlocks() {
        return watch.values().stream().mapToInt(Long2ByteOpenHashMap::size).sum();
    }

    /** Chiamato dallo scanner a fine lavoro: il nuovo grafo sostituisce il vecchio. */
    static void replace(Data fresh, Map<String, Long2ByteOpenHashMap> freshWatch) {
        fresh.builtAt = System.currentTimeMillis();
        data = fresh;
        watch = freshWatch;
        Router.clear();
        save();
    }

    public static boolean exists() {
        return file != null && Files.exists(file);
    }

    // ------------------------------------------------------------------ file

    public static void load(MinecraftServer server) {
        file = server.getWorldPath(LevelResource.ROOT).resolve(FILE_NAME);
        data = new Data();
        watch = new HashMap<>();
        Router.clear();
        if (!Files.exists(file)) return;
        try (Reader reader = Files.newBufferedReader(file)) {
            Data loaded = GSON.fromJson(reader, Data.class);
            if (loaded != null) {
                if (loaded.nodes == null) loaded.nodes = new LinkedHashMap<>();
                if (loaded.edges == null) loaded.edges = new ArrayList<>();
                data = loaded;
            }
            LOGGER.info("[lrw] Rete caricata: {} nodi, {} tratti", data.nodes.size(), data.edges.size());
        } catch (IOException | JsonParseException e) {
            LOGGER.error("[lrw] Impossibile leggere {}: verrà ricostruito", file, e);
            data = new Data();
        }
    }

    public static void unload() {
        data = new Data();
        watch = new HashMap<>();
        Router.clear();
        file = null;
    }

    public static void save() {
        if (file == null) return;
        try {
            Path tmp = file.resolveSibling(FILE_NAME + ".tmp");
            Files.writeString(tmp, GSON.toJson(data));
            try {
                Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException e) {
            LOGGER.error("[lrw] Impossibile salvare {}", file, e);
        }
    }
}
