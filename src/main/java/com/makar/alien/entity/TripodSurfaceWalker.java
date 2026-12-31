package com.makar.alien.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;

/**
 * Surface graph navigation and planted-foot locomotion for the dedicated three-leg Blockbench rig.
 *
 * Two world-space foot anchors carry the chassis while the third authored leg makes a long reach.
 * Only loaded chunks are queried; this controller never force-loads terrain.
 */
public final class TripodSurfaceWalker {
    public static final int LEG_COUNT = TripodGaitController.LEG_COUNT;

    // Exact sole-centre coordinates are shared with TripodModel through TripodScale.
    // Public aliases preserve the model API; timing and phase ownership live in TripodGaitController.
    public static final float STANCE_FRACTION = TripodGaitController.STANCE_FRACTION;
    public static final float STRIDE_LENGTH = TripodGaitController.STRIDE_LENGTH;
    public static final float STEP_LIFT = TripodGaitController.STEP_LIFT;
    public static final float GAIT_RATE = TripodGaitController.GAIT_RATE;
    private static final float MIN_GAIT_MULTIPLIER = TripodGaitController.MIN_RATE_MULTIPLIER;
    private static final float MAX_GAIT_MULTIPLIER = TripodGaitController.MAX_RATE_MULTIPLIER;

    public static Vec3 swingSideOffset(int legIndex, float progress, float yawDegrees) {
        return TripodGaitController.swingSideOffset(legIndex, progress, yawDegrees);
    }

    public static float swingReach(float progress) {
        return TripodGaitController.swingReach(progress);
    }

    public static float swingLiftFactor(float progress) {
        return TripodGaitController.swingLiftFactor(progress);
    }

    public static boolean isLegActive(int index) {
        return index >= 0 && index < LEG_COUNT;
    }
    public static final int SWING_COLLISION_SAMPLES = 15;
    private static final double MAX_STEP_UP = 2.25D;
    private static final double MAX_STEP_DOWN = 3.375D;
    private static final int MAX_SEARCH_NODES = 2000;
    private static final int SURFACE_SCAN_UP = 5;
    private static final int SURFACE_SCAN_DOWN = 6;

    private final TripodEntity entity;
    private final TripodGaitController gait = new TripodGaitController();
    private final TripodTurnController turn = new TripodTurnController();
    private final Map<SurfaceColumn, List<SurfaceNode>> routeSurfaceCache = new HashMap<>();
    private final Vec3[] footAnchors = new Vec3[LEG_COUNT];
    // Raw gait coordinate at which each planted anchor was acquired.
    private final float[] footStrideBaseline = new float[LEG_COUNT];
    private final Vec3[] swingStarts = new Vec3[LEG_COUNT];
    private final Vec3[] swingTargets = new Vec3[LEG_COUNT];
    private final boolean[] footAnchorValid = new boolean[LEG_COUNT];
    private final boolean[] swingStartValid = new boolean[LEG_COUNT];
    private final boolean[] swinging = new boolean[LEG_COUNT];
    private final boolean[] swingTargetValid = new boolean[LEG_COUNT];
    private final float[] swingYaw = new float[LEG_COUNT];
    private final int[] swingProbeCooldown = new int[LEG_COUNT];
    private boolean initialized;

    private Vec3 destination;
    private List<SurfaceNode> route = Collections.emptyList();
    private int routeIndex;
    private int routeCooldown;
    private int stuckTicks;
    private boolean allowGaitAdvance = true;
    private boolean stopping;

    public TripodSurfaceWalker(TripodEntity entity) {
        this.entity = entity;
    }

    public void setDestination(Vec3 target) {
        if (target == null) {
            clearDestination();
            return;
        }
        stopping = false;
        allowGaitAdvance = true;
        if (destination == null || destination.distanceToSqr(target) > 9.0D) {
            destination = target;
            route = Collections.emptyList();
            routeIndex = 0;
            routeCooldown = 0;
        } else {
            destination = target;
        }
    }

    public void clearDestination() {
        destination = null;
        route = Collections.emptyList();
        routeIndex = 0;
        routeCooldown = 0;
        stopping = true;
    }

    public boolean isMoving() {
        return destination != null && !route.isEmpty();
    }

