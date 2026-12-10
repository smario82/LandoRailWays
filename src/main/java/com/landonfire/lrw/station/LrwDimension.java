package com.landonfire.lrw.station;

import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

/** Le dimensioni in cui la rete LRW funziona. L'End (e le dimensioni di altre mod) sono escluse. */
public enum LrwDimension {
    OVERWORLD("overworld", "O", Level.OVERWORLD),
    NETHER("nether", "N", Level.NETHER);

    private final String code;
    private final String shortName;
    private final ResourceKey<Level> key;

    LrwDimension(String code, String shortName, ResourceKey<Level> key) {
        this.code = code;
        this.shortName = shortName;
        this.key = key;
    }

    public String code() { return this.code; }

    /** Lettera mostrata nella GUI accanto alle coordinate. */
    public String shortName() { return this.shortName; }

    public ResourceKey<Level> key() { return this.key; }

    @Nullable
    public ServerLevel level(MinecraftServer server) {
        return server.getLevel(this.key);
    }

    /** @return la dimensione LRW del livello, oppure null se la rete non è ammessa lì (End, mod). */
    @Nullable
    public static LrwDimension of(Level level) {
        for (LrwDimension d : values()) {
            if (level.dimension().equals(d.key)) return d;
        }
        return null;
    }

    @Nullable
    public static LrwDimension fromCode(String code) {
        for (LrwDimension d : values()) {
            if (d.code.equals(code)) return d;
        }
        return null;
    }
}
