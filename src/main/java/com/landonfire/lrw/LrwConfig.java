package com.landonfire.lrw;

import net.neoforged.neoforge.common.ModConfigSpec;

/**
 * Configurazione SYNCED (file: config/lrw-synced.toml; un file in <mondo>/syncedconfig/ ha la precedenza).
 * Viene sincronizzata automaticamente ai client.
 */
public final class LrwConfig {

    private static final ModConfigSpec.Builder BUILDER = new ModConfigSpec.Builder();

    public static final ModConfigSpec.IntValue MAX_NODES = BUILDER
            .comment("Numero massimo di nodi (deviazioni/portali) che un vagonetto puo' attraversare prima di fermarsi.",
                     "Usato dall'instradamento automatico (fase c).")
            .defineInRange("maxNodes", 64, 1, 4096);

    public static final ModConfigSpec.IntValue EMPTY_CART_TIMEOUT = BUILDER
            .comment("Secondi dopo i quali un vagonetto passeggeri LRW rimasto vuoto viene ritirato (0 = mai).")
            .defineInRange("emptyCartTimeoutSeconds", 10, 0, 3600);

    public static final ModConfigSpec.DoubleValue DEPARTURE_SPEED = BUILDER
            .comment("Velocita' iniziale (blocchi/tick) data al vagonetto alla partenza.")
            .defineInRange("departureSpeed", 0.4, 0.05, 2.0);

    public static final ModConfigSpec.IntValue MAX_SEGMENT_LENGTH = BUILDER
            .comment("Lunghezza massima (blocchi) di un tratto fra due nodi durante la scansione della rete.")
            .defineInRange("maxSegmentLength", 10000, 16, 1000000);

    public static final ModConfigSpec.IntValue SCAN_STEPS_PER_TICK = BUILDER
            .comment("Blocchi di binario esaminati per tick durante la scansione della rete (piu' alto = piu' veloce ma piu' carico).")
            .defineInRange("scanStepsPerTick", 2000, 50, 100000);

    /** Lato di marcia sul doppio binario, usato per capire entrate e uscite dei portali. */
    public enum TrafficSide { AUTO, LEFT, RIGHT }

    public static final ModConfigSpec.EnumValue<TrafficSide> TRAFFIC_SIDE = BUILDER
            .comment("Lato di marcia sul doppio binario ai portali: AUTO (dedotto dai binari che arrivano ai portali),",
                     "LEFT (si viaggia a sinistra) o RIGHT (si viaggia a destra).",
                     "Un vagonetto che entra in un portale sul binario di sinistra esce sul binario di sinistra, e viceversa.")
            .defineEnum("trafficSide", TrafficSide.AUTO);

    public static final ModConfigSpec SPEC = BUILDER.build();

    private LrwConfig() {}
}