    public void tick() {
        if (entity.level().isClientSide || entity.isDeadOrDying()) {
            return;
        }

        entity.getNavigation().stop();

        if (!initialized) {
            initializeFeet();
        }

        if (destination == null) {
            if (stopping) {
                tickStopping();
                return;
            }
            turn.tick(0.0F);
            entity.setNoGravity(false);
            entity.setYBodyRot(entity.getYRot());
            entity.setYHeadRot(entity.getYRot());
            entity.setWalkerMotion(gait.phase(), false, gait.rate());
            return;
        }

        if (routeCooldown > 0) {
            routeCooldown--;
        }
        if (routeCooldown <= 0) {
            rebuildRoute();
            routeCooldown = 45;
        }
        if (route.isEmpty()) {
            // If the graph cannot connect two nearby surface samples, use a conservative
            // ground-following step. It still requires a real support surface and clear
            // chassis volume, so it can rescue player pursuit on open terrain without
            // walking through walls, gaps or unloaded chunks.
            if (tryDirectGroundFallback()) {
                return;
            }

            // Do not freeze the gait in the middle of recovery when route search fails.
            // Advance only the already-started step until the three-foot support window;
            // tickStopping keeps the two planted supports under the body and lands the
            // lifted foot on its verified target (or returns it to its last valid support).
            tickStopping();
            return;
        }

        // Disable gravity only while a valid planted-foot route is being traversed.
        entity.setNoGravity(true);
        entity.setDeltaMovement(Vec3.ZERO);
        entity.resetFallDistance();

        Vec3 body = entity.position();
        while (routeIndex < route.size() - 1) {
            Vec3 node = route.get(routeIndex).center();
            if (horizontalDistanceSqr(body, node) > 2.25D || Math.abs(body.y - node.y) > 1.8D) {
                break;
            }
            routeIndex++;
        }

        Vec3 waypoint = selectLookAheadWaypoint(body);
        Vec3 heading = new Vec3(waypoint.x - body.x, 0.0D, waypoint.z - body.z);
        if (heading.lengthSqr() < 0.01D) {
            heading = new Vec3(destination.x - body.x, 0.0D, destination.z - body.z);
        }
        float yawDelta = 0.0F;
        if (heading.lengthSqr() > 0.0001D) {
            heading = heading.normalize();
            float desiredYaw = (float) (Mth.atan2(-heading.x, heading.z) * Mth.RAD_TO_DEG);
            yawDelta = Mth.wrapDegrees(desiredYaw - entity.getYRot());
            applyInertialTurn(yawDelta);
        }

        double remainingDistance = Math.sqrt(horizontalDistanceSqr(body, destination));
        gait.updateRate(remainingDistance, yawDelta);
        if (allowGaitAdvance) {
            gait.advance();
        }
        updateFootCycle(waypoint.y);
        if (hasUnresolvedSwingTarget()) {
            allowGaitAdvance = false;
            entity.setWalkerMotion(gait.phase(), false, gait.rate());
            return;
        }
        Vec3 current = entity.position();
        double desiredStep = Mth.clamp(getStrideSpeedPerTick() * 0.96D, 0.12D, 0.38D);
        Vec3 next = null;

        // The two planted feet pull the colossal chassis forward. This is the primary
        // flat-ground drive path; a ground-probed step is retained only as a recovery path
        // when anchors cannot produce a clear, nonzero body displacement.
        if (Math.abs(waypoint.y - current.y) <= 1.35D) {
            next = findSupportDrivenStep(current, desiredStep * 1.04D);
            if (next == null) {
                next = findGroundedStep(heading, desiredStep);
            }
        }

        // Keep the original support-driven solver for genuine vertical surface transitions
        // (logs, trunks and raised terrain), where a flat-ground step is not appropriate.
        if (next == null && Math.abs(waypoint.y - current.y) > 1.35D) {
            Vec3 supportedBody = calculateBodyFromSupport();
            if (supportedBody != null) {
                double dy = supportedBody.y - current.y;
                Vec3 horizontalStep = calculateForwardStep(
                        current, supportedBody, getStrideSpeedPerTick() * 0.96D);
                double moveY = Mth.clamp(dy * 0.22D, -0.075D, 0.095D);
                Vec3 candidate = current.add(horizontalStep.x, moveY, horizontalStep.z);
                if (candidate.distanceToSqr(current) > 0.0001D
                        && bodyClearAt(candidate.x, candidate.y, candidate.z)) {
                    next = candidate;
                }
            }
        }

        if (next != null) {
            entity.setPos(next.x, next.y, next.z);
            entity.resetFallDistance();
            stuckTicks = 0;
            allowGaitAdvance = true;
        } else {
            // If a valid swing has already lifted, let that foot finish its safe arc and
            // plant. Freeze only before the next take-off; this avoids both in-place cycling
            // and a permanent mid-air foot when the chassis meets a temporary obstruction.
            allowGaitAdvance = hasSwingingLeg() && !hasUnresolvedSwingTarget();
            stuckTicks++;
            if (stuckTicks >= 5) {
                routeCooldown = 0;
                stuckTicks = 0;
            }
        }
        entity.setWalkerMotion(gait.phase(), next != null || hasSwingingLeg(), gait.rate());

        if (horizontalDistanceSqr(entity.position(), destination) < 6.25D
                && Math.abs(entity.getY() - destination.y) < 3.0D) {
            clearDestination();
        }
    }

    /**
     * Aim several route nodes ahead when the corridor is clear. A* returns a block-by-block
     * path; steering at every adjacent node makes a giant machine weave left/right along the
     * grid. The corridor probe keeps this shortcut honest around walls, cliffs and gaps.
     */
    private Vec3 selectLookAheadWaypoint(Vec3 body) {
        int lastCandidate = Math.min(route.size() - 1, routeIndex + 8);
        Vec3 chosen = route.get(Math.min(routeIndex, route.size() - 1)).center();
        for (int i = routeIndex + 1; i <= lastCandidate; i++) {
            Vec3 candidate = route.get(i).center();
            if (horizontalDistanceSqr(body, candidate) > 144.0D
                    || Math.abs(candidate.y - body.y) > 2.25D) {
                break;
            }
            if (!hasClearGroundCorridor(body, candidate)) {
                break;
            }
            chosen = candidate;
        }
        return chosen;
    }

    private boolean hasClearGroundCorridor(Vec3 start, Vec3 end) {
        double distance = Math.sqrt(horizontalDistanceSqr(start, end));
        int samples = Math.max(1, Mth.ceil((float) (distance / 2.0D)));
        for (int i = 1; i <= samples; i++) {
            double t = i / (double) samples;
            double x = Mth.lerp(t, start.x, end.x);
            double z = Mth.lerp(t, start.z, end.z);
            double expectedY = Mth.lerp(t, start.y, end.y);
            Vec3 support = sampleLandingSurface(x, z, expectedY);
            if (support == null || Math.abs(support.y - expectedY) > 2.25D
                    || !bodyClearAt(x, expectedY, z)) {
                return false;
            }
        }
        return true;
    }

    /** Apply angular acceleration/braking and keep Minecraft's body/head yaw in sync. */
    private void applyInertialTurn(float yawError) {
        float yawStep = turn.tick(yawError);
        if (Math.abs(yawStep) < 0.0001F) {
            return;
        }
        float yaw = entity.getYRot() + yawStep;
        entity.setYRot(yaw);
        entity.setYBodyRot(yaw);
        entity.setYHeadRot(yaw);
    }

    /**
     * Finish an already lifted step before freezing the gait. The body keeps following the
     * two planted supports while the final foot returns to the ground, avoiding mid-air snaps.
     */
    private void tickStopping() {
        if (!hasSwingingLeg()) {
            finishIdleStance();
            return;
        }

        entity.setNoGravity(true);
        entity.setDeltaMovement(Vec3.ZERO);
        entity.resetFallDistance();
        if (!hasUnresolvedSwingTarget()) {
            gait.advanceStopping();
        }
        updateFootCycle(entity.getY());
        if (hasUnresolvedSwingTarget()) {
            entity.setWalkerMotion(gait.phase(), false, gait.rate());
            return;
        }

        Vec3 supportedBody = calculateBodyFromSupport();
        if (supportedBody != null) {
            Vec3 current = entity.position();
            Vec3 horizontalStep = calculateForwardStep(current, supportedBody,
                    getStrideSpeedPerTick() * 0.92D);
            double moveY = Mth.clamp((supportedBody.y - current.y) * 0.22D, -0.055D, 0.075D);
            Vec3 next = current.add(horizontalStep.x, moveY, horizontalStep.z);
            if (isBodyClearAt(next.x, next.y, next.z)) {
                entity.setPos(next.x, next.y, next.z);
                entity.resetFallDistance();
            }
        }

        entity.setWalkerMotion(gait.phase(), true, gait.rate());
        if (!hasSwingingLeg()) {
            finishIdleStance();
        }
    }

