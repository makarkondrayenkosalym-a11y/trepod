package com.makar.alien.entity;

import org.junit.jupiter.api.Test;

import java.util.EnumSet;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TripodGaitControllerTest {

    @Test
    void neverLiftsMoreThanOneLegAndAlwaysKeepsTwoSupports() {
        TripodGaitController gait = new TripodGaitController();
        EnumSet<TripodGaitController.Stage> observed = EnumSet.noneOf(TripodGaitController.Stage.class);

        for (int tick = 0; tick < 480; tick++) {
            int swinging = 0;
            int supporting = 0;
            for (int leg = 0; leg < TripodGaitController.LEG_COUNT; leg++) {
                TripodGaitController.LegSample sample = gait.sample(leg);
                observed.add(sample.stage);
                if (sample.swinging) {
                    swinging++;
                    assertTrue(sample.swingProgress >= 0.0F && sample.swingProgress <= 1.0F);
                    if (sample.stage == TripodGaitController.Stage.LOAD) {
                        assertTrue(sample.supportWeight == 0.0F);
                    }
                } else {
                    if (sample.stage == TripodGaitController.Stage.UNLOAD
                            && sample.stanceProgress > 0.95F) {
                        assertTrue(sample.supportWeight < 0.5F);
                    }
                    supporting++;
                    assertTrue(sample.stanceProgress >= 0.0F && sample.stanceProgress <= 1.0F);
                }
                assertTrue(sample.strideOffset >= -TripodGaitController.STRIDE_LENGTH * 0.5F - 0.001F);
                assertTrue(sample.strideOffset <= TripodGaitController.STRIDE_LENGTH * 0.5F + 0.001F);
            }
            assertTrue(swinging <= 1, "Two legs must never swing simultaneously at tick " + tick);
            assertTrue(supporting >= 2, "Two real support feet must remain at tick " + tick);
            gait.advance();
        }

        assertTrue(observed.contains(TripodGaitController.Stage.SUPPORT));
        assertTrue(observed.contains(TripodGaitController.Stage.UNLOAD));
        assertTrue(observed.contains(TripodGaitController.Stage.LIFT));
        assertTrue(observed.contains(TripodGaitController.Stage.REACH));
        assertTrue(observed.contains(TripodGaitController.Stage.PLANT));
        assertTrue(observed.contains(TripodGaitController.Stage.LOAD));
    }

    @Test
    void cinematicStrideHasLongReachAndAHighLift() {
        assertEquals(16.0F, TripodGaitController.STRIDE_LENGTH, 0.001F);
        assertEquals(5.0F, TripodGaitController.STEP_LIFT, 0.001F);
        assertEquals(0.72F, TripodGaitController.STANCE_FRACTION, 0.001F);
        assertEquals(220.0F, TripodGaitController.GAIT_PERIOD_TICKS, 0.001F);
        assertEquals(0.90F, TripodGaitController.MAX_LANDING_FRACTION, 0.001F);
        assertTrue(TripodGaitController.swingLiftFactor(0.52F) > 0.99F,
                "The foot must stay high through most of its forward reach");
        assertTrue(TripodGaitController.swingSideOffset(0, 0.5F, 0.0F).length() > 2.0D);
    }

    @Test
    void groundedSweepUsesEnoughSamplesForTheLongCinematicArc() {
        assertEquals(15, TripodSurfaceWalker.SWING_COLLISION_SAMPLES);
    }

    @Test
    void swingGathersBeforeDrivingIntoItsLongForwardReach() {
        assertTrue(TripodGaitController.swingReach(0.20F) < 0.0F,
                "The heavy foot should gather briefly before its forward throw");
        assertTrue(TripodGaitController.swingReach(0.70F) > 0.5F,
                "Most of the forward reach should happen after the gathering phase");
        assertEquals(1.0F, TripodGaitController.swingReach(1.0F), 0.00001F);
    }

    @Test
    void blockedChassisHoldsTheGaitPhaseUntilMovementCanResume() {
        TripodGaitController gait = new TripodGaitController();
        gait.setAdvanceAllowed(false);
        float blockedPhase = gait.phase();
        for (int i = 0; i < 50; i++) {
            gait.advance();
        }
        assertEquals(blockedPhase, gait.phase(), 0.000001F);

        gait.setAdvanceAllowed(true);
        gait.advance();
        assertTrue(gait.phase() > blockedPhase);
    }

    @Test
    void strideSpeedMatchesThePlantedDuration() {
        TripodGaitController gait = new TripodGaitController();
        double expected = TripodGaitController.STRIDE_LENGTH
                / (TripodGaitController.GAIT_PERIOD_TICKS * TripodGaitController.STANCE_FRACTION);
        assertEquals(expected, gait.strideSpeedPerTick(), 0.000001D);
    }
    @Test
    void gaitBrakesAsTheTripodApproachesItsDestination() {
        TripodGaitController gait = new TripodGaitController();
        gait.updateRate(120.0D, 0.0F);
        float cruiseRate = gait.rate();
        for (int i = 0; i < 80; i++) {
            gait.updateRate(4.0D, 0.0F);
        }
        assertTrue(gait.rate() < cruiseRate * 0.75F,
                "The stride cadence should visibly brake before the stand-off distance");
        assertTrue(gait.rate() >= TripodGaitController.GAIT_RATE
                * TripodGaitController.MIN_RATE_MULTIPLIER);
    }
}
