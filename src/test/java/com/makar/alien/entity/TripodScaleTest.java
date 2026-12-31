package com.makar.alien.entity;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class TripodScaleTest {

    @Test
    void serverAndClientShareActualBlockbenchSoleCentres() {
        assertEquals(-5.314230F, TripodScale.footOffsetX(0), 0.0001F);
        assertEquals(-6.377282F, TripodScale.footOffsetZ(0), 0.0001F);
        assertEquals(-0.302282F, TripodScale.footOffsetX(1), 0.0001F);
        assertEquals(2.529853F, TripodScale.footOffsetZ(1), 0.0001F);
        assertEquals(6.294294F, TripodScale.footOffsetX(2), 0.0001F);
        assertEquals(-6.377282F, TripodScale.footOffsetZ(2), 0.0001F);
    }

    @Test
    void invalidLegIndexCannotSilentlyUseAnotherFootPosition() {
        assertThrows(IndexOutOfBoundsException.class, () -> TripodScale.footOffsetX(-1));
        assertThrows(IndexOutOfBoundsException.class, () -> TripodScale.footOffsetZ(3));
    }
}