    /**
     * Lock the walker in the all-feet-down interval only after the server's actual swing
     * state confirms every leg has landed. Clear the replicated swing marker as a final
     * guard against a client holding the last lifted pose.
     */
    private void finishIdleStance() {
        stopping = false;
        allowGaitAdvance = true;
        entity.clearWalkerSwing();
        entity.setNoGravity(false);
        entity.setDeltaMovement(Vec3.ZERO);
        entity.setWalkerMotion(gait.phase(), false, gait.rate());
    }

    private boolean hasSwingingLeg() {
        // Use the authoritative per-leg state, not a phase-only prediction. A route or
        // collision failure must never freeze a foot that is still in its recovery arc.
        for (int i = 0; i < LEG_COUNT; i++) {
            if (isLegActive(i) && swinging[i]) {
                return true;
            }
        }
        return false;
    }

    /**
     * Find a short, collision-checked step over a real loaded ground surface.
     * Several shorter probes are attempted so slab edges and uneven terrain do not
     * make the walker freeze at the first failed full-length sample.
     */
    private Vec3 findGroundedStep(Vec3 heading, double desiredDistance) {
        if (heading == null || heading.lengthSqr() < 0.0001D) {
            return null;
        }
        Vec3 direction = new Vec3(heading.x, 0.0D, heading.z).normalize();
        Vec3 current = entity.position();
        double[] backoff = {1.0D, 0.72D, 0.48D, 0.28D, 0.14D};

        for (double fraction : backoff) {
            double distance = Math.min(desiredDistance * fraction, 0.40D);
            if (distance < 0.025D) {
                continue;
            }

            double x = current.x + direction.x * distance;
            double z = current.z + direction.z * distance;
            Vec3 support = sampleLandingSurface(x, z, current.y);
            if (support == null) {
                continue;
            }

            double heightDelta = support.y - current.y;
            if (heightDelta > 1.35D || heightDelta < -1.60D) {
                continue;
            }

            // Ease onto the sampled height instead of snapping the whole 81-block rig.
            double moveY = Mth.clamp(heightDelta * 0.30D, -0.18D, 0.18D);
            Vec3 candidate = new Vec3(x, current.y + moveY, z);
            if (candidate.distanceToSqr(current) < 0.0001D) {
                continue;
            }
            if (bodyClearAt(candidate.x, candidate.y, candidate.z)) {
                return candidate;
            }
        }
        return null;
    }

    private boolean tryDirectGroundFallback() {
        Vec3 current = entity.position();
        Vec3 toTarget = new Vec3(destination.x - current.x, 0.0D, destination.z - current.z);
        double distance = toTarget.length();
        if (distance < 0.75D) {
            entity.setNoGravity(false);
            entity.setWalkerMotion(gait.phase(), false, gait.rate());
            return false;
        }

        Vec3 heading = toTarget.scale(1.0D / distance);
        float desiredYaw = (float) (Mth.atan2(-heading.x, heading.z) * Mth.RAD_TO_DEG);
        float yawDelta = Mth.wrapDegrees(desiredYaw - entity.getYRot());
        gait.updateRate(distance, yawDelta);
        applyInertialTurn(yawDelta);

        // Validate the chassis step first. A failed terrain probe must not start a new
        // airborne leg cycle that then has to be awkwardly cancelled by the stop routine.
        double desiredStep = Math.min(Mth.clamp(getStrideSpeedPerTick(), 0.12D, 0.34D), distance);
        Vec3 next = findSupportDrivenStep(current, desiredStep * 1.04D);
        if (next == null) {
            next = findGroundedStep(heading, desiredStep);
        }
        if (next == null) {
            entity.setNoGravity(false);
            entity.setWalkerMotion(gait.phase(), false, gait.rate());
            return false;
        }

        double preferredY = next.y;
        if (allowGaitAdvance) {
            gait.advance();
        }
        updateFootCycle(preferredY);
        if (hasUnresolvedSwingTarget()) {
            allowGaitAdvance = false;
            entity.setWalkerMotion(gait.phase(), false, gait.rate());
            return false;
        }
        entity.setNoGravity(true);
        entity.setDeltaMovement(Vec3.ZERO);
        entity.setPos(next.x, next.y, next.z);
        entity.resetFallDistance();
        entity.setWalkerMotion(gait.phase(), true, gait.rate());
        allowGaitAdvance = true;
        stuckTicks = 0;
        return true;
    }

    /**
     * Distance-based heavy pursuit cadence. Far targets make the machine commit to a faster,
     * longer-running march; close approaches and sharp turns slow it down to preserve control.
     */
    private float getGaitSpeedMultiplier() {
        return gait.speedMultiplier();
    }

    /** Exact forward travel per tick for the active stride duration. */
    private double getStrideSpeedPerTick() {
        return gait.strideSpeedPerTick();
    }
    private void initializeFeet() {
        double baseX = entity.getX();
        double baseZ = entity.getZ();
        double baseY = entity.getY();

        SurfaceNode centerSurface = nearestSurface(Mth.floor(baseX), Mth.floor(baseZ), baseY);
        if (centerSurface != null && Math.abs(centerSurface.y() - baseY) <= 5.0D) {
            entity.setPos(baseX, centerSurface.y(), baseZ);
            baseY = centerSurface.y();
        }

        for (int i = 0; i < footAnchors.length; i++) {
            if (!isLegActive(i)) {
                footAnchors[i] = null;
                swingStarts[i] = null;
                swingTargets[i] = null;
                footAnchorValid[i] = false;
                swingStartValid[i] = false;
                swinging[i] = false;
                swingTargetValid[i] = false;
                entity.clearWalkerFootAnchor(i);
                continue;
            }
            // Static stance uses the real authored sole position, not a phase-dependent stride.
            footStrideBaseline[i] = gait.sample(i).strideOffset;
            Vec3 offset = rotatedFootOffset(i, 0.0F);
            double x = baseX + offset.x;
            double z = baseZ + offset.z;
            footAnchors[i] = sampleLandingSurface(x, z, baseY);
            footAnchorValid[i] = footAnchors[i] != null;
            swingStartValid[i] = footAnchorValid[i];
            if (footAnchorValid[i]) {
                swingStarts[i] = footAnchors[i];
                swingTargets[i] = footAnchors[i];
                entity.setWalkerFootAnchor(i, footAnchors[i]);
            } else {
                // Neutral pose seed only: it is not a real support point or network anchor.
                footAnchors[i] = null;
                swingStarts[i] = new Vec3(x, baseY, z);
                swingTargets[i] = null;
                entity.clearWalkerFootAnchor(i);
            }
            swingTargetValid[i] = false;
        }
        initialized = true;
    }

