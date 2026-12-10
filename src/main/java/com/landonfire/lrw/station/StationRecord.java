package com.landonfire.lrw.station;

import java.util.LinkedHashMap;
import java.util.Map;

/** Una stazione così come viene salvata in lrw_stations.json. Campi pubblici per Gson. */
public class StationRecord {
    public String id;
    public String name;
    /** UUID e nome del giocatore che l'ha registrata. */
    public String owner;
    public String ownerName;
    /** Dimensione: vedi {@link LrwDimension} ("overworld" o "nether"). */
    public String dim;
    public int x;
    public int y;
    public int z;
    /** Tipo: null/"passenger" = stazione passeggeri, "cargo" = terminale merci. */
    public String kind;
    /** Solo terminali merci: UUID del terminale di destinazione dei vagonetti lanciati da qui. */
    public String cargoDestination;
    /** Stazione/terminale "di transito": i vagonetti diretti altrove lo attraversano (default: no). */
    public boolean transit;
    /** UUID giocatore -> soprannome personale della stazione. */
    public Map<String, String> nicknames = new LinkedHashMap<>();
    /** UUID giocatore -> UUID dell'ultima destinazione scelta partendo da QUESTA stazione. */
    public Map<String, String> lastDestination = new LinkedHashMap<>();

    /** Gson lascia a null le mappe mancanti nel file: le ripristiniamo dopo il caricamento. */
    public boolean isCargo() {
        return KIND_CARGO.equals(this.kind);
    }

    public static final String KIND_CARGO = "cargo";

    void fixNulls() {
        if (this.nicknames == null) this.nicknames = new LinkedHashMap<>();
        if (this.lastDestination == null) this.lastDestination = new LinkedHashMap<>();
        if (this.name == null) this.name = "?";
        if (this.ownerName == null) this.ownerName = "?";
        if (this.dim == null) this.dim = LrwDimension.OVERWORLD.code();
    }
}
