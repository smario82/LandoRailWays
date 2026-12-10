package com.landonfire.lrw.network;

import com.landonfire.lrw.LandoRailWay;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/** Client -> server: azione nella GUI di configurazione del terminale merci. */
public record CargoActionPayload(int containerId, int action, String name, String destination, boolean transit)
        implements CustomPacketPayload {

    /** Il client chiede la lista dei terminali merci. */
    public static final int REFRESH = 0;
    /** Registra/salva: name = nome pubblico, destination = UUID del terminale di destinazione ("" = nessuna), transit. */
    public static final int SAVE = 1;

    public static final Type<CargoActionPayload> TYPE =
            new Type<>(Identifier.fromNamespaceAndPath(LandoRailWay.MOD_ID, "cargo_action"));

    public static final StreamCodec<FriendlyByteBuf, CargoActionPayload> STREAM_CODEC =
            StreamCodec.ofMember(CargoActionPayload::write, CargoActionPayload::read);

    public void write(FriendlyByteBuf buf) {
        buf.writeVarInt(this.containerId);
        buf.writeVarInt(this.action);
        buf.writeUtf(this.name, 256);
        buf.writeUtf(this.destination, 64);
        buf.writeBoolean(this.transit);
    }

    public static CargoActionPayload read(FriendlyByteBuf buf) {
        return new CargoActionPayload(buf.readVarInt(), buf.readVarInt(), buf.readUtf(256), buf.readUtf(64), buf.readBoolean());
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
