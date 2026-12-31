package com.makar.alien.entity;

import net.minecraft.util.Mth;

/**
 * Angular drive for the colossal tripod chassis.
 * Heading requests are accelerated and braked instead of applied as instant turns.
 */
public final class TripodTurnController {
    public static final float MAX_TURN_RATE = 0.72F;
    private static final float TURN_RESPONSE = 0.055F;
    private static final float TURN_BRAKE = 0.095F;
    private static final float ERROR_TO_RATE = 0.055F;

    private float angularVelocity;

    public float tick(float desiredYawDelta) {
        if (!Float.isFinite(desiredYawDelta)) {
            desiredYawDelta = 0.0F;
        }
        float targetVelocity = Mth.clamp(
                desiredYawDelta * ERROR_TO_RATE, -MAX_TURN_RATE, MAX_TURN_RATE);
        boolean accelerating = Math.signum(targetVelocity) == Math.signum(angularVelocity)
                && Math.abs(targetVelocity) > Math.abs(angularVelocity);
        float response = accelerating ? TURN_RESPONSE : TURN_BRAKE;
        angularVelocity += Mth.clamp(targetVelocity - angularVelocity, -response, response);
        if (Math.abs(desiredYawDelta) < 0.15F && Math.abs(angularVelocity) < 0.08F) {
            angularVelocity = 0.0F;
        }
        return angularVelocity;
    }

    public float angularVelocity() {
        return angularVelocity;
    }

    public void reset() {
        angularVelocity = 0.0F;
    }
}
