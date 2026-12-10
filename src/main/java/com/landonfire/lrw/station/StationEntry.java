package com.landonfire.lrw.station;

import net.minecraft.network.FriendlyByteBuf;

import java.util.UUID;

/**
 * Una riga della lista stazioni come la vede UN giocatore (con il suo soprannome). Viaggia server -> client.
 * reachable = esiste un percorso conosciuto dalla stazione di partenza a questa.
 */
public record StationEntry(UUID id, String name, String nickname, String ownerName, String dimShort, int x, int y, int z,
                           boolean reachable) {

    /** Testo principale della riga: soprannome (nome) oppure solo il nome. */
    public String label() {
        return this.nickname.isEmpty() ? this.name : this.nickname + "  (" + this.name + ")";
    }

    public String coords() {
        return this.dimShort + " " + this.x + " " + this.y + " " + this.z;
    }

    public void write(FriendlyByteBuf buf) {
        buf.writeUUID(this.id);
        buf.writeUtf(this.name, StationRegistry.MAX_NAME * 4);
        buf.writeUtf(this.nickname, StationRegistry.MAX_NAME * 4);
        buf.writeUtf(this.ownerName, 64);
        buf.writeUtf(this.dimShort, 4);
        buf.writeVarInt(this.x);
        buf.writeVarInt(this.y);
        buf.writeVarInt(this.z);
        buf.writeBoolean(this.reachable);
    }

    public static StationEntry read(FriendlyByteBuf buf) {
        return new StationEntry(
                buf.readUUID(),
                buf.readUtf(StationRegistry.MAX_NAME * 4),
                buf.readUtf(StationRegistry.MAX_NAME * 4),
                buf.readUtf(64),
                buf.readUtf(4),
                buf.readVarInt(),
                buf.readVarInt(),
                buf.readVarInt(),
                buf.readBoolean()
        );
    }
}
