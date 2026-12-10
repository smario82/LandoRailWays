package com.landonfire.lrw.station;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;
import com.landonfire.lrw.routing.NetworkScanner;
import com.landonfire.lrw.routing.Router;
import com.mojang.logging.LogUtils;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.storage.LevelResource;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;

import java.io.IOException;
import java.io.Reader;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * Elenco centrale delle stazioni, condiviso da tutti i giocatori del mondo/server.
 * Salvato in <mondo>/lrw_stations.json. Va usato SOLO dal thread del server.
 */
public final class StationRegistry {

    private static final Logger LOGGER = LogUtils.getLogger();
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final String FILE_NAME = "lrw_stations.json";
    public static final int MAX_NAME = 32;

    private static final class Data {
        Map<String, StationRecord> stations = new LinkedHashMap<>();
    }

    private static Data data = new Data();
    private static Path file = null;

    private StationRegistry() {}

    // ------------------------------------------------------------------ ciclo di vita

    public static void load(MinecraftServer server) {
        file = server.getWorldPath(LevelResource.ROOT).resolve(FILE_NAME);
        data = new Data();
        if (!Files.exists(file)) {
            return;
        }
        try (Reader reader = Files.newBufferedReader(file)) {
            Data loaded = GSON.fromJson(reader, Data.class);
            if (loaded != null && loaded.stations != null) {
                data = loaded;
                data.stations.values().forEach(StationRecord::fixNulls);
            }
            LOGGER.info("[lrw] {} stazioni caricate da {}", data.stations.size(), file);
        } catch (IOException | JsonParseException e) {
            LOGGER.error("[lrw] Impossibile leggere {}: il file viene messo da parte come .corrupt", file, e);
            try {
                Files.move(file, file.resolveSibling(FILE_NAME + ".corrupt"), StandardCopyOption.REPLACE_EXISTING);
            } catch (IOException ignored) {
                // verrà sovrascritto al prossimo salvataggio
            }
            data = new Data();
        }
    }

    public static void unload() {
        data = new Data();
        file = null;
    }