    private void updateFootCycle(double preferredLandingY) {
        boolean[] nowSwinging = new boolean[LEG_COUNT];
        boolean[] nowSupporting = new boolean[LEG_COUNT];
        boolean[] enteringSwing = new boolean[LEG_COUNT];
        boolean[] landing = new boolean[LEG_COUNT];
        float[] phaseProgress = new float[LEG_COUNT];
        float[] supportWeights = new float[LEG_COUNT];

        for (int i = 0; i < LEG_COUNT; i++) {
            if (!isLegActive(i)) {
                continue;
            }
            TripodGaitController.LegSample sample = gait.sample(i);
            nowSwinging[i] = sample.swinging;
            nowSupporting[i] = !sample.swinging;
            phaseProgress[i] = sample.swinging ? sample.swingProgress : sample.stanceProgress;
            supportWeights[i] = sample.supportWeight;
            enteringSwing[i] = sample.swinging && !swinging[i];
            landing[i] = !sample.swinging && swinging[i];
        }

        // A completed swing locks its sole onto a confirmed collision surface. Failed probes
        // keep the previous anchor and never emit a false footfall or damage pulse.
        for (int i = 0; i < LEG_COUNT; i++) {
            if (isLegActive(i) && landing[i]) {
                if (swingTargetValid[i] && swingTargets[i] != null) {
                    footAnchors[i] = swingTargets[i];
                    footAnchorValid[i] = true;
                    footStrideBaseline[i] = -STRIDE_LENGTH * 0.5F;
                    entity.setWalkerFootAnchor(i, footAnchors[i]);
                    entity.onFootPlant(footAnchors[i]);
                } else if (swingStartValid[i] && swingStarts[i] != null) {
                    footAnchors[i] = swingStarts[i];
                    footAnchorValid[i] = true;
                    entity.setWalkerFootAnchor(i, footAnchors[i]);
                } else {
                    footAnchors[i] = null;
                    footAnchorValid[i] = false;
                    entity.clearWalkerFootAnchor(i);
                }
                entity.clearWalkerSwing();
                swingTargetValid[i] = false;
                swingStartValid[i] = false;
                swingProbeCooldown[i] = 0;
            }
        }

        Vec3 supportBody = calculateBodyFromSupport(nowSupporting, phaseProgress, supportWeights);
        if (supportBody == null) {
            supportBody = entity.position();
        }

        for (int i = 0; i < LEG_COUNT; i++) {
            if (!isLegActive(i)) {
                swinging[i] = false;
                continue;
            }

            if (swingProbeCooldown[i] > 0) {
                swingProbeCooldown[i]--;
            }
            if (enteringSwing[i]) {
                // Only a previously confirmed support can be the takeoff anchor.
                // Missing contacts are reacquired once by the throttled retry below.
                swingStarts[i] = footAnchorValid[i] ? footAnchors[i] : null;
                swingStartValid[i] = swingStarts[i] != null;
                swingYaw[i] = entity.getYRot();
                swingTargetValid[i] = false;
                swingProbeCooldown[i] = 0;
            }

            // Retry takeoff contact and landing clearance at bounded intervals.
            if (nowSwinging[i] && !swingTargetValid[i] && swingProbeCooldown[i] <= 0) {
                if (swingStarts[i] == null) {
                    Vec3 expected = entity.position().add(rotatedFootOffset(
                            i, relativeStrideOffset(STRIDE_LENGTH * 0.5F, footStrideBaseline[i])));
                    Vec3 reacquired = sampleLandingSurface(expected.x, expected.z, preferredLandingY);
                    if (reacquired != null) {
                        swingStarts[i] = reacquired;
                        swingStartValid[i] = true;
                        footAnchors[i] = reacquired;
                        footAnchorValid[i] = true;
                        entity.setWalkerFootAnchor(i, reacquired);
                    }
                }
                if (swingStarts[i] != null) {
                    Vec3 landingSurface = findSafeLanding(i, supportBody, preferredLandingY);
                    swingTargetValid[i] = landingSurface != null;
                    swingTargets[i] = landingSurface != null ? landingSurface : swingStarts[i];
                    entity.setWalkerSwing(i, swingStarts[i], swingTargets[i], swingYaw[i]);
                    swingProbeCooldown[i] = landingSurface != null ? 0 : 5;
                } else {
                    swingProbeCooldown[i] = 5;
                }
            }

            if (nowSwinging[i]) {
                if (swingStarts[i] != null) {
                    float t = phaseProgress[i];
                    entity.setWalkerSwingProgress(t);
                    float reach = swingReach(t);
                    Vec3 start = swingStarts[i];
                    Vec3 end = swingTargetValid[i] && swingTargets[i] != null
                            ? swingTargets[i] : start;
                    Vec3 interpolated = start.lerp(end, reach);
                    Vec3 sideArc = swingSideOffset(i, t, swingYaw[i]);
                    double lift = STEP_LIFT * swingLiftFactor(t)
                            * (1.0D + (getGaitSpeedMultiplier() - 1.0D) * 0.08D);
                    footAnchors[i] = interpolated.add(sideArc).add(0.0D, lift, 0.0D);
                } else {
                    footAnchors[i] = null;
                    footAnchorValid[i] = false;
                }
            }
            swinging[i] = nowSwinging[i];
        }
    }

    private boolean hasUnresolvedSwingTarget() {
        for (int i = 0; i < LEG_COUNT; i++) {
            if (swinging[i] && !swingTargetValid[i]) {
                return true;
            }
        }
        return false;
    }

