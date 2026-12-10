package com.landonfire.lrw.client;

import com.landonfire.lrw.menu.CargoConfigMenu;
import com.landonfire.lrw.network.CargoActionPayload;
import com.landonfire.lrw.station.StationEntry;
import com.landonfire.lrw.station.StationRegistry;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Checkbox;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.common.ServerboundCustomPayloadPacket;
import net.minecraft.world.entity.player.Inventory;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** GUI del terminale merci: nome pubblico e terminale di destinazione dei vagonetti lanciati da qui. */
public class CargoConfigScreen extends AbstractContainerScreen<CargoConfigMenu> {

    private static final int W = 256;
    private static final int H = 232;
    private static final int ROWS = 8;
    private static final int ROW_H = 13;
    private static final int LIST_X = 8;
    private static final int LIST_Y = 56;
    private static final int LIST_W = 226;
    private static final int DARK = 0xFF404040;

    private final List<RowButton> rows = new ArrayList<>();
    private EditBox nameBox;
    private Button saveButton;
    private String nameText;
    private UUID selected;
    private int listScroll = 0;
    private int seenVersion = -1;
    private boolean requested = false;
    private boolean transitValue;

    public CargoConfigScreen(CargoConfigMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title, W, H);
        this.nameText = menu.getHeader().name();
        this.selected = menu.getHeader().destination();
        this.transitValue = menu.getHeader().transit();
    }

    @Override
    protected void init() {
        super.init();
        this.rows.clear();
        if (!this.requested) {
            this.requested = true;
            send(CargoActionPayload.REFRESH);
        }
        this.nameBox = new EditBox(this.font, this.leftPos + 60, this.topPos + 18, W - 68, 16, Component.empty());
        this.nameBox.setMaxLength(StationRegistry.MAX_NAME);
        this.nameBox.setValue(this.nameText);
        this.nameBox.setResponder(t -> this.nameText = t);
        this.nameBox.setEditable(this.menu.getHeader().canEdit());
        this.addRenderableWidget(this.nameBox);
        if (this.menu.getHeader().setup()) this.setInitialFocus(this.nameBox);

        for (int i = 0; i < ROWS; i++) {
            RowButton row = new RowButton(this.leftPos + LIST_X, this.topPos + LIST_Y + i * ROW_H, LIST_W, ROW_H - 1, i);
            this.rows.add(row);
            this.addRenderableWidget(row);
        }
        this.addRenderableWidget(Button.builder(Component.literal("▲"), b -> scroll(-1))
                .bounds(this.leftPos + LIST_X + LIST_W + 4, this.topPos + LIST_Y, 14, 16).build());
        this.addRenderableWidget(Button.builder(Component.literal("▼"), b -> scroll(1))
                .bounds(this.leftPos + LIST_X + LIST_W + 4, this.topPos + LIST_Y + ROWS * ROW_H - 17, 14, 16).build());

        // Transito: i vagonetti diretti altrove attraversano il terminale (spento di default; si salva con "Salva")
        Checkbox transit = Checkbox.builder(Component.translatable("gui.lrw.station.transit"), this.font)
                .pos(this.leftPos + 8, this.topPos + 164)
                .selected(this.transitValue)
                .onValueChange((box, value) -> this.transitValue = value)
                .build();
        transit.active = this.menu.getHeader().canEdit();
        this.addRenderableWidget(transit);

        this.saveButton = Button.builder(Component.translatable(this.menu.getHeader().setup()
                        ? "gui.lrw.station.register" : "gui.lrw.station.save"), b -> send(CargoActionPayload.SAVE))
                .bounds(this.leftPos + 8, this.topPos + H - 28, W - 16, 20).build();
        this.addRenderableWidget(this.saveButton);
        updateStates();
    }

    private void send(int action) {
        if (this.minecraft != null && this.minecraft.getConnection() != null) {
            this.minecraft.getConnection().send(new ServerboundCustomPayloadPacket(new CargoActionPayload(
                    this.menu.containerId, action, this.nameText == null ? "" : this.nameText,
                    this.selected == null ? "" : this.selected.toString(), this.transitValue)));
        }
    }

    private void scroll(int delta) {
        int max = Math.max(0, this.menu.getEntries().size() - ROWS);
        this.listScroll = Math.max(0, Math.min(max, this.listScroll + delta));
        updateStates();
    }

    private void updateStates() {
        boolean canEdit = this.menu.getHeader().canEdit();
        if (this.saveButton != null) this.saveButton.active = canEdit && this.nameText != null && !this.nameText.isBlank();
        for (RowButton row : this.rows) {
            boolean exists = row.entry() != null;
            row.visible = exists;
            row.active = exists && canEdit;
        }
    }

    @Override
    public void containerTick() {
        super.containerTick();
        if (this.menu.getListVersion() != this.seenVersion) {
            this.seenVersion = this.menu.getListVersion();
            scroll(0);
        }
        updateStates();
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (this.nameBox != null && this.nameBox.isFocused() && !event.isEscape()) {
            if (this.nameBox.keyPressed(event) || this.nameBox.canConsumeInput()) return true;
        }
        return super.keyPressed(event);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        scroll(scrollY > 0 ? -1 : 1);
        return true;
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        graphics.fill(this.leftPos, this.topPos, this.leftPos + W, this.topPos + H, 0xFFC6C6C6);
        graphics.outline(this.leftPos, this.topPos, W, H, 0xFF000000);
        graphics.fill(this.leftPos + LIST_X - 1, this.topPos + LIST_Y - 1,
                this.leftPos + LIST_X + LIST_W + 1, this.topPos + LIST_Y + ROWS * ROW_H, 0xFF555555);
    }

    @Override
    protected void extractLabels(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
        graphics.text(this.font, this.title, 8, 6, DARK, false);
        graphics.text(this.font, Component.translatable("gui.lrw.station.name"), 8, 22, DARK, false);
        String destName = "-";
        for (StationEntry e : this.menu.getEntries()) {
            if (e.id().equals(this.selected)) destName = e.label();
        }
        graphics.text(this.font, Component.translatable("gui.lrw.cargo.destination", destName), 8, 42, DARK, false);
        if (this.menu.getEntries().isEmpty()) {
            graphics.text(this.font, Component.translatable("gui.lrw.cargo.no_terminals"), LIST_X + 4, LIST_Y + 4, 0xFFE0E0E0, false);
        }
        graphics.text(this.font, Component.translatable("gui.lrw.cargo.help"), 8, H - 44, DARK, false);
        graphics.text(this.font, Component.translatable("gui.lrw.cargo.help2"), 8, H - 34, DARK, false);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        super.extractRenderState(graphics, mouseX, mouseY, partialTick);
        this.extractTooltip(graphics, mouseX, mouseY);
    }

    private class RowButton extends Button {
        private final int rowIndex;

        RowButton(int x, int y, int width, int height, int rowIndex) {
            super(x, y, width, height, Component.empty(), btn -> {
                StationEntry e = ((RowButton) btn).entry();
                if (e != null) {
                    // Clic sulla destinazione già scelta = nessuna destinazione
                    CargoConfigScreen.this.selected = e.id().equals(CargoConfigScreen.this.selected) ? null : e.id();
                }
            }, DEFAULT_NARRATION);
            this.rowIndex = rowIndex;
        }

        StationEntry entry() {
            List<StationEntry> entries = menu.getEntries();
            int index = listScroll + this.rowIndex;
            return index < entries.size() ? entries.get(index) : null;
        }

        @Override
        protected void extractContents(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
            StationEntry e = entry();
            if (e == null) return;
            boolean isSelected = e.id().equals(selected);
            int bg = isSelected ? 0xFFA0A0FF : (this.isHovered() ? 0xFF9B9BC8 : 0xFF8B8B8B);
            graphics.fill(this.getX(), this.getY(), this.getX() + this.width, this.getY() + this.height, bg);
            graphics.outline(this.getX(), this.getY(), this.width, this.height, 0xFF373737);
            String coords = e.coords();
            int cw = font.width(coords);
            String label = e.reachable() ? e.label() : "✘ " + e.label();
            graphics.text(font, Component.literal(label), this.getX() + 3, this.getY() + 2,
                    e.reachable() ? 0xFFFFFFFF : 0xFF505050, e.reachable());
            graphics.text(font, Component.literal(coords), this.getX() + this.width - cw - 3, this.getY() + 2, 0xFFD0D0D0, false);
        }
    }
}
