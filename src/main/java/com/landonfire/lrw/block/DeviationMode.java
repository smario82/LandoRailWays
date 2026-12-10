package com.landonfire.lrw.block;

import net.minecraft.util.StringRepresentable;

/**
 * Modo del binario deviatore, riferito al suo "lato speciale" (proprietà facing):
 * - ENTRY: il lato speciale è l'UNICA ENTRATA, gli altri 3 lati sono uscite (diramazione);
 * - EXIT:  il lato speciale è l'UNICA USCITA, gli altri 3 lati sono entrate (confluenza).
 */
public enum DeviationMode implements StringRepresentable {
    ENTRY("in"),
    EXIT("out");

    private final String name;

    DeviationMode(String name) {
        this.name = name;
    }

    @Override
    public String getSerializedName() {
        return this.name;
    }
}
