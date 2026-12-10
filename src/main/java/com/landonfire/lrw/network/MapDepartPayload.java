package com.landonfire.lrw.network;

import com.landonfire.lrw.LandoRailWay;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/** Client -> server: pulsante "Parti" della mappa aperta da una stazione (UUID di partenza e destinazione). */
public record MapDepartPayload(String fromStation, String toStation) implements CustomPacketPayload {

    public static final Type<MapDepartPayload> TYPE =
            new Type<>(Identifier.fromNamespaceAndPath(LandoRailWay.MOD_ID, "map_depart"));

    public static final StreamCodec<FriendlyByteBuf, MapDepartPayload> STREAM_CODEC =
            StreamCodec.ofMember(MapDepartPayload::write, MapDepartPayload::read);

    public void write(FriendlyByteBuf buf) {
        buf.writeUtf(this.fromStation, 64);
        buf.writeUtf(this.toStation, 64);
    }

    public static MapDepartPayload read(FriendlyByteBuf buf) {
        return new MapDepartPayload(buf.readUtf(64), buf.readUtf(64));
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
