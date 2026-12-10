package com.landonfire.lrw.network;

import com.landonfire.lrw.LandoRailWay;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/** Client -> server: modifica fatta nella GUI del binario deviatore. */
public record DeviationActionPayload(int containerId, int action, int value) implements CustomPacketPayload {

    /** value = lato (Direction.get2DDataValue) che diventa l'UNICA ENTRATA. */
    public static final int SET_ENTRY = 0;
    /** value = lato (Direction.get2DDataValue) che diventa l'UNICA USCITA. */
    public static final int SET_EXIT = 1;
    /** value = ordinal di DeviationBranch (ramo di default / mostrato). */
    public static final int SET_BRANCH = 2;

    public static final Type<DeviationActionPayload> TYPE =
            new Type<>(Identifier.fromNamespaceAndPath(LandoRailWay.MOD_ID, "deviation_action"));

    public static final StreamCodec<FriendlyByteBuf, DeviationActionPayload> STREAM_CODEC =
            StreamCodec.ofMember(DeviationActionPayload::write, DeviationActionPayload::read);

    public void write(FriendlyByteBuf buf) {
        buf.writeVarInt(this.containerId);
        buf.writeVarInt(this.action);
        buf.writeVarInt(this.value);
    }

    public static DeviationActionPayload read(FriendlyByteBuf buf) {
        return new DeviationActionPayload(buf.readVarInt(), buf.readVarInt(), buf.readVarInt());
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
