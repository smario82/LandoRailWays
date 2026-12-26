package com.landonfire.lrw.menu;

import java.util.function.Consumer;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.MenuConstructor;

/**
 * Apertura dei menu con dati extra per il client.
 * 26.4: ServerPlayer#openMenu(MenuProvider, Consumer&lt;RegistryFriendlyByteBuf&gt;) non esiste più;
 * i dati extra li scrive il MenuProvider stesso in writeClientSideData.
 */
public final class LrwMenus {

    private LrwMenus() {}

    public static void open(ServerPlayer player, Component title, MenuConstructor factory,
                            Consumer<RegistryFriendlyByteBuf> extraData) {
        player.openMenu(new MenuProvider() {
            @Override
            public Component getDisplayName() {
                return title;
            }

            @Override
            public AbstractContainerMenu createMenu(int containerId, Inventory inventory, Player p) {
                return factory.createMenu(containerId, inventory, p);
            }

            @Override
            public void writeClientSideData(AbstractContainerMenu menu, RegistryFriendlyByteBuf buffer) {
                extraData.accept(buffer);
            }
        });
    }
}
