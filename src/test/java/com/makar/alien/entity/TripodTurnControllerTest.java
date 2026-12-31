package com.makar.alien.entity;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertTrue;

class TripodTurnControllerTest {
    @Test
    void largeHeadingErrorAcceleratesIntoTurnInsteadOfSnapping() {
        TripodTurnController turn = new TripodTurnController();
        float firstStep = turn.tick(120.0F);
        assertTrue(firstStep > 0.0F && firstStep < 0.10F);
        float step = firstStep;
        for (int i = 0; i < 40; i++) step = turn.tick(120.0F);
        assertTrue(step <= TripodTurnController.MAX_TURN_RATE);
        assertTrue(step > firstStep);
    }

    @Test
    void reversingSteeringBrakesBeforeChangingDirection() {
        TripodTurnController turn = new TripodTurnController();
        float step = 0.0F;
        for (int i = 0; i < 30; i++) step = turn.tick(90.0F);
        assertTrue(step > 0.0F);
        float firstReverseStep = turn.tick(-90.0F);
        assertTrue(firstReverseStep >= 0.0F);
    }

    @Test
    void turnRateSettlesWhenTheTargetHeadingIsReached() {
        TripodTurnController turn = new TripodTurnController();
        for (int i = 0; i < 50; i++) turn.tick(0.0F);
        assertTrue(Math.abs(turn.angularVelocity()) < 0.08F);
    }
}
