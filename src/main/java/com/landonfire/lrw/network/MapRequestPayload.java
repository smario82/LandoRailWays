package com.landonfire.lrw.network;

import com.landonfire.lrw.LandoRailWay;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/**
 * Client -> server: "mandami la mappa della rete".
 * fromStation/toStation (UUID o "") = percorso da evidenziare all'apertura (pulsante "Mappa" della stazione).
 */
public record MapRequestPayload(String fromStation, String toStation) implements CustomPacketPayload {

    public static final MapRequestPayload INSTANCE = new MapRequestPayload("", "");

    public static final Type<MapRequestPayload> TYPE =
            new Type<>(Identifier.fromNamespaceAndPath(LandoRailWay.MOD_ID, "map_request"));

    public static final StreamCodec<FriendlyByteBuf, MapRequestPayload> STREAM_CODEC =
            StreamCodec.ofMember(MapRequestPayload::write, MapRequestPayload::read);

    public void write(FriendlyByteBuf buf) {
        buf.writeUtf(this.fromStation, 64);
        buf.writeUtf(this.toStation, 64);
    }

    public static MapRequestPayload read(FriendlyByteBuf buf) {
        return new MapRequestPayload(buf.readUtf(64), buf.readUtf(64));
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
