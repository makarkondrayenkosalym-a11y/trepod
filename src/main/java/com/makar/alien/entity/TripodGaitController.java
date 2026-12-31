package com.makar.alien.entity;

import net.minecraft.util.Mth;

/**
 * Server-authoritative clock and phase state for the three-leg walking cycle.
 *
 * Route finding decides where the tripod wants to go. This controller decides which
 * leg is supporting, unloading, lifting, reaching and planting. It deliberately does
 * not move the entity or query the world; surface contacts remain the responsibility
 * of TripodSurfaceWalker.
 */
public final class TripodGaitController {
    public static final int LEG_COUNT = 3;
    public static final float STANCE_FRACTION = 0.72F;
    public static final float STRIDE_LENGTH = 16.0F;
    public static final float STEP_LIFT = 5.0F;
    public static final float GAIT_PERIOD_TICKS = 220.0F;
    public static final float GAIT_RATE = Mth.TWO_PI / GAIT_PERIOD_TICKS;
    public static final float MAX_LANDING_FRACTION = 0.90F;
    public static final float MIN_RATE_MULTIPLIER = 0.34F;
    public static final float MAX_RATE_MULTIPLIER = 1.18F;

    public static final float SWING_SIDE_REACH = 2.3F;
    private static final float[] PHASE_OFFSETS = {
            0.0F, Mth.TWO_PI / 3.0F, Mth.TWO_PI * 2.0F / 3.0F
    };
    private static final float[] SWING_SIDE_SIGN = {-1.0F, 0.18F, 1.0F};
    private static final float SWING_SPAN = Mth.TWO_PI * (1.0F - STANCE_FRACTION);

    public enum Stage {
        SUPPORT,
        UNLOAD,
        LIFT,
        REACH,
        PLANT,
        LOAD
    }

    /** Immutable sample shared by the server stepper and the client pose solver. */
    public static final class LegSample {
        public final Stage stage;
        public final boolean swinging;
        public final float stanceProgress;
        public final float swingProgress;
        public final float strideOffset;
        public final float supportWeight;

        private LegSample(Stage stage, boolean swinging, float stanceProgress,
                          float swingProgress, float strideOffset, float supportWeight) {
            this.stage = stage;
            this.swinging = swinging;
            this.stanceProgress = stanceProgress;
            this.swingProgress = swingProgress;
            this.strideOffset = strideOffset;
            this.supportWeight = supportWeight;
        }
    }

    private float phase;
    private float rate = GAIT_RATE;
    private boolean advanceAllowed = true;

    public float phase() {
        return phase;
    }

    public float rate() {
        return rate;
    }

    public void setAdvanceAllowed(boolean allowed) {
        this.advanceAllowed = allowed;
    }

    public boolean canAdvance() {
        return advanceAllowed;
    }

    /**
     * Advance only after the previous server movement was accepted. This couples foot
     * phase to actual chassis progress instead of letting legs cycle in place against
     * a blocked body.
     */
    public void advance() {
        if (advanceAllowed) {
            phase = wrap(phase + rate);
        }
    }

    /** A stopping tripod may finish an already lifted foot before freezing. */
    public void advanceStopping() {
        rate = Mth.lerp(0.16F, rate, GAIT_RATE * 0.58F);
        phase = wrap(phase + rate);
    }

    public void updateRate(double remainingDistance, float yawDelta) {
        // Begin braking before the body reaches its stand-off point.
        float approach = Mth.clamp((float) ((remainingDistance - 2.5D) / 18.0D), 0.0F, 1.0F);
        float distanceMultiplier = Mth.lerp(approach, 0.38F, MAX_RATE_MULTIPLIER);
        float turnLoad = Mth.clamp(Math.abs(yawDelta) / 105.0F, 0.0F, 1.0F);
        float turnMultiplier = 1.0F - turnLoad * 0.32F;
        float targetMultiplier = Mth.clamp(distanceMultiplier * turnMultiplier,
                MIN_RATE_MULTIPLIER, MAX_RATE_MULTIPLIER);
        rate = Mth.lerp(0.12F, rate, GAIT_RATE * targetMultiplier);
    }