    private Vec3 findSafeLanding(int legIndex, Vec3 supportBody, double preferredLandingY) {
        Vec3 start = swingStarts[legIndex];
        if (start == null) {
            return null;
        }
        Vec3 baseOffset = rotatedFootOffset(legIndex, 0.0F, swingYaw[legIndex]);
        float yaw = swingYaw[legIndex] * Mth.DEG_TO_RAD;
        Vec3 forward = new Vec3(-Mth.sin(yaw), 0.0D, Mth.cos(yaw));
        double[] reachFractions = {1.0D, 0.94D, 0.88D, 0.82D, 0.76D, 0.70D, 0.64D, 0.58D};

        for (double fraction : reachFractions) {
            // Plant ahead by the actual body travel expected during this swing.
            Vec3 proposed = supportBody.add(baseOffset)
                    .add(forward.scale(landingAdvanceDistance() * fraction));
            Vec3 surface = sampleLandingSurface(proposed.x, proposed.z, preferredLandingY);
            if (surface == null) {
                continue;
            }
            double maximumLandingDistance = STRIDE_LENGTH * TripodGaitController.MAX_LANDING_FRACTION;
            if (start.distanceToSqr(surface) > maximumLandingDistance * maximumLandingDistance) {
                continue;
            }
            if (isSwingPathClear(legIndex, start, surface)) {
                return surface;
            }
        }

        // Player-directed stomps are optional overrides. They must still fit one real
        // leg cycle and pass the same swept-volume test as an ordinary landing.
        Vec3 stomp = findPlayerStompLanding(supportBody);
        if (stomp != null
                && start.distanceToSqr(stomp) <= Math.pow(
                        STRIDE_LENGTH * TripodGaitController.MAX_LANDING_FRACTION, 2.0D)
                && isSwingPathClear(legIndex, start, stomp)) {
            return stomp;
        }
        return null;
    }

    private boolean isSwingPathClear(int legIndex, Vec3 start, Vec3 target) {
        // A longer stride and higher lift need a denser swept-volume path test.
        for (int sample = 1; sample <= SWING_COLLISION_SAMPLES; sample++) {
            float t = sample / (float) (SWING_COLLISION_SAMPLES + 1);
            float reach = swingReach(t);
            Vec3 centre = start.lerp(target, reach)
                    .add(swingSideOffset(legIndex, t, swingYaw[legIndex]))
                    .add(0.0D, STEP_LIFT * swingLiftFactor(t), 0.0D);
            // The actual lower strut below the ankle is about 11 blocks long. Sweep its
            // complete collision corridor with the foot pad; leaves remain pass-through.
            AABB toeStrutVolume = new AABB(
                    centre.x - 0.58D, centre.y + 0.02D, centre.z - 0.58D,
                    centre.x + 0.58D, centre.y + 11.2D, centre.z + 0.58D);
            AABB footPadVolume = new AABB(
                    centre.x - 1.20D, centre.y + 0.02D, centre.z - 1.20D,
                    centre.x + 1.20D, centre.y + 2.15D, centre.z + 1.20D);

            if (!isCollisionVolumeClear(toeStrutVolume) || !isCollisionVolumeClear(footPadVolume)) {
                return false;
            }
        }
        return true;
    }

    private boolean isCollisionVolumeClear(AABB volume) {
        int minX = Mth.floor(volume.minX);
        int minY = Mth.floor(volume.minY);
        int minZ = Mth.floor(volume.minZ);
        int maxX = Mth.floor(volume.maxX);
        int maxY = Mth.floor(volume.maxY);
        int maxZ = Mth.floor(volume.maxZ);
        for (BlockPos pos : BlockPos.betweenClosed(minX, minY, minZ, maxX, maxY, maxZ)) {
            if (!entity.level().hasChunkAt(pos)) {
                return false;
            }
            BlockState state = entity.level().getBlockState(pos);
            if (state.is(BlockTags.LEAVES)) {
                continue;
            }
            VoxelShape shape = state.getCollisionShape(entity.level(), pos);
            if (shape.isEmpty()) {
                continue;
            }
            for (AABB local : shape.toAabbs()) {
                if (volume.intersects(local.move(pos.getX(), pos.getY(), pos.getZ()))) {
                    return false;
                }
            }
        }
        return true;
    }

    /**
     */
    /**
     * Move the chassis from the actual planted-foot support estimate. A failed support
     * estimate or blocked candidate returns null so the caller can use the conservative
     * collision-checked ground step instead of freezing.
     */
    private Vec3 findSupportDrivenStep(Vec3 current, double maxForwardStep) {
        Vec3 supportedBody = calculateBodyFromSupport();
        if (supportedBody == null) {
            return null;
        }
        Vec3 horizontal = calculateForwardStep(current, supportedBody, maxForwardStep);
        double moveY = Mth.clamp((supportedBody.y - current.y) * 0.22D, -0.14D, 0.18D);
        Vec3 candidate = current.add(horizontal.x, moveY, horizontal.z);
        if (candidate.distanceToSqr(current) <= 0.0001D
                || !bodyClearAt(candidate.x, candidate.y, candidate.z)) {
            return null;
        }
        return candidate;
    }

    private Vec3 calculateForwardStep(Vec3 current, Vec3 supportedBody, double forwardLimit) {
        float yaw = entity.getYRot() * Mth.DEG_TO_RAD;
        double forwardX = -Mth.sin(yaw);
        double forwardZ = Mth.cos(yaw);
        double rightX = forwardZ;
        double rightZ = -forwardX;

        double dx = supportedBody.x - current.x;
        double dz = supportedBody.z - current.z;
        double forwardDelta = dx * forwardX + dz * forwardZ;
        double lateralDelta = dx * rightX + dz * rightZ;

        // The planted feet remain fixed in world space while the tower follows their load.
        // Allow a small reverse correction and a wider lateral pull so the chassis can
        // settle over its supports during a turn instead of slipping into a forward-only arc.
        double reverseLimit = Math.min(0.11D, forwardLimit * 0.28D);
        double forwardStep = Mth.clamp(forwardDelta * 0.94D, -reverseLimit, forwardLimit);
        double lateralLimit = Math.min(0.12D, forwardLimit * 0.34D);
        double lateralStep = Mth.clamp(lateralDelta * 0.46D, -lateralLimit, lateralLimit);
        return new Vec3(
                forwardX * forwardStep + rightX * lateralStep,
                0.0D,
                forwardZ * forwardStep + rightZ * lateralStep);
    }

    private Vec3 calculateBodyFromSupport() {
        boolean[] support = new boolean[LEG_COUNT];
        float[] progress = new float[LEG_COUNT];
        float[] weights = new float[LEG_COUNT];
        for (int i = 0; i < LEG_COUNT; i++) {
            if (!isLegActive(i)) {
                continue;
            }
            TripodGaitController.LegSample sample = gait.sample(i);
            support[i] = !sample.swinging;
            progress[i] = sample.stanceProgress;
            weights[i] = sample.supportWeight;
        }
        return calculateBodyFromSupport(support, progress, weights);
    }

