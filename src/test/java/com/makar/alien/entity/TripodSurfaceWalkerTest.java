package com.makar.alien.entity;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TripodSurfaceWalkerTest {

    @Test
    void staggeredStartupPhasesDoNotOffsetNeutralFootAnchors() {
        TripodGaitController gait = new TripodGaitController();
        float[] expectedRawStrides = {-8.0F, -0.5926F, 6.8148F};

        for (int leg = 0; leg < TripodGaitController.LEG_COUNT; leg++) {
            float phaseStride = gait.sample(leg).strideOffset;
            assertEquals(expectedRawStrides[leg], phaseStride, 0.08F,
                    "The startup phases really are staggered and need individual baselines");
            assertEquals(0.0F, TripodSurfaceWalker.relativeStrideOffset(
                    phaseStride, phaseStride), 0.0001F,
                    "A neutral initial anchor must have zero stride extension");
        }
    }

    @Test
    void landingRebasesTheFootAtTheBeginningOfItsNextStance() {
        float stanceStart = -TripodGaitController.STRIDE_LENGTH * 0.5F;
        assertEquals(0.0F, TripodSurfaceWalker.relativeStrideOffset(
                stanceStart, stanceStart), 0.0001F);
    }

    @Test
    void touchdownForecastUsesTheDistanceTheBodyMovesDuringSwing() {
        double advance = TripodSurfaceWalker.landingAdvanceDistance();
        assertEquals(16.0D * (1.0D - 0.72D) / 0.72D, advance, 0.0001D);
        assertEquals(6.2222D, advance, 0.001D);
        assertTrue(advance < TripodGaitController.STRIDE_LENGTH * 0.5D);
    }

    @Test
    void relativeSupportStrideBeginsAtZeroAndSweepsOneFullStride() {
        float baseline = -TripodGaitController.STRIDE_LENGTH * 0.5F;
        assertEquals(0.0F, TripodSurfaceWalker.relativeStrideOffset(
                TripodSurfaceWalker.stanceStrideOffset(0.0F), baseline), 0.0001F);
        assertEquals(TripodGaitController.STRIDE_LENGTH,
                TripodSurfaceWalker.relativeStrideOffset(
                        TripodSurfaceWalker.stanceStrideOffset(1.0F), baseline),
                0.0001F);
    }
}
