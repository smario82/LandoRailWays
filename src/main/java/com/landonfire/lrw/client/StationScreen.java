package com.landonfire.lrw.client;

import com.landonfire.lrw.menu.StationMenu;
import com.landonfire.lrw.network.StationActionPayload;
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

/**
 * GUI del blocco stazione.
 * - Modalità REGISTRAZIONE (stazione appena piazzata): campo nome + "Registra".
 * - Modalità PARTENZA: lista destinazioni, soprannome personale, rinomina (proprietario/op), "Parti".
 */
public class StationScreen extends AbstractContainerScreen<StationMenu> {

    private static final int W = 256;
    private static final int H = 230;
    private static final int ROWS = 8;
    private static final int ROW_H = 13;
    private static final int LIST_X = 8;
    private static final int LIST_Y = 20;
    private static final int LIST_W = 226;

    private static final int DARK = 0xFF404040;

    private final List<EditBox> editBoxes = new ArrayList<>();
    private final List<RowButton> rows = new ArrayList<>();

    private boolean requestedList = false;
    private int seenVersion = -1;
    private int listScroll = 0;
    private UUID selected;

    // Testi dei campi: sopravvivono alla ricostruzione dei widget (resize)
    private String nameText = "";
    private String nickText = "";
    private boolean transitValue;

    private EditBox nameBox;
    private EditBox nickBox;
    private Button registerButton;
    private Button saveNickButton;
    private Button renameButton;
    private Button departButton;

    public StationScreen(StationMenu menu, Inventory playerInventory, Component title) {
        super(menu, playerInventory, title, W, H);
        this.selected = menu.getHeader().lastDestination();
        this.nameText = menu.getHeader().thisName();
        this.transitValue = menu.getHeader().transit();
    }

    private boolean isSetup() {
        return this.menu.getHeader().setup();
    }

    // ------------------------------------------------------------------ widget

    @Override
    protected void init() {
        super.init();
        this.editBoxes.clear();
        this.rows.clear();
        this.nameBox = null;
        this.nickBox = null;
        this.registerButton = null;
        this.saveNickButton = null;
        this.renameButton = null;
        this.departButton = null;

        if (isSetup()) {
            buildSetup();
        } else {
            if (!this.requestedList) {
                this.requestedList = true;
                send(StationActionPayload.REFRESH, "", "");
            }
            buildDeparture();
        }
        this.seenVersion = this.menu.getListVersion();
        updateStates();
    }

    private void buildSetup() {
        this.nameBox = newEditBox(this.leftPos + 8, this.topPos + 34, W - 16, 16);
        this.nameBox.setValue(this.nameText);
        this.nameBox.setResponder(text -> this.nameText = text);
        this.setInitialFocus(this.nameBox);

        this.registerButton = Button.builder(Component.translatable("gui.lrw.station.register"),
                        btn -> send(StationActionPayload.REGISTER, "", this.nameText))
                .bounds(this.leftPos + 8, this.topPos + H - 28, W - 16, 20).build();
        this.addRenderableWidget(this.registerButton);
    }

