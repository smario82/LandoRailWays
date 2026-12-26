package com.landonfire.lrw.station;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.PermissionCheck;
import net.minecraft.server.permissions.Permissions;

/**
 * Permessi da operatore (livello 2, "game master").
 * 26.4: Commands.LEVEL_GAMEMASTERS non esiste più e i requisiti dei comandi devono essere serializzabili.
 */
public final class LrwPermissions {

    /** Da usare nei comandi: .requires(Commands.hasPermission(LrwPermissions.GAMEMASTER)). */
    public static final PermissionCheck GAMEMASTER = new PermissionCheck.Require(Permissions.COMMANDS_GAMEMASTER);

    private LrwPermissions() {}

    public static boolean isGamemaster(ServerPlayer player) {
        return player.permissions().hasPermission(Permissions.COMMANDS_GAMEMASTER);
    }
}