    private Vec3 calculateBodyFromSupport(boolean[] support, float[] progress, float[] weights) {
        double sumX = 0.0D;
        double sumY = 0.0D;
        double sumZ = 0.0D;
        double totalWeight = 0.0D;
        int count = 0;
        Vec3 firstContact = null;
        Vec3 secondContact = null;

        for (int i = 0; i < LEG_COUNT; i++) {
            if (!support[i] || !footAnchorValid[i] || footAnchors[i] == null) {
                continue;
            }

            // During stance, the foot stays fixed in world space while the hip passes over it.
            // As the next leg unloads, its constraint is smoothly reduced rather than treated
            // as equally loaded with the two legs that will carry the swing.
            float strideLocalZ = relativeStrideOffset(
                    stanceStrideOffset(progress[i]), footStrideBaseline[i]);
            Vec3 offset = rotatedFootOffset(i, strideLocalZ);
            double weight = Mth.clamp(weights[i], 0.18F, 1.0F);
            sumX += (footAnchors[i].x - offset.x) * weight;
            sumY += footAnchors[i].y * weight;
            sumZ += (footAnchors[i].z - offset.z) * weight;
            totalWeight += weight;
            if (firstContact == null) {
                firstContact = footAnchors[i];
            } else if (secondContact == null) {
                secondContact = footAnchors[i];
            }
            count++;
        }

        // Two planted legs are the minimum support set for the cinematic tripod balance.
        // If either foot is missing, freeze rather than sliding on an unverified base.
        if (count < 2 || totalWeight <= 0.001D) {
            return null;
        }

        double bodyX = sumX / totalWeight;
        double bodyY = sumY / totalWeight;
        double bodyZ = sumZ / totalWeight;

        // During single-leg swing, the physical support polygon collapses to the segment
        // between the two loaded feet. Bias the chassis toward the nearest point on that line,
        // keeping a little compliance from the exact planted-foot kinematic solution.
        if (count == 2 && firstContact != null && secondContact != null) {
            double lineX = secondContact.x - firstContact.x;
            double lineZ = secondContact.z - firstContact.z;
            double lineLengthSqr = lineX * lineX + lineZ * lineZ;
            if (lineLengthSqr > 0.0001D) {
                double projection = Mth.clamp(
                        ((bodyX - firstContact.x) * lineX + (bodyZ - firstContact.z) * lineZ)
                                / lineLengthSqr, 0.0D, 1.0D);
                double stableX = firstContact.x + lineX * projection;
                double stableZ = firstContact.z + lineZ * projection;
                bodyX = Mth.lerp(0.18D, bodyX, stableX);
                bodyZ = Mth.lerp(0.18D, bodyZ, stableZ);
            }
        }
        return new Vec3(bodyX, bodyY, bodyZ);
    }

    static float stanceStrideOffset(float stanceProgress) {
        return -STRIDE_LENGTH * 0.5F
                + Mth.clamp(stanceProgress, 0.0F, 1.0F) * STRIDE_LENGTH;
    }

    static float relativeStrideOffset(float rawStride, float anchorBaseline) {
        return rawStride - anchorBaseline;
    }

    /**
     * Distance the chassis advances during the complete airborne interval.
     * strideSpeedPerTick * swingTicks simplifies to L * (1 - stance) / stance.
     * It is independent of each leg's staggered phase at entity spawn.
     */
    public static double landingAdvanceDistance() {
        return STRIDE_LENGTH * (1.0F - STANCE_FRACTION) / STANCE_FRACTION;
    }

    private Vec3 rotatedFootOffset(int index, float strideLocalZ) {
        return rotatedFootOffset(index, strideLocalZ, entity.getYRot());
    }

    private Vec3 rotatedFootOffset(int index, float strideLocalZ, float yawDegrees) {
        float renderYaw = (180.0F - yawDegrees) * Mth.DEG_TO_RAD;
        float cos = Mth.cos(renderYaw);
        float sin = Mth.sin(renderYaw);
        float localZ = TripodScale.footOffsetZ(index) + strideLocalZ;
        return new Vec3(
                cos * TripodScale.footOffsetX(index) + sin * localZ,
                0.0D,
                -sin * TripodScale.footOffsetX(index) + cos * localZ
        );
    }

    /**
     * When a player is close enough for a real foot strike, bias the next swinging leg toward
     * the player's predicted ground position. The prediction is deliberately short and the
     * final point still has to resolve to a loaded collision surface.
     */
    private Vec3 findPlayerStompLanding(Vec3 supportBody) {
        Player target = entity.level().getNearestPlayer(entity, TripodScale.STOMP_TARGET_SEARCH_RANGE);
        if (target == null || !target.isAlive() || target.isSpectator()) {
            return null;
        }

        // Keep the player-directed stomp inside the long articulated leg's practical reach.
        final double maximumStrikeReach = TripodScale.MAX_STOMP_REACH;
        double dx = target.getX() - supportBody.x;
        double dz = target.getZ() - supportBody.z;
        double targetDistance = Math.sqrt(dx * dx + dz * dz);
        if (targetDistance < 0.75D || targetDistance > maximumStrikeReach) {
            return null;
        }

        Vec3 horizontalMotion = new Vec3(
                target.getDeltaMovement().x, 0.0D, target.getDeltaMovement().z);
        double leadDistance = horizontalMotion.length();
        if (leadDistance > 0.0001D) {
            horizontalMotion = horizontalMotion.scale(Math.min(3.0D, 1.25D / leadDistance));
        }
        Vec3 predicted = target.position().add(horizontalMotion);

        double predictedDx = predicted.x - supportBody.x;
        double predictedDz = predicted.z - supportBody.z;
        double predictedDistance = Math.sqrt(predictedDx * predictedDx + predictedDz * predictedDz);
        if (predictedDistance > maximumStrikeReach) {
            double correction = maximumStrikeReach / predictedDistance;
            predicted = supportBody.add(predictedDx * correction, 0.0D, predictedDz * correction);
        }

        return sampleLandingSurface(predicted.x, predicted.z, target.getY());
    }

