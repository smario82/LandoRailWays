package com.landonfire.lrw.block;

import net.minecraft.core.Direction;
import net.minecraft.util.StringRepresentable;

/**
 * Quale degli altri 3 lati è collegato al lato speciale.
 * Sinistra/destra sono intese per chi viaggia ENTRANDO dal lato speciale:
 * con il lato speciale a Nord (si viaggia verso Sud) LEFT = Est e RIGHT = Ovest.
 */
public enum DeviationBranch implements StringRepresentable {
    STRAIGHT("straight"),
    LEFT("left"),
    RIGHT("right");

    private final String name;

    DeviationBranch(String name) {
        this.name = name;
    }

    @Override
    public String getSerializedName() {
        return this.name;
    }

    /** Il lato a cui porta questo ramo, dato il lato speciale. */
    public Direction side(Direction special) {
        Direction travel = special.getOpposite();
        return switch (this) {
            case STRAIGHT -> travel;
            case LEFT -> travel.getCounterClockWise();
            case RIGHT -> travel.getClockWise();
        };
    }

    /** Il ramo che collega il lato speciale con {@code other} (che deve essere diverso dal lato speciale). */
    public static DeviationBranch of(Direction special, Direction other) {
        Direction travel = special.getOpposite();
        if (other == travel) return STRAIGHT;
        if (other == travel.getCounterClockWise()) return LEFT;
        return RIGHT;
    }
}
