package com.landonfire.lrw.routing;

import com.landonfire.lrw.LandoRailWay;
import com.landonfire.lrw.station.LrwDimension;
import it.unimi.dsi.fastutil.longs.Long2ByteOpenHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.level.BlockEvent;

/**
 * Fase c4: si accorge da solo delle modifiche ai binari della rete.
 * Ogni scansione registra i blocchi dei tratti (con la forma del binario) e i punti dove un tratto
 * finisce. Qualunque cambio di blocco passa da NeighborNotifyEvent (giocatori, esplosioni,
 * binari che cadono perché manca il blocco sotto, pistoni...): se riguarda un blocco sorvegliato
 * e la firma è cambiata, la rete viene riscansionata dopo qualche secondo di calma.
 * Cambi che non toccano la forma (es. un binario alimentato che si accende) vengono ignorati.
 */
@EventBusSubscriber(modid = LandoRailWay.MOD_ID)
public final class NetworkWatcher {

    private NetworkWatcher() {}

    @SubscribeEvent
    public static void onNeighborNotify(BlockEvent.NeighborNotifyEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        LrwDimension dim = LrwDimension.of(level);
        if (dim == null) return;
        Long2ByteOpenHashMap watched = NetworkGraph.watch(dim.code());
        if (watched == null) return;

        BlockPos pos = event.getPos();
        long key = pos.asLong();
        if (!watched.containsKey(key)) return;

        byte now = NetworkScanner.signature(level, pos);
        if (now != watched.get(key)) {
            watched.put(key, now);
            NetworkScanner.markDirty(NetworkScanner.RAIL_DEBOUNCE_TICKS);
        }
    }
}