    private void buildDeparture() {
        for (int i = 0; i < ROWS; i++) {
            RowButton row = new RowButton(this.leftPos + LIST_X, this.topPos + LIST_Y + i * ROW_H, LIST_W, ROW_H - 1, i);
            this.rows.add(row);
            this.addRenderableWidget(row);
        }
        this.addRenderableWidget(Button.builder(Component.literal("▲"), btn -> scroll(-1))
                .bounds(this.leftPos + LIST_X + LIST_W + 4, this.topPos + LIST_Y, 14, 16).build());
        this.addRenderableWidget(Button.builder(Component.literal("▼"), btn -> scroll(1))
                .bounds(this.leftPos + LIST_X + LIST_W + 4, this.topPos + LIST_Y + ROWS * ROW_H - 17, 14, 16).build());

        // Soprannome personale della stazione selezionata
        this.nickBox = newEditBox(this.leftPos + 72, this.topPos + 128, 118, 16);
        this.nickBox.setValue(this.nickText);
        this.nickBox.setResponder(text -> this.nickText = text);
        this.saveNickButton = Button.builder(Component.translatable("gui.lrw.station.save"), btn -> {
                    if (this.selected != null) send(StationActionPayload.SET_NICKNAME, this.selected.toString(), this.nickText);
                })
                .bounds(this.leftPos + 194, this.topPos + 127, 54, 18).build();
        this.addRenderableWidget(this.saveNickButton);

        // Nome pubblico di QUESTA stazione (solo proprietario / operatori)
        if (this.menu.getHeader().canEdit()) {
            this.nameBox = newEditBox(this.leftPos + 72, this.topPos + 150, 118, 16);
            this.nameBox.setValue(this.nameText);
            this.nameBox.setResponder(text -> this.nameText = text);
            this.renameButton = Button.builder(Component.translatable("gui.lrw.station.rename"),
                            btn -> send(StationActionPayload.RENAME, "", this.nameText))
                    .bounds(this.leftPos + 194, this.topPos + 149, 54, 18).build();
            this.addRenderableWidget(this.renameButton);
        }

        // Transito: i vagonetti diretti altrove attraversano la stazione (spento di default)
        Checkbox transit = Checkbox.builder(Component.translatable("gui.lrw.station.transit"), this.font)
                .pos(this.leftPos + 8, this.topPos + 172)
                .selected(this.transitValue)
                .onValueChange((box, value) -> {
                    this.transitValue = value;
                    send(StationActionPayload.SET_TRANSIT, "", value ? "1" : "0");
                })
                .build();
        transit.active = this.menu.getHeader().canEdit();
        this.addRenderableWidget(transit);

        this.departButton = Button.builder(Component.translatable("gui.lrw.station.depart"), btn -> {
                    if (this.selected != null) send(StationActionPayload.DEPART, this.selected.toString(), "");
                })
                .bounds(this.leftPos + 8, this.topPos + H - 28, W - 16 - 64, 20).build();
        this.addRenderableWidget(this.departButton);

        // Apre la mappa con il percorso verso la destinazione selezionata
        this.addRenderableWidget(Button.builder(Component.translatable("gui.lrw.station.map"), btn -> {
                    ClientMapHandler.request(this.menu.getHeader().stationId().toString(),
                            this.selected == null ? "" : this.selected.toString());
                    this.onClose();
                })
                .bounds(this.leftPos + W - 8 - 60, this.topPos + H - 28, 60, 20).build());
    }

    private EditBox newEditBox(int x, int y, int width, int height) {
        EditBox box = new EditBox(this.font, x, y, width, height, Component.empty());
        box.setMaxLength(StationRegistry.MAX_NAME);
        this.editBoxes.add(box);
        this.addRenderableWidget(box);
        return box;
    }

    private void send(int action, String uuid, String text) {
        if (this.minecraft != null && this.minecraft.getConnection() != null) {
            this.minecraft.getConnection().send(new ServerboundCustomPayloadPacket(
                    new StationActionPayload(this.menu.containerId, action, uuid, text)));
        }
    }

    // ------------------------------------------------------------------ stato

    private StationEntry findEntry(UUID id) {
        if (id == null) return null;
        for (StationEntry e : this.menu.getEntries()) {
            if (e.id().equals(id)) return e;
        }
        return null;
    }

    private void select(UUID id) {
        this.selected = id;
        StationEntry e = findEntry(id);
        this.nickText = e == null ? "" : e.nickname();
        if (this.nickBox != null) this.nickBox.setValue(this.nickText);
        updateStates();
    }

    private void scroll(int delta) {
        int max = Math.max(0, this.menu.getEntries().size() - ROWS);
        this.listScroll = Math.max(0, Math.min(max, this.listScroll + delta));
        updateStates();
    }

    /** È arrivata una nuova lista dal server. */
    private void onListChanged() {
        List<StationEntry> entries = this.menu.getEntries();
        StationEntry current = findEntry(this.selected);
        if (current == null) {
            this.selected = null;
            this.nickText = "";
        } else {
            this.nickText = current.nickname();
            // Porta in vista la stazione selezionata (es. l'ultima destinazione)
            int index = entries.indexOf(current);
            if (index < this.listScroll || index >= this.listScroll + ROWS) {
                this.listScroll = Math.max(0, index - ROWS / 2);
            }
        }
        if (this.nickBox != null) this.nickBox.setValue(this.nickText);
        scroll(0);
    }