    public static void save() {
        if (file == null) return;
        try {
            Files.createDirectories(file.getParent());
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

    // ------------------------------------------------------------------ utilità

    public static String sanitize(String text) {
        if (text == null) return "";
        String s = text.replaceAll("\\p{Cntrl}", "").strip();
        if (s.length() > MAX_NAME) s = s.substring(0, MAX_NAME).strip();
        return s;
    }

    public static boolean isOp(ServerPlayer player) {
        return Commands.hasPermission(Commands.LEVEL_GAMEMASTERS).test(player.createCommandSourceStack());
    }

    /** Può rinominare: chi l'ha registrata oppure un operatore. */
    public static boolean canEdit(ServerPlayer player, @Nullable StationRecord record) {
        if (record == null) return false;
        if (player.getUUID().toString().equals(record.owner)) return true;
        return isOp(player);
    }

    // ------------------------------------------------------------------ lettura

    @Nullable
    public static StationRecord get(@Nullable UUID id) {
        return id == null ? null : data.stations.get(id.toString());
    }

    public static boolean isRegistered(UUID id) {
        return data.stations.containsKey(id.toString());
    }

    public static Collection<StationRecord> all() {
        return data.stations.values();
    }

    @Nullable
    public static UUID parse(@Nullable String raw) {
        if (raw == null || raw.isEmpty()) return null;
        try {
            return UUID.fromString(raw);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    /** Nome da mostrare a un giocatore: il suo soprannome se c'è, altrimenti il nome pubblico. */
    public static String displayName(StationRecord r, UUID player) {
        String nick = r.nicknames.get(player.toString());
        return nick == null || nick.isEmpty() ? r.name : nick;
    }

    @Nullable
    public static UUID getLastDestination(UUID station, UUID player) {
        StationRecord r = get(station);
        if (r == null) return null;
        UUID dest = parse(r.lastDestination.get(player.toString()));
        return dest != null && isRegistered(dest) ? dest : null;
    }

    /** Lista per la GUI: tutte le stazioni tranne quella da cui si parte; prima le raggiungibili, poi in ordine alfabetico. */
    public static List<StationEntry> entriesFor(ServerPlayer player, @Nullable UUID exclude) {
        return entries(player, exclude, false);
    }

    /** Come entriesFor, ma solo terminali merci (liste separate dalle stazioni passeggeri). */
    public static List<StationEntry> cargoEntriesFor(ServerPlayer player, @Nullable UUID exclude) {
        return entries(player, exclude, true);
    }

    private static List<StationEntry> entries(ServerPlayer player, @Nullable UUID exclude, boolean cargo) {
        String pid = player.getUUID().toString();
        List<StationEntry> list = new ArrayList<>();
        for (StationRecord r : data.stations.values()) {
            UUID id = parse(r.id);
            if (id == null || id.equals(exclude) || r.isCargo() != cargo) continue;
            LrwDimension dim = LrwDimension.fromCode(r.dim);
            list.add(new StationEntry(
                    id,
                    r.name,
                    r.nicknames.getOrDefault(pid, ""),
                    r.ownerName,
                    dim == null ? "?" : dim.shortName(),
                    r.x, r.y, r.z,
                    exclude != null && Router.isReachable(exclude.toString(), r.id)
            ));
        }
        // Prima le raggiungibili, poi le altre; dentro ogni gruppo in ordine alfabetico
        list.sort(Comparator.comparing((StationEntry e) -> !e.reachable())
                .thenComparing(e -> (e.nickname().isEmpty() ? e.name() : e.nickname()).toLowerCase(Locale.ROOT)));
        return list;
    }

    // ------------------------------------------------------------------ scrittura

    public static void register(UUID id, String name, ServerPlayer owner, BlockPos pos, LrwDimension dim) {
        register(id, name, owner, pos, dim, null);
    }

    /** kind: null = stazione passeggeri, StationRecord.KIND_CARGO = terminale merci. */
    public static void register(UUID id, String name, ServerPlayer owner, BlockPos pos, LrwDimension dim, @Nullable String kind) {
        StationRecord r = new StationRecord();
        r.kind = kind;
        r.id = id.toString();
        r.name = sanitize(name);
        r.owner = owner.getUUID().toString();
        r.ownerName = owner.getName().getString();
        r.dim = dim.code();
        r.x = pos.getX();
        r.y = pos.getY();
        r.z = pos.getZ();
        data.stations.put(r.id, r);
        save();
        NetworkScanner.markDirty();
    }

    public static void remove(UUID id) {
        if (data.stations.remove(id.toString()) != null) {
            // Le "ultime destinazioni" che puntavano a questa stazione non servono più
            String removed = id.toString();
            for (StationRecord r : data.stations.values()) {
                r.lastDestination.values().removeIf(removed::equals);
                if (removed.equals(r.cargoDestination)) r.cargoDestination = null;
            }
            save();
            NetworkScanner.markDirty();
        }
    }

    public static boolean rename(UUID id, String name) {
        StationRecord r = get(id);
        String clean = sanitize(name);
        if (r == null || clean.isEmpty()) return false;
        r.name = clean;
        save();
        return true;
    }

    /** Un testo vuoto cancella il soprannome. */
    public static void setNickname(UUID station, UUID player, String nickname) {
        StationRecord r = get(station);
        if (r == null) return;
        String clean = sanitize(nickname);
        if (clean.isEmpty()) {
            r.nicknames.remove(player.toString());
        } else {
            r.nicknames.put(player.toString(), clean);
        }
        save();
    }

    /** Attiva/disattiva il transito; la rete viene riscansionata per aggiornare i percorsi. */
    public static void setTransit(UUID id, boolean transit) {
        StationRecord r = get(id);
        if (r == null || r.transit == transit) return;
        r.transit = transit;
        save();
        NetworkScanner.markDirty();
    }

    public static boolean isTransit(UUID id) {
        StationRecord r = get(id);
        return r != null && r.transit;
    }

    /** Terminali merci: destinazione dei vagonetti lanciati (null per toglierla). */
    public static void setCargoDestination(UUID terminal, @Nullable UUID destination) {
        StationRecord r = get(terminal);
        if (r == null) return;
        r.cargoDestination = destination == null ? null : destination.toString();
        save();
    }

    public static void setLastDestination(UUID station, UUID player, UUID destination) {
        StationRecord r = get(station);
        if (r == null) return;
        r.lastDestination.put(player.toString(), destination.toString());
        save();
    }
}
