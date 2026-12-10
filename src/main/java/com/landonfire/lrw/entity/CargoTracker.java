package com.landonfire.lrw.entity;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Vagonetti merci bloccati (fermi da 30 s lontano da un terminale), mostrati in rosso sulla mappa. Solo server. */
public final class CargoTracker {

    public record Stalled(String dim, int x, int z) {}

    private static final Map<UUID, Stalled> STALLED = new LinkedHashMap<>();

    private CargoTracker() {}

    public static void markStalled(UUID cart, String dim, int x, int z) {
        STALLED.put(cart, new Stalled(dim, x, z));
    }

    public static void clear(UUID cart) {
        STALLED.remove(cart);
    }

    public static void reset() {
        STALLED.clear();
    }

    public static List<Stalled> all() {
        return new ArrayList<>(STALLED.values());
    }
}
