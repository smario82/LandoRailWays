package com.landonfire.lrw.block.entity;

import java.util.UUID;

/** Blocco che è un nodo "stazione" della rete: stazione passeggeri o terminale merci. */
public interface StationLike {

    /** UUID con cui il blocco è registrato nell'elenco centrale. */
    UUID getStationId();
}
