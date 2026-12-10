package com.landonfire.lrw.client;

import com.landonfire.lrw.block.DeviationBranch;
import com.landonfire.lrw.block.DeviationMode;
import com.landonfire.lrw.block.DeviationRailBlock;
import com.landonfire.lrw.menu.DeviationMenu;
import com.landonfire.lrw.network.DeviationActionPayload;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.common.ServerboundCustomPayloadPacket;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseRailBlock;
import net.minecraft.world.level.block.state.BlockState;

/**
 * GUI del binario deviatore:
 * - "Entrata unica": il lato scelto è l'unica entrata, gli altri 3 diventano uscite;
 * - "Uscita unica": il lato scelto è l'unica uscita, gli altri 3 diventano entrate;
 * - ramo di default (diramazione) / ramo mostrato (confluenza);
 * - quali lati hanno un binario collegato.
 */
public class DeviationScreen extends AbstractContainerScreen<DeviationMenu> {

    private static final int W = 232;
    private static final int H = 132;
    private static final int DARK = 0xFF404040;

    /** Ordine dei pulsanti: N, E, S, O. */
    private static final Direction[] SIDES = {Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST};

    private final Button[] entryButtons = new Button[4];
    private final Button[] exitButtons = new Button[4];
    private final Button[] branchButtons = new Button[3];

    public DeviationScreen(DeviationMenu menu, Inventory playerInventory, Component title) {
        super(menu, playerInventory, title, W, H);
    }

    @Override
    protected void init() {
        super.init();
        for (int i = 0; i < 4; i++) {
            Direction side = SIDES[i];
            this.entryButtons[i] = this.addRenderableWidget(Button.builder(sideLabel(side),
                            btn -> send(DeviationActionPayload.SET_ENTRY, side.get2DDataValue()))
                    .bounds(this.leftPos + 112 + i * 29, this.topPos + 20, 27, 18).build());
            this.exitButtons[i] = this.addRenderableWidget(Button.builder(sideLabel(side),
                            btn -> send(DeviationActionPayload.SET_EXIT, side.get2DDataValue()))
                    .bounds(this.leftPos + 112 + i * 29, this.topPos + 44, 27, 18).build());
        }
        DeviationBranch[] branches = DeviationBranch.values();
        for (int i = 0; i < 3; i++) {
            DeviationBranch branch = branches[i];
            this.branchButtons[i] = this.addRenderableWidget(Button.builder(Component.empty(),
                            btn -> send(DeviationActionPayload.SET_BRANCH, branch.ordinal()))
                    .bounds(this.leftPos + 8 + i * 73, this.topPos + 84, 70, 18).build());
        }
        updateButtons();
    }

    private static Component sideLabel(Direction side) {
        return Component.translatable("gui.lrw.side." + side.getSerializedName());
    }

    private void send(int action, int value) {
        if (this.minecraft != null && this.minecraft.getConnection() != null) {
            this.minecraft.getConnection().send(new ServerboundCustomPayloadPacket(
                    new DeviationActionPayload(this.menu.containerId, action, value)));
        }
    }

    private BlockState currentState() {
        Level level = this.minecraft == null ? null : this.minecraft.level;
        if (level == null) return null;
        BlockState state = level.getBlockState(this.menu.getPos());
        return state.getBlock() instanceof DeviationRailBlock ? state : null;
    }

    /** Il pulsante della configurazione attuale appare disattivato (= selezionato). */
    private void updateButtons() {
        BlockState state = currentState();
        if (state == null) return;
        Direction special = state.getValue(DeviationRailBlock.FACING);
        DeviationMode mode = state.getValue(DeviationRailBlock.MODE);
        DeviationBranch current = state.getValue(DeviationRailBlock.BRANCH);

        for (int i = 0; i < 4; i++) {
            boolean isSpecial = SIDES[i] == special;
            this.entryButtons[i].active = !(isSpecial && mode == DeviationMode.ENTRY);
            this.exitButtons[i].active = !(isSpecial && mode == DeviationMode.EXIT);
        }
        DeviationBranch[] branches = DeviationBranch.values();
        for (int i = 0; i < 3; i++) {
            DeviationBranch b = branches[i];
            this.branchButtons[i].setMessage(Component.translatable("gui.lrw.branch." + b.getSerializedName(),
                    sideLabel(b.side(special))));
            this.branchButtons[i].active = b != current;
        }
    }

    @Override
    public void containerTick() {
        super.containerTick();
        updateButtons();
    }

    private boolean isConnected(Direction side) {
        Level level = this.minecraft == null ? null : this.minecraft.level;
        if (level == null) return false;
        BlockPos p = this.menu.getPos().relative(side);
        return BaseRailBlock.isRail(level, p) || BaseRailBlock.isRail(level, p.below());
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        graphics.fill(this.leftPos, this.topPos, this.leftPos + W, this.topPos + H, 0xFFC6C6C6);
        graphics.outline(this.leftPos, this.topPos, W, H, 0xFF000000);
    }

    @Override
    protected void extractLabels(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
        graphics.text(this.font, this.title, 8, 6, DARK, false);
        graphics.text(this.font, Component.translatable("gui.lrw.deviation.entry"), 8, 25, DARK, false);
        graphics.text(this.font, Component.translatable("gui.lrw.deviation.exit"), 8, 49, DARK, false);

        BlockState state = currentState();
        if (state == null) return;
        boolean entryMode = state.getValue(DeviationRailBlock.MODE) == DeviationMode.ENTRY;
        graphics.text(this.font, Component.translatable(entryMode
                ? "gui.lrw.deviation.default_exit" : "gui.lrw.deviation.shown_branch"), 8, 72, DARK, false);

        // Lati collegati: verde = c'è un binario, rosso = manca
        int x = 8;
        Component label = Component.translatable("gui.lrw.deviation.connected");
        graphics.text(this.font, label, x, 112, DARK, false);
        x += this.font.width(label) + 6;
        for (Direction side : SIDES) {
            boolean ok = isConnected(side);
            Component c = Component.literal(sideLabel(side).getString() + (ok ? " ✔" : " ✘"));
            graphics.text(this.font, c, x, 112, ok ? 0xFF1E7B1E : 0xFFB02020, false);
            x += this.font.width(c) + 8;
        }
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        super.extractRenderState(graphics, mouseX, mouseY, partialTick);
        this.extractTooltip(graphics, mouseX, mouseY);
    }
}