    private void updateStates() {
        boolean hasSelection = findEntry(this.selected) != null;
        if (this.registerButton != null) this.registerButton.active = !this.nameText.isBlank();
        if (this.departButton != null) {
            this.departButton.active = hasSelection;
            StationEntry sel = findEntry(this.selected);
            this.departButton.setMessage(Component.translatable(sel != null && !sel.reachable()
                    ? "gui.lrw.station.depart_unreachable" : "gui.lrw.station.depart"));
        }
        if (this.saveNickButton != null) this.saveNickButton.active = hasSelection;
        if (this.nickBox != null) this.nickBox.setEditable(hasSelection);
        if (this.renameButton != null) this.renameButton.active = !this.nameText.isBlank();
        for (RowButton row : this.rows) {
            boolean exists = row.entry() != null;
            row.visible = exists;
            row.active = exists;
        }
    }

    @Override
    public void containerTick() {
        super.containerTick();
        if (this.menu.getListVersion() != this.seenVersion) {
            this.seenVersion = this.menu.getListVersion();
            onListChanged();
        } else {
            updateStates();
        }
    }

    // ------------------------------------------------------------------ input

    @Override
    public boolean keyPressed(KeyEvent event) {
        // Mentre si scrive in un campo, i tasti (es. "E") non devono chiudere la GUI
        for (EditBox box : this.editBoxes) {
            if (box.isFocused() && !event.isEscape()) {
                if (box.keyPressed(event) || box.canConsumeInput()) {
                    return true;
                }
            }
        }
        return super.keyPressed(event);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (!isSetup()) {
            scroll(scrollY > 0 ? -1 : 1);
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    // ------------------------------------------------------------------ disegno

    @Override
    public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        graphics.fill(this.leftPos, this.topPos, this.leftPos + W, this.topPos + H, 0xFFC6C6C6);
        graphics.outline(this.leftPos, this.topPos, W, H, 0xFF000000);
        if (!isSetup()) {
            graphics.fill(this.leftPos + LIST_X - 1, this.topPos + LIST_Y - 1,
                    this.leftPos + LIST_X + LIST_W + 1, this.topPos + LIST_Y + ROWS * ROW_H, 0xFF555555);
        }
    }

    @Override
    protected void extractLabels(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
        if (isSetup()) {
            graphics.text(this.font, Component.translatable("gui.lrw.station.title.setup"), 8, 6, DARK, false);
            graphics.text(this.font, Component.translatable("gui.lrw.station.name"), 8, 22, DARK, false);
            graphics.text(this.font, Component.translatable("gui.lrw.station.help.departure"), 8, 62, DARK, false);
            graphics.text(this.font, Component.translatable("gui.lrw.station.help.arrival"), 8, 76, DARK, false);
            return;
        }

        graphics.text(this.font, Component.translatable("gui.lrw.station.title", this.menu.getHeader().thisName()), 8, 6, DARK, false);
        if (this.menu.getEntries().isEmpty()) {
            graphics.text(this.font, Component.translatable("gui.lrw.station.no_stations"), LIST_X + 4, LIST_Y + 4, 0xFFE0E0E0, false);
        }
        graphics.text(this.font, Component.translatable("gui.lrw.station.nickname"), 8, 132, DARK, false);
        if (this.menu.getHeader().canEdit()) {
            graphics.text(this.font, Component.translatable("gui.lrw.station.name"), 8, 154, DARK, false);
        }
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        super.extractRenderState(graphics, mouseX, mouseY, partialTick);
        this.extractTooltip(graphics, mouseX, mouseY);
    }

    private String fit(String text, int maxWidth) {
        if (this.font.width(text) <= maxWidth) return text;
        String s = text;
        while (!s.isEmpty() && this.font.width(s + "...") > maxWidth) {
            s = s.substring(0, s.length() - 1);
        }
        return s + "...";
    }

    // ------------------------------------------------------------------ riga della lista

    private class RowButton extends Button {
        private final int rowIndex;

        RowButton(int x, int y, int width, int height, int rowIndex) {
            super(x, y, width, height, Component.empty(), btn -> {
                StationEntry e = ((RowButton) btn).entry();
                if (e != null) StationScreen.this.select(e.id());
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
            int coordsWidth = font.width(coords);
            // Destinazioni senza percorso conosciuto: grigie e con ✘
            String label = e.reachable() ? e.label() : "✘ " + e.label();
            graphics.text(font, Component.literal(fit(label, this.width - coordsWidth - 10)),
                    this.getX() + 3, this.getY() + 2, e.reachable() ? 0xFFFFFFFF : 0xFF505050, e.reachable());
            graphics.text(font, Component.literal(coords),
                    this.getX() + this.width - coordsWidth - 3, this.getY() + 2, 0xFFD0D0D0, false);
        }
    }
}
