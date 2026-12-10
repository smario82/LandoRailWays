package com.landonfire.lrw.network;

import com.landonfire.lrw.LandoRailWay;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/** Client -> server: un'azione fatta nella GUI della stazione. */
public record StationActionPayload(int containerId, int action, String uuid, String text) implements CustomPacketPayload {

    /** Il client chiede la lista aggiornata delle stazioni. */
    public static final int REFRESH = 0;
    /** Prima configurazione: text = nome pubblico della stazione. */
    public static final int REGISTER = 1;
    /** uuid = stazione, text = soprannome personale ("" per cancellarlo). */
    public static final int SET_NICKNAME = 2;
    /** text = nuovo nome pubblico di QUESTA stazione (solo proprietario/operatori). */
    public static final int RENAME = 3;
    /** uuid = stazione di destinazione. */
    public static final int DEPART = 4;
    /** text = "1" per attivare il transito, "0" per disattivarlo (solo proprietario/operatori). */
    public static final int SET_TRANSIT = 5;

    public static final Type<StationActionPayload> TYPE =
            new Type<>(Identifier.fromNamespaceAndPath(LandoRailWay.MOD_ID, "station_action"));

    public static final StreamCodec<FriendlyByteBuf, StationActionPayload> STREAM_CODEC =
            StreamCodec.ofMember(StationActionPayload::write, StationActionPayload::read);

    public void write(FriendlyByteBuf buf) {
        buf.writeVarInt(this.containerId);
        buf.writeVarInt(this.action);
        buf.writeUtf(this.uuid, 36);
        buf.writeUtf(this.text, 256);
    }

    public static StationActionPayload read(FriendlyByteBuf buf) {
        return new StationActionPayload(buf.readVarInt(), buf.readVarInt(), buf.readUtf(36), buf.readUtf(256));
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
