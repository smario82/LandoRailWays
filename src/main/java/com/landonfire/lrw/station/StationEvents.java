package com.landonfire.lrw.station;

import com.landonfire.lrw.LandoRailWay;
import com.landonfire.lrw.routing.NetworkCommands;
import com.landonfire.lrw.routing.NetworkGraph;
import com.landonfire.lrw.routing.NetworkScanner;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.server.ServerStartingEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;

/** Collega elenco stazioni, grafo della rete e comandi al ciclo di vita del server. */
@EventBusSubscriber(modid = LandoRailWay.MOD_ID)
public final class StationEvents {

    private StationEvents() {}

    @SubscribeEvent
    public static void onServerStarting(ServerStartingEvent event) {
        StationRegistry.load(event.getServer());
        NetworkScanner.reset();
        NetworkGraph.load(event.getServer());
        // Senza file: scansione subito. Con il file: scansione dopo 10 s, che ricrea i blocchi sorvegliati
        // e si accorge delle modifiche fatte mentre il server era spento.
        NetworkScanner.markDirty(NetworkGraph.exists() ? NetworkScanner.STARTUP_DEBOUNCE_TICKS : 40);
    }

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        NetworkScanner.tick(event.getServer());
    }

    @SubscribeEvent
    public static void onRegisterCommands(RegisterCommandsEvent event) {
        NetworkCommands.register(event.getDispatcher());
        com.landonfire.lrw.rails.RailCommands.register(event.getDispatcher());
    }

    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) {
        StationRegistry.save();
    }

    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event) {
        StationRegistry.unload();
        NetworkScanner.reset();
        NetworkGraph.unload();
        com.landonfire.lrw.entity.CargoTracker.reset();
    }
}
