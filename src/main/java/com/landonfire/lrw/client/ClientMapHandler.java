package com.landonfire.lrw.client;

import com.landonfire.lrw.network.MapRequestPayload;
import com.landonfire.lrw.network.NetworkMapPayload;
import net.minecraft.client.Minecraft;
import net.minecraft.network.protocol.common.ServerboundCustomPayloadPacket;

/** Lato client della mappa: richiesta al server e apertura della schermata. */
public final class ClientMapHandler {

    private ClientMapHandler() {}

    /** Arrivata la mappa dal server: apre la schermata, oppure aggiorna quella già aperta. */
    public static void open(NetworkMapPayload payload) {
        Minecraft mc = Minecraft.getInstance();
        NetworkMapScreen screen;
        if (mc.gui.screen() instanceof NetworkMapScreen open) {
            screen = open;
            screen.setData(payload);
        } else {
            screen = new NetworkMapScreen(payload);
            mc.gui.setScreen(screen);
        }
        if (!payload.focusFrom().isEmpty()) {
            screen.focusRoute(payload.focusFrom(), payload.focusTo());
        }
    }

    /** Arrivate le posizioni dei vagonetti: le passa alla mappa se è aperta. */
    public static void carts(com.landonfire.lrw.network.CartsPayload payload) {
        if (Minecraft.getInstance().gui.screen() instanceof NetworkMapScreen screen) {
            screen.setCarts(payload.carts());
        }
    }

    /** Chiede le posizioni dei vagonetti al server. */
    public static void requestCarts() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.getConnection() != null) {
            mc.getConnection().send(new ServerboundCustomPayloadPacket(com.landonfire.lrw.network.CartsRequestPayload.INSTANCE));
        }
    }

    /** Chiede la mappa al server (tasto della mappa o pulsante "Aggiorna"). */
    public static void request() {
        request("", "");
    }

    /** Chiede la mappa con il percorso fromStation -> toStation (UUID) già evidenziato. */
    public static void request(String fromStation, String toStation) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.getConnection() != null) {
            mc.getConnection().send(new ServerboundCustomPayloadPacket(new MapRequestPayload(fromStation, toStation)));
        }
    }
}
