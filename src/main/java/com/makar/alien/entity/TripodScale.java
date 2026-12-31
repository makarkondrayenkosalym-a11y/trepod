package com.makar.alien.entity;

/**
 * Single source of truth for the colossal tripod's visual and gameplay dimensions.
 * Keep the model, collision bounds, sensor origin and planted-foot geometry in sync.
 */
public final class TripodScale {
    private static final double RELATIVE_TO_18X = 20.25D / 18.0D;

    public static final float MODEL_SCALE = 20.25F;
    /** Converts a Blockbench pixel into world blocks (ModelPart uses 16 units per block). */
    public static final float MODEL_PIXEL_TO_BLOCK = MODEL_SCALE / 16.0F;
    public static final float FOOT_SCALE = MODEL_SCALE / 9.0F;

    // Distal sole centres from the actual transformed end faces in exxxe.bbmodel.
    private static final float[] FOOT_MODEL_X = {
            -4.19889762F, -0.23884000F, 4.97326963F
    };
    private static final float[] FOOT_MODEL_Z = {
            -5.03884000F, 1.99889584F, -5.03884000F
    };

    public static float footOffsetX(int leg) {
        if (leg < 0 || leg >= FOOT_MODEL_X.length) {
            throw new IndexOutOfBoundsException("Unknown tripod leg: " + leg);
        }
        return FOOT_MODEL_X[leg] * MODEL_PIXEL_TO_BLOCK;
    }

    public static float footOffsetZ(int leg) {
        if (leg < 0 || leg >= FOOT_MODEL_Z.length) {
            throw new IndexOutOfBoundsException("Unknown tripod leg: " + leg);
        }
        return FOOT_MODEL_Z[leg] * MODEL_PIXEL_TO_BLOCK;
    }

    public static final float ENTITY_WIDTH = (float) (24.0D * RELATIVE_TO_18X);
    public static final float ENTITY_HEIGHT = (float) (72.0D * RELATIVE_TO_18X);
    public static final float EYE_HEIGHT = (float) (50.0D * RELATIVE_TO_18X);
    public static final float RENDER_SHADOW_RADIUS = (float) (18.7D * RELATIVE_TO_18X);
    public static final double CULL_HORIZONTAL = 24.0D * RELATIVE_TO_18X;

    public static final double PLAYER_SEARCH_RANGE = 192.0D * RELATIVE_TO_18X;
    public static final double PLAYER_STOP_DISTANCE = 14.5D * RELATIVE_TO_18X;
    public static final double MAX_STOMP_REACH = 21.25D * RELATIVE_TO_18X;
    public static final double STOMP_TARGET_SEARCH_RANGE = 26.0D * RELATIVE_TO_18X;

    public static final double HEAT_RAY_RANGE = 112.0D * RELATIVE_TO_18X;
    public static final double HEAT_RAY_RADIUS = 2.65D * RELATIVE_TO_18X;
    public static final double HEAT_RAY_MIN_RANGE = 22.0D * RELATIVE_TO_18X;

    public static final double SHOCKWAVE_RADIUS = 15.5D * RELATIVE_TO_18X;
    public static final double SHOCKWAVE_HEIGHT = 6.4D * RELATIVE_TO_18X;

    public static final double BODY_CLEAR_HALF_WIDTH = 1.22D * RELATIVE_TO_18X;
    public static final double BODY_CLEAR_HEIGHT = 4.35D * RELATIVE_TO_18X;
    public static final double SERVER_LANDING_MAX_UP = 2.0D * RELATIVE_TO_18X;
    public static final double SERVER_LANDING_MAX_DOWN = 3.0D * RELATIVE_TO_18X;
    public static final double SERVER_LANDING_SEARCH_RADIUS_SQR = 1.05D * RELATIVE_TO_18X * RELATIVE_TO_18X;

    public static final int CLIENT_SURFACE_SCAN_MIN_Y = -5;
    public static final int CLIENT_SURFACE_SCAN_MAX_Y = 4;
    public static final double CLIENT_MIN_SURFACE_DELTA = -3.0D * RELATIVE_TO_18X;
    public static final double CLIENT_MAX_SURFACE_DELTA = 2.0D * RELATIVE_TO_18X;
    public static final double CLIENT_CONTACT_RADIUS = 0.72D * RELATIVE_TO_18X;
    public static final double CLIENT_LOCAL_OFFSET_LIMIT = 0.65D * RELATIVE_TO_18X;
    public static final double CLIENT_HEIGHT_DELTA_MIN = -3.0D * RELATIVE_TO_18X;
    public static final double CLIENT_HEIGHT_DELTA_MAX = 2.0D * RELATIVE_TO_18X;
    public static final double SLOPE_PROBE_OFFSET = 0.35D * RELATIVE_TO_18X;
    public static final double SLOPE_PROBE_DIAMETER = 0.70D * RELATIVE_TO_18X;

    private TripodScale() {
    }
}