    private Vec3 sampleLandingSurface(double x, double z, double preferredY) {
        Level level = entity.level();
        int centerX = Mth.floor(x);
        int centerZ = Mth.floor(z);
        int centerY = Mth.floor(preferredY);
        double bestScore = Double.MAX_VALUE;
        Vec3 best = null;

        for (int by = centerY - SURFACE_SCAN_DOWN; by <= centerY + SURFACE_SCAN_UP; by++) {
            for (int dx = -1; dx <= 1; dx++) {
                for (int dz = -1; dz <= 1; dz++) {
                    BlockPos pos = new BlockPos(centerX + dx, by, centerZ + dz);
                    if (!level.hasChunkAt(pos)) {
                        continue;
                    }
                    BlockState state = level.getBlockState(pos);
                    VoxelShape shape = state.getCollisionShape(level, pos);
                    if (shape.isEmpty()) {
                        continue;
                    }
                    for (AABB bounds : shape.toAabbs()) {
                        if (bounds.maxY <= 0.02D) {
                            continue;
                        }

                        double surfaceY = by + bounds.maxY;
                        if (surfaceY - preferredY > TripodScale.SERVER_LANDING_MAX_UP
                                || preferredY - surfaceY > TripodScale.SERVER_LANDING_MAX_DOWN) {
                            continue;
                        }
                        double surfaceX = pos.getX() + Mth.clamp(x - pos.getX(), bounds.minX, bounds.maxX);
                        double surfaceZ = pos.getZ() + Mth.clamp(z - pos.getZ(), bounds.minZ, bounds.maxZ);
                        double offX = surfaceX - x;
                        double offZ = surfaceZ - z;
                        double horizontalSqr = offX * offX + offZ * offZ;
                        if (horizontalSqr > TripodScale.SERVER_LANDING_SEARCH_RADIUS_SQR) {
                            continue;
                        }

                        double score = horizontalSqr * 3.5D + Math.abs(surfaceY - preferredY) * 0.22D;
                        if ((state.is(BlockTags.LOGS) || state.is(BlockTags.LEAVES))
                                && surfaceY > preferredY + 0.25D) {
                            score -= 0.18D;
                        }
                        if (score < bestScore) {
                            bestScore = score;
                            best = new Vec3(surfaceX, surfaceY, surfaceZ);
                        }
                    }
                }
            }
        }
        return best;
    }

    private SurfaceNode nearestSurface(int x, int z, double referenceY) {
        List<SurfaceNode> candidates = surfacesAt(x, z, referenceY);
        return candidates.stream().min(Comparator.comparingDouble(node -> {
            double dy = Math.abs(node.y() - referenceY);
            return dy * 2.0D;
        })).orElse(null);
    }

    private List<SurfaceNode> surfacesAt(int x, int z, double referenceY) {
        Level level = entity.level();
        int yBucket = Mth.floor((float) referenceY / 4.0F);
        SurfaceColumn column = new SurfaceColumn(x, z, yBucket);
        List<SurfaceNode> sampled = routeSurfaceCache.get(column);
        if (sampled == null) {
            sampled = new ArrayList<>();
            int firstY = Math.max(level.getMinBuildHeight(), yBucket * 4 - 12);
            int lastY = Math.min(level.getMaxBuildHeight() - 1, yBucket * 4 + 17);

            for (int by = firstY; by <= lastY; by++) {
                BlockPos pos = new BlockPos(x, by, z);
                if (!level.hasChunkAt(pos)) {
                    continue;
                }
                BlockState state = level.getBlockState(pos);
                VoxelShape shape = state.getCollisionShape(level, pos);
                if (shape.isEmpty()) {
                    continue;
                }
                for (AABB bounds : shape.toAabbs()) {
                    if (bounds.maxY <= 0.02D
                            || bounds.minX > 0.5D || bounds.maxX < 0.5D
                            || bounds.minZ > 0.5D || bounds.maxZ < 0.5D) {
                        continue;
                    }
                    double surfaceY = by + bounds.maxY;
                    if (!bodyClearAt(x + 0.5D, surfaceY, z + 0.5D)) {
                        continue;
                    }
                    sampled.add(new SurfaceNode(x, (int) Math.round(surfaceY * 16.0D), z));
                }
            }
            routeSurfaceCache.put(column, sampled);
        }

        List<SurfaceNode> result = new ArrayList<>();
        for (SurfaceNode node : sampled) {
            if (Math.abs(node.y() - referenceY) <= 10.5D) {
                result.add(node);
            }
        }
        return result;
    }

    private boolean bodyClearAt(double x, double y, double z) {
        // Keep the central service chassis clear while scaling it with the outer rig.
        // Leaves are intentionally non-blocking so the legs can move through a canopy.
        AABB body = new AABB(x - TripodScale.BODY_CLEAR_HALF_WIDTH, y + 0.05D,
                z - TripodScale.BODY_CLEAR_HALF_WIDTH,
                x + TripodScale.BODY_CLEAR_HALF_WIDTH, y + TripodScale.BODY_CLEAR_HEIGHT,
                z + TripodScale.BODY_CLEAR_HALF_WIDTH);
        int minX = Mth.floor(body.minX);
        int minY = Mth.floor(body.minY);
        int minZ = Mth.floor(body.minZ);
        int maxX = Mth.floor(body.maxX);
        int maxY = Mth.floor(body.maxY);
        int maxZ = Mth.floor(body.maxZ);

        for (BlockPos pos : BlockPos.betweenClosed(minX, minY, minZ, maxX, maxY, maxZ)) {
            if (!entity.level().hasChunkAt(pos)) {
                return false;
            }
            BlockState state = entity.level().getBlockState(pos);
            if (state.is(BlockTags.LEAVES)) {
                continue;
            }
            VoxelShape shape = state.getCollisionShape(entity.level(), pos);
            if (shape.isEmpty()) {
                continue;
            }
            for (AABB local : shape.toAabbs()) {
                if (body.intersects(local.move(pos.getX(), pos.getY(), pos.getZ()))) {
                    return false;
                }
            }
        }
        return true;
    }

    private boolean isBodyClearAt(double x, double y, double z) {
        return bodyClearAt(x, y, z);
    }

    private void rebuildRoute() {
        routeSurfaceCache.clear();
        if (destination == null) {
            route = Collections.emptyList();
            return;
        }

        int startX = Mth.floor(entity.getX());
        int startZ = Mth.floor(entity.getZ());
        SurfaceNode start = nearestSurface(startX, startZ, entity.getY());
        if (start == null) {
            // Search a small ring if the spawn point is beside a ledge or on a non-full block.
            double best = Double.MAX_VALUE;
            for (int dx = -1; dx <= 1; dx++) {
                for (int dz = -1; dz <= 1; dz++) {
                    SurfaceNode candidate = nearestSurface(startX + dx, startZ + dz, entity.getY());
                    if (candidate == null) {
                        continue;
                    }
                    double score = Math.abs(dx) + Math.abs(dz) + Math.abs(candidate.y() - entity.getY()) * 1.5D;
                    if (score < best) {
                        best = score;
                        start = candidate;
                    }
                }
            }
        }

        SurfaceNode goal = findGoalSurface(destination);
        if (start == null || goal == null) {
            route = Collections.emptyList();
            return;
        }

        route = findPath(start, goal);
        routeIndex = route.size() > 1 ? 1 : 0;
    }

