package com.landonfire.lrw.network;

import com.landonfire.lrw.LandoRailWay;
import com.landonfire.lrw.entity.LrwCargoMinecart;
import com.landonfire.lrw.entity.LrwCart;
import com.landonfire.lrw.station.LrwDimension;
import com.landonfire.lrw.station.StationRecord;
import com.landonfire.lrw.station.StationRegistry;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;

import java.util.ArrayList;
import java.util.List;

/** Server -> client: posizione di tutti i vagonetti LRW in viaggio (per la mappa, se la funzione è attiva). */
public record CartsPayload(List<CartInfo> carts) implements CustomPacketPayload {

    public static final byte PASSENGER = 0;
    public static final byte CARGO = 1;
    private static final int MAX_CARTS = 1000;

    /** rider = nome del giocatore a bordo ("" se vuoto); destination = nome della destinazione per chi guarda. */
    public record CartInfo(byte kind, String dim, double x, double z, String rider, String destination) {}

    public static final Type<CartsPayload> TYPE = new Type<>(Identifier.fromNamespaceAndPath(LandoRailWay.MOD_ID, "carts"));

    public static final StreamCodec<FriendlyByteBuf, CartsPayload> STREAM_CODEC =
            StreamCodec.ofMember(CartsPayload::write, CartsPayload::read);

    /** Raccoglie i vagonetti LRW caricati in Overworld e Nether. */
    public static CartsPayload build(MinecraftServer server, ServerPlayer viewer) {
        List<CartInfo> list = new ArrayList<>();
        for (LrwDimension dim : LrwDimension.values()) {
            ServerLevel level = dim.level(server);
            if (level == null) continue;
            collect(level.getEntities(LandoRailWay.LRW_MINECART.get(), e -> true), dim, viewer, list);
            collect(level.getEntities(LandoRailWay.LRW_CARGO_MINECART.get(), e -> true), dim, viewer, list);
        }
        return new CartsPayload(list);
    }

    private static void collect(List<? extends Entity> entities, LrwDimension dim, ServerPlayer viewer, List<CartInfo> out) {
        for (Entity e : entities) {
            if (out.size() >= MAX_CARTS || e.isRemoved() || !(e instanceof LrwCart cart)) continue;
            String rider = "";
            for (Entity p : e.getPassengers()) {
                if (p instanceof ServerPlayer player) {
                    rider = player.getName().getString();
                    break;
                }
            }
            StationRecord dest = StationRegistry.get(cart.getDestination());
            String destName = dest == null ? "?" : StationRegistry.displayName(dest, viewer.getUUID());
            out.add(new CartInfo(e instanceof LrwCargoMinecart ? CARGO : PASSENGER, dim.code(), e.getX(), e.getZ(), rider, destName));
        }
    }

    public void write(FriendlyByteBuf buf) {
        buf.writeVarInt(this.carts.size());
        for (CartInfo c : this.carts) {
            buf.writeByte(c.kind());
            buf.writeUtf(c.dim(), 32);
            buf.writeDouble(c.x());
            buf.writeDouble(c.z());
            buf.writeUtf(c.rider(), 64);
            buf.writeUtf(c.destination(), 256);
        }
    }

    public static CartsPayload read(FriendlyByteBuf buf) {
        int n = buf.readVarInt();
        List<CartInfo> list = new ArrayList<>(Math.min(n, MAX_CARTS));
        for (int i = 0; i < n; i++) {
            list.add(new CartInfo(buf.readByte(), buf.readUtf(32), buf.readDouble(), buf.readDouble(), buf.readUtf(64), buf.readUtf(256)));
        }
        return new CartsPayload(list);
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