    public float speedMultiplier() {
        return Mth.clamp(rate / GAIT_RATE, MIN_RATE_MULTIPLIER, MAX_RATE_MULTIPLIER);
    }

    /** Exact forward travel per tick during the planted support sweep. */
    public double strideSpeedPerTick() {
        return STRIDE_LENGTH * rate / (Mth.TWO_PI * STANCE_FRACTION);
    }

    public LegSample sample(int legIndex) {
        if (legIndex < 0 || legIndex >= LEG_COUNT) {
            return new LegSample(Stage.SUPPORT, false, 0.0F, 0.0F, 0.0F, 1.0F);
        }

        float legPhase = wrap(phase + PHASE_OFFSETS[legIndex]);
        float stanceEnd = Mth.TWO_PI * STANCE_FRACTION;
        if (legPhase < stanceEnd) {
            float stance = Mth.clamp(legPhase / stanceEnd, 0.0F, 1.0F);
            boolean unloading = stance >= 0.82F;
            float unload = unloading ? quinticEase((stance - 0.82F) / 0.18F) : 0.0F;
            float stride = -STRIDE_LENGTH * 0.5F + stance * STRIDE_LENGTH;
            return new LegSample(unloading ? Stage.UNLOAD : Stage.SUPPORT, false,
                    stance, 0.0F, stride, 1.0F - unload * 0.78F);
        }

        float swing = Mth.clamp((legPhase - stanceEnd) / SWING_SPAN, 0.0F, 1.0F);
        Stage stage;
        if (swing < 0.30F) {
            stage = Stage.LIFT;
        } else if (swing < 0.68F) {
            stage = Stage.REACH;
        } else if (swing < 0.94F) {
            stage = Stage.PLANT;
        } else {
            stage = Stage.LOAD;
        }
        float stride = STRIDE_LENGTH * 0.5F - swing * STRIDE_LENGTH;
        return new LegSample(stage, true, 1.0F, swing, stride, 0.0F);
    }

    /**
     * A heavy leg first gathers a short distance under the chassis, then drives forward.
     * The small negative lead-in makes the step read as a deliberate weight-loaded action
     * instead of a foot sliding immediately along a straight rail.
     */
    public static float swingReach(float progress) {
        float p = Mth.clamp(progress, 0.0F, 1.0F);
        if (p <= 0.20F) {
            return -0.06F * quinticEase(p / 0.20F);
        }
        return -0.06F + 1.06F * quinticEase((p - 0.20F) / 0.80F);
    }

    /**
     * Gather the toe early, hold it through the forward reach, then lower it with a
     * longer braking arc. All endpoints have zero vertical velocity.
     */
    public static float swingLiftFactor(float progress) {
        float p = Mth.clamp(progress, 0.0F, 1.0F);
        if (p <= 0.30F) {
            return quinticEase(p / 0.30F);
        }
        if (p <= 0.66F) {
            return 1.0F;
        }
        // Hold the 5-block lift through the forward throw, then lower the giant
        // sole through a long braking arc before the chassis accepts the load.
        return quinticEase((1.0F - p) / 0.34F);
    }

    public static net.minecraft.world.phys.Vec3 swingSideOffset(int legIndex,
                                                                 float progress,
                                                                 float yawDegrees) {
        if (legIndex < 0 || legIndex >= LEG_COUNT) {
            return net.minecraft.world.phys.Vec3.ZERO;
        }
        float arc = Mth.sin(Mth.clamp(progress, 0.0F, 1.0F) * Mth.PI);
        float distance = SWING_SIDE_REACH * SWING_SIDE_SIGN[legIndex] * arc * arc;
        float yaw = yawDegrees * Mth.DEG_TO_RAD;
        return new net.minecraft.world.phys.Vec3(
                Mth.cos(yaw) * distance, 0.0D, Mth.sin(yaw) * distance);
    }

    private static float quinticEase(float value) {
        float t = Mth.clamp(value, 0.0F, 1.0F);
        return t * t * t * (t * (t * 6.0F - 15.0F) + 10.0F);
    }

    private static float wrap(float value) {
        return (value % Mth.TWO_PI + Mth.TWO_PI) % Mth.TWO_PI;
    }
}
