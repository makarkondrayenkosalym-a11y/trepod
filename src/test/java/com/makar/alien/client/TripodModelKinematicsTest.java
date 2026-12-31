package com.makar.alien.client;

import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TripodModelKinematicsTest {

    @Test
    void missingClientContactUsesProjectedGroundInsteadOfAuthoredRestPose() {
        Vec3 projectedGround = new Vec3(12.5D, 64.0D, -8.25D);

        Vec3 chosen = TripodModel.selectInitialVisualFootAnchor(
                false, null, null, null, projectedGround);

        assertEquals(projectedGround.x, chosen.x, 0.0D);
        assertEquals(projectedGround.y, chosen.y, 0.0D);
        assertEquals(projectedGround.z, chosen.z, 0.0D);
    }

    @Test
    void confirmedServerAnchorAndSwingStartKeepPriorityOverVisualFallback() {
        Vec3 serverAnchor = new Vec3(1.0D, 64.0D, 2.0D);
        Vec3 swingStart = new Vec3(3.0D, 65.0D, 4.0D);
        Vec3 sampledSurface = new Vec3(5.0D, 66.0D, 6.0D);
        Vec3 projectedGround = new Vec3(7.0D, 67.0D, 8.0D);

        assertEquals(serverAnchor, TripodModel.selectInitialVisualFootAnchor(
                false, serverAnchor, swingStart, sampledSurface, projectedGround));
        assertEquals(swingStart, TripodModel.selectInitialVisualFootAnchor(
                true, serverAnchor, swingStart, sampledSurface, projectedGround));
        assertEquals(sampledSurface, TripodModel.selectInitialVisualFootAnchor(
                false, null, null, sampledSurface, projectedGround));
    }

    @Test
    void ankleCorrectionIsNeutralForTheAuthoredRestPose() {
        Quaternionf hip = new Quaternionf().rotationZYX(0.13F, -0.24F, 0.31F);
        Quaternionf knee = new Quaternionf().rotationZYX(-0.08F, 0.17F, 0.05F);
        Quaternionf mid = new Quaternionf().rotationZYX(0.04F, -0.11F, 0.09F);
        Quaternionf foot = new Quaternionf().rotationZYX(-0.03F, 0.06F, -0.02F);
        Quaternionf neutralParent = new Quaternionf(hip).mul(knee).mul(mid);
        Vector3f firstLink = new Vector3f(27.55984F, 174.00599F, 0.0F);
        Vector3f secondLink = new Vector3f(18.37323F, 116.00400F, 0.0F);
        Vector3f thirdLink = new Vector3f(18.37323F, 116.00400F, 0.0F);
        Vector3f hipToSole = new Vector3f(-3.573165F, 469.46897F, 0.000203F);
        Vector3f ankleToSole = TripodModel.calculateAnkleToSoleVector(
                hip, knee, mid, firstLink, secondLink, thirdLink, hipToSole);

        Quaternionf delta = TripodModel.createFootRotationDelta(
                hip, knee, mid, foot, neutralParent, ankleToSole, ankleToSole);

        assertTrue(Math.abs(delta.w) > 0.99999F,
                "The ankle must not twist the toe when the target is its authored rest pose");
        assertEquals(0.0F, delta.x, 0.00001F);
        assertEquals(0.0F, delta.y, 0.00001F);
        assertEquals(0.0F, delta.z, 0.00001F);
    }

    @Test
    void rootCalibrationUsesAllThreeRealToeEndpointsAndLeavesRoomForKneeBend() {
        float[] hipY = {-231.28205997F, -231.28210951F, -227.71695708F};
        float[] soleY = {587.160559F, 587.160559F, 566.654599F};
        float rootY = TripodModel.calculateNeutralRootYOffset(hipY, soleY);
        assertEquals(-222.23153F, rootY, 0.02F);
        for (int i = 0; i < hipY.length; i++) {
            float residual = rootY + hipY[i] + soleY[i];
            assertEquals(128.0F, residual, 12.0F);
        }
    }

    @Test
    void bone10AnkleToSoleMatchesTheActualLowerStrut() {
        Quaternionf hip = new Quaternionf().rotationZYX(
                (float) Math.toRadians(10.0D), 0.0F, 0.0F);
        Quaternionf identity = new Quaternionf();
        Vector3f first = new Vector3f(27.55984188F, 174.00599340F, 0.0F);
        Vector3f second = new Vector3f(18.37322792F, 116.00399560F, 0.0F);
        Vector3f third = new Vector3f(18.37322792F, 116.00399560F, 0.0F);
        Vector3f hipToSole = new Vector3f(-10.24892568F, 587.16055898F, 0.0F);
        Vector3f toe = TripodModel.calculateAnkleToSoleVector(
                hip, identity, identity, first, second, third, hipToSole);
        assertEquals(-3.07468F, toe.x, 0.03F);
        assertEquals(176.14817F, toe.y, 0.03F);
        assertEquals(176.175F, toe.length(), 0.03F);
    }

    @Test
    void bone6RearAnkleOffsetRespectsItsUnusualAuthoredHipRotation() {
        Quaternionf hip = new Quaternionf().rotationZYX(
                (float) Math.toRadians(90.0D),
                (float) Math.toRadians(80.0D),
                (float) Math.toRadians(90.0D));
        Quaternionf identity = new Quaternionf();
        Vector3f first = new Vector3f(27.55984188F, 174.00599340F, 0.0F);
        Vector3f second = new Vector3f(18.37322792F, 116.00399560F, 0.0F);
        Vector3f third = new Vector3f(18.37322792F, 116.00399560F, 0.0F);
        Vector3f hipToSole = new Vector3f(0.0F, 587.16055898F, 10.24892568F);
        Vector3f toe = TripodModel.calculateAnkleToSoleVector(
                hip, identity, identity, first, second, third, hipToSole);
        assertEquals(0.0F, toe.x, 0.03F);
        assertEquals(176.14817F, toe.y, 0.03F);
        assertEquals(3.07468F, toe.z, 0.03F);
        assertEquals(176.175F, toe.length(), 0.03F);
    }

    @Test
    void bone11UsesItsActualAnkleToSoleSegmentLength() {
        Quaternionf hip = new Quaternionf().rotationZYX(
                (float) Math.toRadians(-10.0D), 0.0F, 0.0F);
        Quaternionf identity = new Quaternionf();
        Vector3f first = new Vector3f(-23.67334447F, 168.44459849F, 0.0F);
        Vector3f second = new Vector3f(-15.78222965F, 112.29639900F, 0.0F);
        Vector3f third = new Vector3f(-15.78222965F, 112.29639900F, 0.0F);
        Vector3f hipToSole = new Vector3f(19.78801463F, 566.65459892F, 0.0F);
        Vector3f toe = TripodModel.calculateAnkleToSoleVector(
                hip, identity, identity, first, second, third, hipToSole);
        assertEquals(5.93640F, toe.x, 0.03F);
        assertEquals(169.99638F, toe.y, 0.03F);
        assertEquals(170.1F, toe.length(), 0.03F);
    }

    @Test
    void antiparallelJointRotationUsesADeterministicAxis() {
        Vector3f from = new Vector3f(0.0F, 1.0F, 0.0F);
        Vector3f to = new Vector3f(0.0F, -1.0F, 0.0F);

        Quaternionf first = TripodModel.stableRotationTo(from, to);
        Quaternionf second = TripodModel.stableRotationTo(from, to);
        Vector3f achieved = first.transform(new Vector3f(from));

        assertTrue(achieved.dot(to) > 0.99999F,
                "The 180-degree joint correction must reach the requested direction");
        assertTrue(Math.abs(first.dot(second)) > 0.99999F,
                "The same anti-parallel input must always select the same rotation axis");
    }

    @Test
    void bendPoleDoesNotFlipWhenTheCandidateCrossesItsPreviousSide() {
        Vector3f target = new Vector3f(0.0F, 1.0F, 0.0F);
        Vector3f previous = new Vector3f(1.0F, 0.0F, 0.0F);
        Vector3f candidateOnOppositeSide = new Vector3f(-1.0F, 0.0F, 0.0F);
        Vector3f stable = TripodModel.stabilizeBendPole(
                candidateOnOppositeSide, target, previous);
        assertTrue(stable.dot(previous) > 0.999F);
        assertEquals(1.0F, stable.length(), 0.0001F);
    }

    @Test
    void eulerBranchCrossingPiDoesNotCreateAFullTurn() {
        float previous = (float) Math.PI - 0.01F;
        float rawNextFrame = (float) -Math.PI + 0.01F;
        float continuous = TripodModel.unwrapAngle(rawNextFrame, previous);

        assertEquals(previous + 0.02F, continuous, 0.001F);
    }

    @Test
    void ankleCorrectionAimsTheToeVectorAtTheActualGroundTarget() {
        Quaternionf hip = new Quaternionf().rotationZYX(-0.21F, 0.34F, -0.48F);
        Quaternionf knee = new Quaternionf().rotationZYX(0.15F, -0.09F, 0.12F);
        Quaternionf mid = new Quaternionf().rotationZYX(-0.06F, 0.19F, -0.14F);
        Quaternionf foot = new Quaternionf().rotationZYX(0.11F, -0.07F, 0.03F);
        Quaternionf solvedParent = new Quaternionf(hip).mul(knee).mul(mid)
                .mul(new Quaternionf().rotationZYX(0.18F, -0.12F, 0.07F));
        Vector3f firstLink = new Vector3f(27.55984F, 174.00599F, 0.0F);
        Vector3f secondLink = new Vector3f(18.37323F, 116.00400F, 0.0F);
        Vector3f thirdLink = new Vector3f(18.37323F, 116.00400F, 0.0F);
        Vector3f hipToSole = new Vector3f(0.0F, 587.16055898F, 10.24892568F);
        Vector3f restAnkleToSole = TripodModel.calculateAnkleToSoleVector(
                hip, knee, mid, firstLink, secondLink, thirdLink, hipToSole);
        Vector3f targetAnkleToSole = new Vector3f(35.0F, 45.0F, -18.0F);

        Quaternionf delta = TripodModel.createFootRotationDelta(
                hip, knee, mid, foot, solvedParent, restAnkleToSole, targetAnkleToSole);
        Vector3f restToeInFoot = new Quaternionf(hip).mul(knee).mul(mid).mul(foot).invert()
                .transform(new Vector3f(restAnkleToSole));
        Vector3f achieved = new Quaternionf(solvedParent).mul(foot).mul(delta)
                .transform(restToeInFoot).normalize();
        Vector3f expected = new Vector3f(targetAnkleToSole).normalize();

        assertTrue(achieved.dot(expected) > 0.99999F,
                "The ankle joint must orient the authored toe vector toward the ground target");
    }
}
