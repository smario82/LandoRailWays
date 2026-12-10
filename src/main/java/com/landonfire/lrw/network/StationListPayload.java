package com.landonfire.lrw.network;

import com.landonfire.lrw.LandoRailWay;
import com.landonfire.lrw.station.StationEntry;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

import java.util.ArrayList;
import java.util.List;

/** Server -> client: lista delle stazioni (con i soprannomi del giocatore) per la GUI aperta. */
public record StationListPayload(int containerId, List<StationEntry> entries) implements CustomPacketPayload {

    public static final Type<StationListPayload> TYPE =
            new Type<>(Identifier.fromNamespaceAndPath(LandoRailWay.MOD_ID, "station_list"));

    public static final StreamCodec<FriendlyByteBuf, StationListPayload> STREAM_CODEC =
            StreamCodec.ofMember(StationListPayload::write, StationListPayload::read);

    public void write(FriendlyByteBuf buf) {
        buf.writeVarInt(this.containerId);
        buf.writeVarInt(this.entries.size());
        for (StationEntry e : this.entries) {
            e.write(buf);
        }
    }

    public static StationListPayload read(FriendlyByteBuf buf) {
        int containerId = buf.readVarInt();
        int size = buf.readVarInt();
        List<StationEntry> list = new ArrayList<>(Math.min(size, 4096));
        for (int i = 0; i < size; i++) {
            list.add(StationEntry.read(buf));
        }
        return new StationListPayload(containerId, list);
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
