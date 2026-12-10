package com.landonfire.lrw.block.entity;

import com.landonfire.lrw.LandoRailWay;
import com.landonfire.lrw.block.StationBlock;
import com.landonfire.lrw.station.StationRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

import java.util.UUID;

/**
 * Tiene solo l'UUID della stazione: nome, posizione, soprannomi e ultime destinazioni
 * stanno nell'elenco centrale (StationRegistry).
 */
public class StationBlockEntity extends BlockEntity implements StationLike {

    private UUID stationId;

    public StationBlockEntity(BlockPos pos, BlockState state) {
        super(LandoRailWay.STATION_BLOCK_ENTITY.get(), pos, state);
    }

    @Override
    public UUID getStationId() {
        if (this.stationId == null) {
            this.stationId = UUID.randomUUID();
            this.setChanged();
        }
        return this.stationId;
    }

    /** Nuovo UUID al piazzamento: un blocco copiato con i dati NBT non duplica una stazione esistente. */
    public void regenerateId() {
        this.stationId = UUID.randomUUID();
        this.setChanged();
    }

    @Override
    protected void saveAdditional(ValueOutput output) {
        super.saveAdditional(output);
        if (this.stationId != null) {
            output.putString("StationId", this.stationId.toString());
        }
    }

    @Override
    protected void loadAdditional(ValueInput input) {
        super.loadAdditional(input);
        this.stationId = StationRegistry.parse(input.getStringOr("StationId", ""));
    }

    /**
     * Blocco davvero rimosso (rotto, esploso, sostituito) -> la stazione esce dall'elenco.
     * Lo scaricamento di un chunk NON conta.
     */
    @Override
    public void setRemoved() {
        super.setRemoved();
        Level lvl = this.getLevel();
        if (lvl != null && !lvl.isClientSide() && this.stationId != null && lvl.hasChunkAt(this.getBlockPos())
                && !(lvl.getBlockState(this.getBlockPos()).getBlock() instanceof StationBlock)) {
            StationRegistry.remove(this.stationId);
        }
    }
}
