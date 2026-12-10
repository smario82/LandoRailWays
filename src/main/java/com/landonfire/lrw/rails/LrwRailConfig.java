package com.landonfire.lrw.rails;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.mojang.logging.LogUtils;
import net.neoforged.fml.loading.FMLPaths;
import org.slf4j.Logger;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Velocità dei binari veloci (come in NETro), in blocchi per tick.
 * File: config/lrw_rails.json. Modificabile con /lrw binari set e /lrw binari ricarica.
 */
public final class LrwRailConfig {

    private static final Logger LOGGER = LogUtils.getLogger();
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Path CONFIG_PATH = FMLPaths.CONFIGDIR.get().resolve("lrw_rails.json");

    public static ConfigData DATA = new ConfigData();

    public static class ConfigData {
        public double copper_speed = 1.2;
        public double emerald_speed = 1.6;
        public double diamond_speed = 2.6;
        public double netherite_speed = 4.0;
    }

    private LrwRailConfig() {}

    public static void load() {
        try {
            if (Files.exists(CONFIG_PATH)) {
                ConfigData loaded = GSON.fromJson(Files.readString(CONFIG_PATH), ConfigData.class);
                if (loaded != null) {
                    DATA = loaded;
                }
            } else {
                save();
            }
        } catch (IOException | RuntimeException e) {
            LOGGER.error("[lrw] Impossibile leggere {}", CONFIG_PATH, e);
        }
    }

    public static void save() {
        try {
            Files.createDirectories(CONFIG_PATH.getParent());
            Files.writeString(CONFIG_PATH, GSON.toJson(DATA));
        } catch (IOException e) {
            LOGGER.error("[lrw] Impossibile salvare {}", CONFIG_PATH, e);
        }
    }
}