    private SurfaceNode findGoalSurface(Vec3 target) {
        int baseX = Mth.floor(target.x);
        int baseZ = Mth.floor(target.z);
        SurfaceNode best = null;
        double bestScore = Double.MAX_VALUE;
        for (int dx = -3; dx <= 3; dx++) {
            for (int dz = -3; dz <= 3; dz++) {
                for (SurfaceNode candidate : surfacesAt(baseX + dx, baseZ + dz, target.y)) {
                    double centerX = candidate.x + 0.5D;
                    double centerZ = candidate.z + 0.5D;
                    double horizontal = Math.sqrt((centerX - target.x) * (centerX - target.x)
                            + (centerZ - target.z) * (centerZ - target.z));
                    double vertical = Math.abs(candidate.y() - target.y);
                    double score = horizontal + vertical * 0.42D;
                    if (score < bestScore) {
                        bestScore = score;
                        best = candidate;
                    }
                }
            }
        }
        return best;
    }

    private List<SurfaceNode> findPath(SurfaceNode start, SurfaceNode goal) {
        PriorityQueue<QueueEntry> open = new PriorityQueue<>(Comparator.comparingDouble(entry -> entry.f));
        Map<SurfaceNode, Double> cost = new HashMap<>();
        Map<SurfaceNode, SurfaceNode> previous = new HashMap<>();
        open.add(new QueueEntry(start, heuristic(start, goal)));
        cost.put(start, 0.0D);

        SurfaceNode reached = null;
        int visited = 0;
        // Four horizontal neighbors plus the same column at other heights. The vertical
        // edges let a tripod climb a continuous trunk or stacked canopy surfaces instead of
        // requiring a side branch for every single block of elevation.
        int[][] directions = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}, {0, 0}};
        while (!open.isEmpty() && visited < MAX_SEARCH_NODES) {
            QueueEntry currentEntry = open.poll();
            SurfaceNode current = currentEntry.node;
            double currentCost = cost.getOrDefault(current, Double.MAX_VALUE);
            if (currentEntry.g > currentCost + 0.0001D) {
                continue;
            }
            if (current.equals(goal)) {
                reached = current;
                break;
            }
            visited++;

            for (int[] direction : directions) {
                int nextX = current.x + direction[0];
                int nextZ = current.z + direction[1];
                for (SurfaceNode next : surfacesAt(nextX, nextZ, current.y())) {
                    if (next.equals(current)) {
                        continue;
                    }
                    double rise = next.y() - current.y();
                    if (rise > MAX_STEP_UP || rise < -MAX_STEP_DOWN) {
                        continue;
                    }
                    double stepCost = 1.0D + Math.abs(rise) * 0.72D;
                    BlockState support = entity.level().getBlockState(
                            new BlockPos(next.x, Mth.floor(next.y() - 0.01D), next.z));
                    if (support.is(BlockTags.LOGS) || support.is(BlockTags.LEAVES)) {
                        // Slightly favor connected wood/canopy routes over a long detour around them.
                        stepCost -= 0.22D;
                    }
                    double tentative = currentCost + stepCost;
                    if (tentative + 0.0001D < cost.getOrDefault(next, Double.MAX_VALUE)) {
                        cost.put(next, tentative);
                        previous.put(next, current);
                        open.add(new QueueEntry(next, tentative + heuristic(next, goal), tentative));
                    }
                }
            }
        }

        if (reached == null) {
            return Collections.emptyList();
        }

        List<SurfaceNode> result = new ArrayList<>();
        SurfaceNode cursor = reached;
        result.add(cursor);
        while (!cursor.equals(start)) {
            cursor = previous.get(cursor);
            if (cursor == null) {
                return Collections.emptyList();
            }
            result.add(cursor);
        }
        Collections.reverse(result);
        return result;
    }

    private static double heuristic(SurfaceNode from, SurfaceNode to) {
        double dx = from.x - to.x;
        double dz = from.z - to.z;
        return Math.sqrt(dx * dx + dz * dz) + Math.abs(from.y() - to.y()) * 0.72D;
    }

    private static double horizontalDistanceSqr(Vec3 first, Vec3 second) {
        double dx = first.x - second.x;
        double dz = first.z - second.z;
        return dx * dx + dz * dz;
    }


    private static final class SurfaceColumn {
        private final int x;
        private final int z;
        private final int yBucket;

        private SurfaceColumn(int x, int z, int yBucket) {
            this.x = x;
            this.z = z;
            this.yBucket = yBucket;
        }

        @Override
        public boolean equals(Object other) {
            if (this == other) return true;
            if (!(other instanceof SurfaceColumn)) return false;
            SurfaceColumn column = (SurfaceColumn) other;
            return x == column.x && z == column.z && yBucket == column.yBucket;
        }

        @Override
        public int hashCode() {
            int result = Integer.hashCode(x);
            result = 31 * result + Integer.hashCode(z);
            result = 31 * result + Integer.hashCode(yBucket);
            return result;
        }
    }

    private static final class SurfaceNode {
        private final int x;
        private final int y16;
        private final int z;

        private SurfaceNode(int x, int y16, int z) {
            this.x = x;
            this.y16 = y16;
            this.z = z;
        }

        private double y() {
            return y16 / 16.0D;
        }

        private Vec3 center() {
            return new Vec3(x + 0.5D, y(), z + 0.5D);
        }

        @Override
        public boolean equals(Object other) {
            if (this == other) return true;
            if (!(other instanceof SurfaceNode)) return false;
            SurfaceNode node = (SurfaceNode) other;
            return x == node.x && y16 == node.y16 && z == node.z;
        }

        @Override
        public int hashCode() {
            int result = Integer.hashCode(x);
            result = 31 * result + Integer.hashCode(y16);
            result = 31 * result + Integer.hashCode(z);
            return result;
        }
    }

    private static final class QueueEntry {
        private final SurfaceNode node;
        private final double f;
        private final double g;

        private QueueEntry(SurfaceNode node, double f) {
            this(node, f, 0.0D);
        }

        private QueueEntry(SurfaceNode node, double f, double g) {
            this.node = node;
            this.f = f;
            this.g = g;
        }
    }
}
