package com.landonfire.lrw.entity;

import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.vehicle.minecart.AbstractMinecart;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;

/**
 * Un vagonetto che viaggia sulla rete LRW (passeggeri o merci).
 * Deviatori, portali e partenze lavorano con questa interfaccia; lo stato del viaggio sta in {@link LrwTrip}.
 */
public interface LrwCart {

    /** Il vagonetto stesso. */
    AbstractMinecart asMinecart();

    /** Stato del viaggio (destinazione, deviatori, tratto attuale, portali). */
    LrwTrip trip();

    @Nullable
    default UUID getDestination() {
        return trip().getDestination();
    }

    /** Nessun percorso conosciuto verso la destinazione (il deviatore usa l'uscita di default). */
    void notifyNoRoute();

    /** Il viaggio non può continuare (portale non collegato, troppi deviatori...). */
    void stopTrip(Component message);
}
