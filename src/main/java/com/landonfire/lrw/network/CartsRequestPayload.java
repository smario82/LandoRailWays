package com.landonfire.lrw.network;

import com.landonfire.lrw.LandoRailWay;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/** Client -> server: "dove sono i vagonetti?" (inviato ogni secondo solo se la funzione è attiva sulla mappa). */
public record CartsRequestPayload() implements CustomPacketPayload {

    public static final CartsRequestPayload INSTANCE = new CartsRequestPayload();

    public static final Type<CartsRequestPayload> TYPE =
            new Type<>(Identifier.fromNamespaceAndPath(LandoRailWay.MOD_ID, "carts_request"));

    public static final StreamCodec<FriendlyByteBuf, CartsRequestPayload> STREAM_CODEC = StreamCodec.unit(INSTANCE);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
