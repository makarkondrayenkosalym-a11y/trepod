package com.makar.alien.client;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.makar.alien.AlienMod;
import com.makar.alien.entity.TripodEntity;
import com.makar.alien.entity.TripodSurfaceWalker;
import com.makar.alien.entity.TripodScale;
import com.makar.alien.entity.TripodGaitController;
import net.minecraft.client.model.HierarchicalModel;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * Loads the exact user-authored exxxe.bbmodel three-leg geometry.
 * Each long leg strut is split into four mechanically linked sections and solved by IK.
 */
public final class TripodModel extends HierarchicalModel<TripodEntity> {
    public static final ModelLayerLocation LAYER_LOCATION = new ModelLayerLocation(
            new ResourceLocation(AlienMod.MODID, "tripod"), "main");

    // The 20.25x source model renders at approximately 81 blocks tall.
    private static final float MODEL_SCALE = TripodScale.MODEL_SCALE;
    private static final float MOTION_SCALE = MODEL_SCALE / 12.0F;
    // Recentered hip pivots from the actual Blockbench hierarchy, in ModelPart units.
    private static final float[] HIP_PIVOT_Y = {
            -231.28205997F, -231.28210951F, -227.71695708F
    };
    private static final float[] FOOT_LOCAL_X = {
            TripodScale.footOffsetX(0), TripodScale.footOffsetX(1), TripodScale.footOffsetX(2)
    };
    private static final float[] FOOT_LOCAL_Z = {
            TripodScale.footOffsetZ(0), TripodScale.footOffsetZ(1), TripodScale.footOffsetZ(2)
    };

    // Neutral vector from each recentered hip pivot to the centre of its distal toe face.
    // These are NOT ankle-to-sole vectors: derive that shorter vector from the actual
    // hip -> knee -> hock -> ankle pivots before solving the ankle target.
    // Using face centres instead of one extreme corner removes a false sideways offset
    // that made the support target disagree with the visible end of each authored foot.
    private static final float[] HIP_TO_SOLE_X = {-10.24892568F, 0.0F, 19.78801463F};
    private static final float[] HIP_TO_SOLE_Y = {587.16055898F, 587.16055898F, 566.65459892F};
    private static final float[] HIP_TO_SOLE_Z = {0.0F, 10.24892568F, 0.0F};

    // Place the mean of the three authored sole centres on the entity's ground plane.
    // The old ROOT_Y used MODEL_SCALE/9 while every cube and pivot used MODEL_SCALE,
    // leaving the feet about 356 model units (22.25 blocks) above their real ground targets.
    private static final float STANCE_COMPRESSION_UNITS = 128.0F;
    private static final float ROOT_Y = calculateNeutralRootYOffset(HIP_PIVOT_Y, HIP_TO_SOLE_Y);

    static float calculateNeutralRootYOffset(float[] hipPivotY, float[] hipToSoleY) {
        if (hipPivotY == null || hipToSoleY == null
                || hipPivotY.length == 0 || hipPivotY.length != hipToSoleY.length) {
            throw new IllegalArgumentException("Three matching hip and sole heights are required");
        }
        float sum = 0.0F;
        for (int i = 0; i < hipPivotY.length; i++) {
            sum += hipPivotY[i] + hipToSoleY[i];
        }
        return -sum / hipPivotY.length + STANCE_COMPRESSION_UNITS;
    }

    // Exact names of the three leg groups in the uploaded Blockbench model.
    private static final String[] LEG_NAMES = {"bone10", "bone6", "bone11"};
    private static final float[] LEG_PHASE = {
            0.0F, Mth.TWO_PI * (1.0F / 3.0F), Mth.TWO_PI * (2.0F / 3.0F)
    };
    // Left / forward / right: the middle limb's own authored rotation supplies its splay.
    private static final float[] LEG_SIDE_SIGN = {-1.0F, 0.0F, 1.0F};

    private final ModelPart root;
    private final ModelPart assembly;
    private final ModelPart sensor;
    private final ModelPart leftSide;
    private final ModelPart rightSide;
    private final ModelPart[] legs = new ModelPart[TripodSurfaceWalker.LEG_COUNT];
    private final ModelPart[] knees = new ModelPart[TripodSurfaceWalker.LEG_COUNT];
    private final ModelPart[] midJoints = new ModelPart[TripodSurfaceWalker.LEG_COUNT];
    private final ModelPart[] feet = new ModelPart[TripodSurfaceWalker.LEG_COUNT];

    private final float[] baseLegX = new float[TripodSurfaceWalker.LEG_COUNT];
    private final float[] baseLegY = new float[TripodSurfaceWalker.LEG_COUNT];
    private final float[] baseLegZ = new float[TripodSurfaceWalker.LEG_COUNT];
    private final float[] baseKneeX = new float[TripodSurfaceWalker.LEG_COUNT];
    private final float[] baseKneeRotY = new float[TripodSurfaceWalker.LEG_COUNT];
    private final float[] baseKneeY = new float[TripodSurfaceWalker.LEG_COUNT];
    private final float[] baseKneeZ = new float[TripodSurfaceWalker.LEG_COUNT];
    private final float[] baseKneePosX = new float[TripodSurfaceWalker.LEG_COUNT];
    private final float[] baseKneePosZ = new float[TripodSurfaceWalker.LEG_COUNT];
    private final float[] baseMidX = new float[TripodSurfaceWalker.LEG_COUNT];
    private final float[] baseMidRotY = new float[TripodSurfaceWalker.LEG_COUNT];
    private final float[] baseMidY = new float[TripodSurfaceWalker.LEG_COUNT];
    private final float[] baseMidZ = new float[TripodSurfaceWalker.LEG_COUNT];
    private final float[] baseMidPosX = new float[TripodSurfaceWalker.LEG_COUNT];
    private final float[] baseMidPosZ = new float[TripodSurfaceWalker.LEG_COUNT];
    private final float[] baseFootX = new float[TripodSurfaceWalker.LEG_COUNT];
    private final float[] baseFootRotY = new float[TripodSurfaceWalker.LEG_COUNT];
    private final float[] baseFootY = new float[TripodSurfaceWalker.LEG_COUNT];
    private final float[] baseFootZ = new float[TripodSurfaceWalker.LEG_COUNT];
    private final float[] baseFootPosX = new float[TripodSurfaceWalker.LEG_COUNT];
    private final float[] baseFootPosY = new float[TripodSurfaceWalker.LEG_COUNT];
    private final float[] baseFootPosZ = new float[TripodSurfaceWalker.LEG_COUNT];

    private final float baseAssemblyY;
    private final float baseSensorX;
    private final float baseSensorY;
    private final float baseSensorZ;
    private final float baseLeftZ;
    private final float baseRightZ;
    // Weak entity keys prevent cache leaks and stale data when Minecraft reuses entity IDs.
    private final Map<TripodEntity, SurfaceCache> surfaceCache = new WeakHashMap<>();

    // IK is evaluated against the same interpolated transform used by Minecraft's renderer.
    private double renderX;
    private double renderY;
    private double renderZ;
    private float renderYaw;
    private float renderPartialTicks;


    public TripodModel(ModelPart root) {
        this.root = root;
        this.assembly = root.getChild("bb_model");
        this.baseAssemblyY = assembly.yRot;
        ModelPart skeleton = assembly.getChild("bone");
        this.sensor = skeleton.getChild("bone2");
        this.leftSide = skeleton.getChild("bone3");
        this.rightSide = skeleton.getChild("bone4");

        for (int i = 0; i < LEG_NAMES.length; i++) {
            legs[i] = skeleton.getChild(LEG_NAMES[i]);
            legs[i].visible = true;
            knees[i] = legs[i].getChild(LEG_NAMES[i] + "_knee");
            midJoints[i] = knees[i].getChild(LEG_NAMES[i] + "_mid_knee");
            feet[i] = midJoints[i].getChild(LEG_NAMES[i] + "_foot");

            baseLegX[i] = legs[i].xRot;
            baseLegY[i] = legs[i].yRot;
            baseLegZ[i] = legs[i].zRot;
            baseKneeX[i] = knees[i].xRot;
            baseKneeRotY[i] = knees[i].yRot;
            baseKneeY[i] = knees[i].y;
            baseKneeZ[i] = knees[i].zRot;
            baseKneePosX[i] = knees[i].x;
            baseKneePosZ[i] = knees[i].z;
            baseMidX[i] = midJoints[i].xRot;
            baseMidRotY[i] = midJoints[i].yRot;
            baseMidY[i] = midJoints[i].y;
            baseMidZ[i] = midJoints[i].zRot;
            baseMidPosX[i] = midJoints[i].x;
            baseMidPosZ[i] = midJoints[i].z;
            baseFootX[i] = feet[i].xRot;
            baseFootRotY[i] = feet[i].yRot;
            baseFootY[i] = feet[i].y;
            baseFootZ[i] = feet[i].zRot;
            baseFootPosX[i] = feet[i].x;
            baseFootPosY[i] = feet[i].y;
            baseFootPosZ[i] = feet[i].z;
        }

        baseSensorX = sensor.xRot;
        baseSensorY = sensor.yRot;
        baseSensorZ = sensor.zRot;
        baseLeftZ = leftSide.zRot;
        baseRightZ = rightSide.zRot;
    }

    public static LayerDefinition createBodyLayer() {
        JsonObject source = readUserModel();
        Map<String, JsonObject> groups = new HashMap<>();
        Map<String, JsonObject> elements = new HashMap<>();
        for (JsonElement group : source.getAsJsonArray("groups")) {
            JsonObject object = group.getAsJsonObject();
            groups.put(object.get("uuid").getAsString(), object);
        }
        for (JsonElement element : source.getAsJsonArray("elements")) {
            JsonObject object = element.getAsJsonObject();
            elements.put(object.get("uuid").getAsString(), object);
        }
        if (elements.isEmpty() || groups.isEmpty()) {
            throw new IllegalStateException("The bundled exxxe.bbmodel has no cube or bone data");
        }
        for (String requiredLeg : LEG_NAMES) {
            boolean found = false;
            for (JsonObject group : groups.values()) {
                if (requiredLeg.equals(group.get("name").getAsString())) {
                    found = true;
                    break;
                }
            }
            if (!found) {
                throw new IllegalStateException("The uploaded exxxe.bbmodel is missing required leg bone: "
                        + requiredLeg);
            }
        }

        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot();
        PartDefinition assembly = root.addOrReplaceChild("bb_model", CubeListBuilder.create(),
                PartPose.offset(0.0F, ROOT_Y, 0.0F));
        float[] rootPivot = {0.0F, 32.0F, 0.0F};
        for (JsonElement node : source.getAsJsonArray("outliner")) {
            if (node.isJsonObject()) {
                addGroup(node.getAsJsonObject(), assembly, rootPivot, true, groups, elements);
            }
        }
        return LayerDefinition.create(mesh, 2048, 2048);
    }

    private static JsonObject readUserModel() {
        try (InputStream resource = TripodModel.class.getResourceAsStream("/exxxe.bbmodel")) {
            if (resource == null) {
                throw new IllegalStateException("Missing uploaded user model: exxxe.bbmodel");
            }
            try (InputStreamReader reader = new InputStreamReader(resource, StandardCharsets.UTF_8)) {
                return JsonParser.parseReader(reader).getAsJsonObject();
            }
        } catch (IOException exception) {
            throw new IllegalStateException("Could not read the user's exxxe.bbmodel", exception);
        }
    }

    private static PartDefinition addGroup(JsonObject node, PartDefinition parent, float[] parentPivot,
                                           boolean rootGroup, Map<String, JsonObject> groups,
                                           Map<String, JsonObject> elements) {
        String uuid = node.get("uuid").getAsString();
        JsonObject groupData = groups.get(uuid);
        if (groupData == null) {
            throw new IllegalStateException("Original model references a missing bone: " + uuid);
        }
        String name = groupData.get("name").getAsString();
        float[] pivot = vector(groupData, "origin", new float[]{0.0F, 32.0F, 0.0F});
        float[] rotation = vector(groupData, "rotation", new float[]{0.0F, 0.0F, 0.0F});
        float[] childPivot = pivot;
        float partX = (pivot[0] - parentPivot[0]) * MODEL_SCALE;
        float partY = (parentPivot[1] - pivot[1]) * MODEL_SCALE;
        float partZ = (pivot[2] - parentPivot[2]) * MODEL_SCALE;

        // Blockbench groups are not necessarily rigged at the real hip. Recenter each leg bone
        // on the upper end of its long strut, shifting the part and all child cubes together.
        // The extra parent-space offset is rotated by the original group rotation, preserving
        // every vertex in the neutral pose while giving the hip a mechanically correct pivot.
        if (!rootGroup && isLegGroup(name)) {
            LegBeamSelection selection = findMainBeam(node, pivot, groupData, elements);
            if (selection != null) {
                float[] hipOffset = calculateSegmentPivot(
                        selection.beam, pivot, selection.axis, selection.proximal);
                Vector3f parentOffset = rotateGroup(hipOffset, rotation);
                partX += parentOffset.x;
                partY += parentOffset.y;
                partZ += parentOffset.z;
                childPivot = new float[]{
                        pivot[0] + hipOffset[0] / MODEL_SCALE,
                        pivot[1] - hipOffset[1] / MODEL_SCALE,
                        pivot[2] + hipOffset[2] / MODEL_SCALE
                };
            }
        }

        PartPose pose = rootGroup ? PartPose.ZERO : PartPose.offsetAndRotation(
                partX, partY, partZ,
                -Mth.DEG_TO_RAD * rotation[0],
                Mth.DEG_TO_RAD * rotation[1],
                -Mth.DEG_TO_RAD * rotation[2]);

        if (!rootGroup && "bone5".equals(name)
                && Math.abs(pivot[0] - parentPivot[0]) < 0.0001F
                && Math.abs(pivot[1] - parentPivot[1]) < 0.0001F
                && Math.abs(pivot[2] - parentPivot[2]) < 0.0001F
                && Math.abs(rotation[0]) < 0.0001F
                && Math.abs(rotation[1]) < 0.0001F
                && Math.abs(rotation[2]) < 0.0001F) {
            addGroupChildren(node, parent, pivot, name, groups, elements);
            return parent;
        }

        PartDefinition part = parent.addOrReplaceChild(name, CubeListBuilder.create(), pose);
        addGroupChildren(node, part, childPivot, name, groups, elements);
        return part;
    }

    private static void addGroupChildren(JsonObject node, PartDefinition part, float[] pivot, String groupName,
                                         Map<String, JsonObject> groups, Map<String, JsonObject> elements) {
        if (isLegGroup(groupName)) {
            addSegmentedLegChildren(node, part, pivot, groupName, groups, elements);
            return;
        }

        for (JsonElement child : node.getAsJsonArray("children")) {
            if (child.isJsonPrimitive()) {
                String elementId = child.getAsString();
                JsonObject element = elements.get(elementId);
                if (element == null) {
                    throw new IllegalStateException("Original model references a missing cube: " + elementId);
                }
                if (!element.has("visibility") || element.get("visibility").getAsBoolean()) {
                    addCube(part, groupName, pivot, element);
                }
            } else if (child.isJsonObject()) {
                addGroup(child.getAsJsonObject(), part, pivot, false, groups, elements);
            }
        }
    }

    private static boolean isLegGroup(String name) {
        for (String legName : LEG_NAMES) {
            if (legName.equals(name)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Splits the longest narrow beam in each authored leg into upper, middle and lower pieces.
     * Each cut is placed in the original rotated cube's coordinate frame, so all geometry is
     * perfectly aligned in the neutral pose. The two child pivots then animate as knee and ankle.
     */
    private static void addSegmentedLegChildren(JsonObject node, PartDefinition leg, float[] groupPivot,
                                                String groupName, Map<String, JsonObject> groups,
                                                Map<String, JsonObject> elements) {
        JsonObject groupData = groups.get(node.get("uuid").getAsString());
        LegBeamSelection selection = findMainBeam(node, groupPivot, groupData, elements);
        if (selection == null) {
            // Keep the original geometry intact if a future model revision changes the beam layout.
            for (JsonElement child : node.getAsJsonArray("children")) {
                if (child.isJsonPrimitive()) {
                    JsonObject element = elements.get(child.getAsString());
                    if (element != null && (!element.has("visibility") || element.get("visibility").getAsBoolean())) {
                        addCube(leg, groupName, groupPivot, element);
                    }
                } else if (child.isJsonObject()) {
                    addGroup(child.getAsJsonObject(), leg, groupPivot, false, groups, elements);
                }
            }
            return;
        }

        JsonObject mainBeam = selection.beam;
        int mainAxis = selection.axis;
        float proximal = selection.proximal;
        float distal = selection.distal;
        float[] from = vector(mainBeam, "from", new float[]{0.0F, 0.0F, 0.0F});
        float[] to = vector(mainBeam, "to", new float[]{1.0F, 1.0F, 1.0F});
        // Four rigid beam sections create a visibly articulated hip -> knee -> hock -> ankle chain.
        // The intermediate joint is placed halfway down the central strut so both knees can fold.
        float cutOne = Mth.lerp(0.30F, proximal, distal);
        float cutTwo = Mth.lerp(0.50F, proximal, distal);
        float cutThree = Mth.lerp(0.70F, proximal, distal);

        float[] kneePivot = calculateSegmentPivot(mainBeam, groupPivot, mainAxis, cutOne);
        float[] midPivot = calculateSegmentPivot(mainBeam, groupPivot, mainAxis, cutTwo);
        float[] anklePivot = calculateSegmentPivot(mainBeam, groupPivot, mainAxis, cutThree);

        PartDefinition knee = leg.addOrReplaceChild(groupName + "_knee", CubeListBuilder.create(),
                PartPose.offset(kneePivot[0], kneePivot[1], kneePivot[2]));
        PartDefinition midKnee = knee.addOrReplaceChild(groupName + "_mid_knee", CubeListBuilder.create(),
                PartPose.offset(midPivot[0] - kneePivot[0],
                        midPivot[1] - kneePivot[1], midPivot[2] - kneePivot[2]));
        PartDefinition foot = midKnee.addOrReplaceChild(groupName + "_foot", CubeListBuilder.create(),
                PartPose.offset(anklePivot[0] - midPivot[0],
                        anklePivot[1] - midPivot[1], anklePivot[2] - midPivot[2]));

        // Layered bearing collars make all three mechanical hinges readable at the full model scale.
        addJointHub(knee, groupName + "_knee_hub", 40, groupName);
        addJointHub(midKnee, groupName + "_hock_hub", 35, groupName);
        addJointHub(foot, groupName + "_ankle_hub", 32, groupName);

        String mainId = mainBeam.get("uuid").getAsString();
        float upperLow = Math.min(proximal, cutOne);
        float upperHigh = Math.max(proximal, cutOne);
        float middleUpperLow = Math.min(cutOne, cutTwo);
        float middleUpperHigh = Math.max(cutOne, cutTwo);
        float middleLowerLow = Math.min(cutTwo, cutThree);
        float middleLowerHigh = Math.max(cutTwo, cutThree);
        float lowerLow = Math.min(cutThree, distal);
        float lowerHigh = Math.max(cutThree, distal);

        addCubeSlice(leg, groupName, groupPivot, mainBeam, mainAxis,
                upperLow, upperHigh, new float[]{0.0F, 0.0F, 0.0F}, "_upper");
        addCubeSlice(knee, groupName, groupPivot, mainBeam, mainAxis,
                middleUpperLow, middleUpperHigh, kneePivot, "_middle_upper");
        addCubeSlice(midKnee, groupName, groupPivot, mainBeam, mainAxis,
                middleLowerLow, middleLowerHigh, midPivot, "_middle_lower");
        addCubeSlice(foot, groupName, groupPivot, mainBeam, mainAxis,
                lowerLow, lowerHigh, anklePivot, "_lower");

        for (JsonElement child : node.getAsJsonArray("children")) {
            if (!child.isJsonPrimitive()) {
                continue;
            }
            String elementId = child.getAsString();
            if (mainId.equals(elementId)) {
                continue;
            }
            JsonObject element = elements.get(elementId);
            if (element == null || (element.has("visibility")
                    && !element.get("visibility").getAsBoolean())) {
                continue;
            }

            float[] groupRotation = vector(groupData, "rotation", new float[]{0.0F, 0.0F, 0.0F});
            float jointY = rotateGroup(kneePivot, groupRotation).y;
            float midY = rotateGroup(midPivot, groupRotation).y;
            float ankleY = rotateGroup(anklePivot, groupRotation).y;
            float centerY = rotateGroup(calculateCubeCenter(element, groupPivot), groupRotation).y;
            // Keep each authored cuff and toe on the correct moving rigid section.
            if (centerY <= jointY) {
                addCubeSegment(leg, groupName, groupPivot, element,
                        new float[]{0.0F, 0.0F, 0.0F}, "_upper");
            } else if (centerY <= midY) {
                addCubeSegment(knee, groupName, groupPivot, element, kneePivot, "_middle_upper");
            } else if (centerY <= ankleY) {
                addCubeSegment(midKnee, groupName, groupPivot, element, midPivot, "_middle_lower");
            } else {
                addCubeSegment(foot, groupName, groupPivot, element, anklePivot, "_lower");
            }
        }
    }

    private static final class LegBeamSelection {
        private final JsonObject beam;
        private final int axis;
        private final float proximal;
        private final float distal;

        private LegBeamSelection(JsonObject beam, int axis, float proximal, float distal) {
            this.beam = beam;
            this.axis = axis;
            this.proximal = proximal;
            this.distal = distal;
        }
    }

    private static LegBeamSelection findMainBeam(JsonObject node, float[] groupPivot,
                                                   JsonObject groupData, Map<String, JsonObject> elements) {
        if (groupData == null) {
            return null;
        }

        JsonObject mainBeam = null;
        int mainAxis = -1;
        float mainLength = 0.0F;
        for (JsonElement child : node.getAsJsonArray("children")) {
            if (!child.isJsonPrimitive()) {
                continue;
            }
            JsonObject candidate = elements.get(child.getAsString());
            if (candidate == null || (candidate.has("visibility")
                    && !candidate.get("visibility").getAsBoolean())) {
                continue;
            }

            float[] from = vector(candidate, "from", new float[]{0.0F, 0.0F, 0.0F});
            float[] to = vector(candidate, "to", new float[]{1.0F, 1.0F, 1.0F});
            float[] size = {Math.abs(to[0] - from[0]), Math.abs(to[1] - from[1]),
                    Math.abs(to[2] - from[2])};
            int axis = size[0] >= size[1] && size[0] >= size[2] ? 0
                    : size[1] >= size[2] ? 1 : 2;
            float longest = size[axis];
            float shortestA = size[(axis + 1) % 3];
            float shortestB = size[(axis + 2) % 3];
            if (longest > mainLength && longest >= 20.0F
                    && shortestA <= 5.0F && shortestB <= 5.0F) {
                mainBeam = candidate;
                mainAxis = axis;
                mainLength = longest;
            }
        }

        if (mainBeam == null || mainAxis < 0) {
            return null;
        }

        float[] from = vector(mainBeam, "from", new float[]{0.0F, 0.0F, 0.0F});
        float[] to = vector(mainBeam, "to", new float[]{1.0F, 1.0F, 1.0F});
        float fromAxis = from[mainAxis];
        float toAxis = to[mainAxis];
        float[] groupRotation = vector(groupData, "rotation", new float[]{0.0F, 0.0F, 0.0F});
        float fromY = rotateGroupY(
                calculateSegmentPivot(mainBeam, groupPivot, mainAxis, fromAxis), groupRotation);
        float toY = rotateGroupY(
                calculateSegmentPivot(mainBeam, groupPivot, mainAxis, toAxis), groupRotation);

        // Model Y grows downward: the upper/proximal end is the endpoint with the smaller Y.
        float proximal = fromY <= toY ? fromAxis : toAxis;
        float distal = fromY <= toY ? toAxis : fromAxis;
        return new LegBeamSelection(mainBeam, mainAxis, proximal, distal);
    }

    private static float[] calculateCubeCenter(JsonObject element, float[] groupPivot) {
        float[] from = vector(element, "from", new float[]{0.0F, 0.0F, 0.0F});
        float[] to = vector(element, "to", new float[]{1.0F, 1.0F, 1.0F});
        float[] origin = vector(element, "origin", groupPivot);
        float[] rotation = vector(element, "rotation", new float[]{0.0F, 0.0F, 0.0F});
        float centerX = (from[0] + to[0]) * 0.5F;
        float centerY = (from[1] + to[1]) * 0.5F;
        float centerZ = (from[2] + to[2]) * 0.5F;

        Vector3f local = new Vector3f(
                (centerX - origin[0]) * MODEL_SCALE,
                (origin[1] - centerY) * MODEL_SCALE,
                (centerZ - origin[2]) * MODEL_SCALE);
        Quaternionf cubeRotation = new Quaternionf().rotationZYX(
                -rotation[2] * Mth.DEG_TO_RAD,
                rotation[1] * Mth.DEG_TO_RAD,
                -rotation[0] * Mth.DEG_TO_RAD);
        cubeRotation.transform(local);

        return new float[]{
                (origin[0] - groupPivot[0]) * MODEL_SCALE + local.x,
                (groupPivot[1] - origin[1]) * MODEL_SCALE + local.y,
                (origin[2] - groupPivot[2]) * MODEL_SCALE + local.z
        };
    }

    private static Vector3f rotateGroup(float[] modelOffset, float[] rotation) {
        Quaternionf groupRotation = new Quaternionf().rotationZYX(
                -rotation[2] * Mth.DEG_TO_RAD,
                rotation[1] * Mth.DEG_TO_RAD,
                -rotation[0] * Mth.DEG_TO_RAD);
        return groupRotation.transform(new Vector3f(modelOffset[0], modelOffset[1], modelOffset[2]));
    }

    private static float[] calculateSegmentPivot(JsonObject beam, float[] groupPivot,
                                                 int axis, float axisCoordinate) {
        float[] from = vector(beam, "from", new float[]{0.0F, 0.0F, 0.0F});
        float[] to = vector(beam, "to", new float[]{1.0F, 1.0F, 1.0F});
        float[] origin = vector(beam, "origin", groupPivot);
        float[] rotation = vector(beam, "rotation", new float[]{0.0F, 0.0F, 0.0F});

        float[] point = {
                (from[0] + to[0]) * 0.5F,
                (from[1] + to[1]) * 0.5F,
                (from[2] + to[2]) * 0.5F
        };
        point[axis] = axisCoordinate;

        float localX = (point[0] - origin[0]) * MODEL_SCALE;
        float localY = (origin[1] - point[1]) * MODEL_SCALE;
        float localZ = (point[2] - origin[2]) * MODEL_SCALE;

        float rotX = -rotation[0] * Mth.DEG_TO_RAD;
        float rotY = rotation[1] * Mth.DEG_TO_RAD;
        float rotZ = -rotation[2] * Mth.DEG_TO_RAD;
        Quaternionf cubeRotation = new Quaternionf().rotationZYX(rotZ, rotY, rotX);
        Vector3f rotatedPoint = cubeRotation.transform(new Vector3f(localX, localY, localZ));

        float baseX = (origin[0] - groupPivot[0]) * MODEL_SCALE;
        float baseY = (groupPivot[1] - origin[1]) * MODEL_SCALE;
        float baseZ = (origin[2] - groupPivot[2]) * MODEL_SCALE;
        return new float[]{baseX + rotatedPoint.x, baseY + rotatedPoint.y, baseZ + rotatedPoint.z};
    }

    private static void addJointHub(PartDefinition parent, String name, int size, String groupName) {
        int[] uv = textureOffset(groupName);
        CubeListBuilder hub = CubeListBuilder.create().texOffs(uv[0], uv[1])
                .addBox(-size * 0.5F, -size * 0.5F, -size * 0.5F,
                        size, size, size, new CubeDeformation(0.0F));
        parent.addOrReplaceChild(name, hub, PartPose.ZERO);
    }

    private static void addCube(PartDefinition parent, String groupName, float[] groupPivot, JsonObject element) {
        addCubePart(parent, groupName, groupPivot, element,
                new float[]{0.0F, 0.0F, 0.0F}, -1, 0.0F, 0.0F, "");
    }

    private static void addCubeSegment(PartDefinition parent, String groupName, float[] groupPivot,
                                       JsonObject element, float[] parentPivotOffset, String suffix) {
        addCubePart(parent, groupName, groupPivot, element,
                parentPivotOffset, -1, 0.0F, 0.0F, suffix);
    }

    private static void addCubeSlice(PartDefinition parent, String groupName, float[] groupPivot,
                                     JsonObject element, int sliceAxis, float sliceLow, float sliceHigh,
                                     float[] parentPivotOffset, String suffix) {
        addCubePart(parent, groupName, groupPivot, element,
                parentPivotOffset, sliceAxis, sliceLow, sliceHigh, suffix);
    }

    private static void addCubePart(PartDefinition parent, String groupName, float[] groupPivot,
                                    JsonObject element, float[] parentPivotOffset, int sliceAxis,
                                    float sliceLow, float sliceHigh, String suffix) {
        String uuid = element.get("uuid").getAsString();
        float[] from = vector(element, "from", new float[]{0.0F, 0.0F, 0.0F});
        float[] to = vector(element, "to", new float[]{1.0F, 1.0F, 1.0F});
        float[] origin = vector(element, "origin", groupPivot);
        float[] rotation = vector(element, "rotation", new float[]{0.0F, 0.0F, 0.0F});
        if (sliceAxis >= 0) {
            from[sliceAxis] = sliceLow;
            to[sliceAxis] = sliceHigh;
        }

        float x = (from[0] - origin[0]) * MODEL_SCALE;
        float y = (origin[1] - to[1]) * MODEL_SCALE;
        float z = (from[2] - origin[2]) * MODEL_SCALE;
        float width = (to[0] - from[0]) * MODEL_SCALE;
        float height = (to[1] - from[1]) * MODEL_SCALE;
        float depth = (to[2] - from[2]) * MODEL_SCALE;
        int[] uv = textureOffset(groupName);

        CubeListBuilder cube = CubeListBuilder.create().texOffs(uv[0], uv[1])
                .addBox(x, y, z, width, height, depth, new CubeDeformation(0.0F));

        float cubeX = (origin[0] - groupPivot[0]) * MODEL_SCALE - parentPivotOffset[0];
        float cubeY = (groupPivot[1] - origin[1]) * MODEL_SCALE - parentPivotOffset[1];
        float cubeZ = (origin[2] - groupPivot[2]) * MODEL_SCALE - parentPivotOffset[2];
        PartPose pose = PartPose.offsetAndRotation(cubeX, cubeY, cubeZ,
                -Mth.DEG_TO_RAD * rotation[0],
                Mth.DEG_TO_RAD * rotation[1],
                -Mth.DEG_TO_RAD * rotation[2]);
        parent.addOrReplaceChild("cube_" + uuid.replace("-", "") + suffix, cube, pose);
    }

    private static int[] textureOffset(String groupName) {
        if ("bone2".equals(groupName)) {
            return new int[]{1024, 0};
        }
        if ("bone3".equals(groupName) || "bone4".equals(groupName)
                || "bone12".equals(groupName) || "bone13".equals(groupName)) {
            return new int[]{0, 1024};
        }
        if (isLegGroup(groupName)) {
            return new int[]{0, 0};
        }
        return new int[]{1024, 1024};
    }

    private static float[] vector(JsonObject object, String property, float[] fallback) {
        JsonArray values = object.getAsJsonArray(property);
        if (values == null || values.size() < 3) {
            return fallback;
        }
        return new float[]{values.get(0).getAsFloat(), values.get(1).getAsFloat(), values.get(2).getAsFloat()};
    }

    private static float rotateGroupY(float[] modelOffset, float[] rotation) {
        return rotateGroup(modelOffset, rotation).y;
    }

    private static final class SurfaceCache {
        private long tickBucket = Long.MIN_VALUE;
        private final float[] heightDelta = new float[TripodSurfaceWalker.LEG_COUNT];
        private final float[] localOffsetX = new float[TripodSurfaceWalker.LEG_COUNT];
        private final float[] localOffsetZ = new float[TripodSurfaceWalker.LEG_COUNT];
        private final float[] targetHeightDelta = new float[TripodSurfaceWalker.LEG_COUNT];
        private final float[] targetOffsetX = new float[TripodSurfaceWalker.LEG_COUNT];
        private final float[] targetOffsetZ = new float[TripodSurfaceWalker.LEG_COUNT];
        private final float[] surfaceSlopeX = new float[TripodSurfaceWalker.LEG_COUNT];
        private final float[] surfaceSlopeZ = new float[TripodSurfaceWalker.LEG_COUNT];
        private final float[] targetSlopeX = new float[TripodSurfaceWalker.LEG_COUNT];
        private final float[] targetSlopeZ = new float[TripodSurfaceWalker.LEG_COUNT];
        private final Vec3[] footAnchors = new Vec3[TripodSurfaceWalker.LEG_COUNT];
        private final Vec3[] swingStarts = new Vec3[TripodSurfaceWalker.LEG_COUNT];
        private final Vec3[] swingTargets = new Vec3[TripodSurfaceWalker.LEG_COUNT];
        private final boolean[] anchorInitialized = new boolean[TripodSurfaceWalker.LEG_COUNT];
        private final boolean[] surfaceValid = new boolean[TripodSurfaceWalker.LEG_COUNT];
        private final boolean[] surfaceInitialized = new boolean[TripodSurfaceWalker.LEG_COUNT];
        private final boolean[] swinging = new boolean[TripodSurfaceWalker.LEG_COUNT];
        // ModelPart stores Euler angles, so keep a per-entity branch for each of the
        // four joints on every leg. This prevents equivalent +/-2pi representations
        // from appearing as a full mechanical spin when the rear leg crosses a branch.
        private final float[][] jointEuler = new float[TripodSurfaceWalker.LEG_COUNT * 4][3];
        private final boolean[] jointEulerInitialized = new boolean[TripodSurfaceWalker.LEG_COUNT * 4];
        private final float[][] bendPole = new float[TripodSurfaceWalker.LEG_COUNT][3];
        private final boolean[] bendPoleInitialized = new boolean[TripodSurfaceWalker.LEG_COUNT];
        private double lastEntityX;
        private double lastEntityY;
        private double lastEntityZ;
        private float lastEntityYaw;
        private boolean poseInitialized;
        private boolean gaitInitialized;
        private float walkBlend;
        private float renderGaitPhase;
        private float lastGaitAge;
        private float lastTurnSampleAge;
        private float lastTurnSampleYaw;
        private float turnVelocity;
        private float supportCenterX;
        private float supportCenterZ;
        private boolean supportCenterInitialized;
        private boolean turnInitialized;
        private int interpolatedSwingLeg = -1;
        private float previousSwingProgress;
        private float latestSwingProgress;
        private boolean swingProgressInitialized;
    }

    private static final class SurfaceContact {
        private final float heightDelta;
        private final float localOffsetX;
        private final float localOffsetZ;
        private final float slopeX;
        private final float slopeZ;
        private final boolean valid;

        private SurfaceContact(float heightDelta, float localOffsetX, float localOffsetZ,
                               float slopeX, float slopeZ, boolean valid) {
            this.heightDelta = heightDelta;
            this.localOffsetX = localOffsetX;
            this.localOffsetZ = localOffsetZ;
            this.slopeX = slopeX;
            this.slopeZ = slopeZ;
            this.valid = valid;
        }
    }

    private SurfaceCache getSurfaceCache(TripodEntity entity) {
        long bucket = entity.tickCount / 3L;
        SurfaceCache cache = surfaceCache.computeIfAbsent(entity, ignored -> new SurfaceCache());
        if (cache.tickBucket != bucket) {
            for (int i = 0; i < legs.length; i++) {
                if (!TripodSurfaceWalker.isLegActive(i)) {
                    continue;
                }
                Vec3 serverAnchor = entity.getWalkerFootAnchor(i);
                SurfaceContact contact;
                if (serverAnchor != null) {
                    // Search around the actual foot-contact height, not the elevated chassis.
                    // A tripod foot can land several blocks below the central body on steps
                    // and depressions while still being a valid planted support.
                    SurfaceContact sampled = findFootSurfaceAt(
                            entity, serverAnchor.x, serverAnchor.z, serverAnchor.y);
                    if (!sampled.valid) {
                        // The server anchor itself is a confirmed sole contact. A client
                        // chunk/collision probe may fail transiently; never discard that
                        // world-space point or suspend the IK because of the local miss.
                        contact = new SurfaceContact(
                                (float) Mth.clamp(serverAnchor.y - renderY,
                                        TripodScale.CLIENT_HEIGHT_DELTA_MIN,
                                        TripodScale.CLIENT_HEIGHT_DELTA_MAX),
                                0.0F, 0.0F, 0.0F, 0.0F, true);
                    } else {
                        float bodyRelativeHeight = (float) (serverAnchor.y - renderY)
                                + sampled.heightDelta;
                        contact = new SurfaceContact(
                                (float) Mth.clamp(bodyRelativeHeight,
                                        TripodScale.CLIENT_HEIGHT_DELTA_MIN,
                                        TripodScale.CLIENT_HEIGHT_DELTA_MAX),
                                sampled.localOffsetX, sampled.localOffsetZ,
                                sampled.slopeX, sampled.slopeZ, true);
                    }
                } else {
                    // If the server has no valid support bit, use this only as a visual
                    // ground snap. It never writes a fake network anchor or changes physics.
                    contact = findFootSurface(entity, i);
                }
                if (!contact.valid) {
                    cache.surfaceValid[i] = false;
                    cache.surfaceInitialized[i] = false;
                    continue;
                }
                cache.surfaceValid[i] = true;
                cache.targetHeightDelta[i] = contact.heightDelta;
                cache.targetOffsetX[i] = contact.localOffsetX;
                cache.targetOffsetZ[i] = contact.localOffsetZ;
                cache.targetSlopeX[i] = contact.slopeX;
                cache.targetSlopeZ[i] = contact.slopeZ;

                if (!cache.surfaceInitialized[i]) {
                    cache.heightDelta[i] = contact.heightDelta;
                    cache.localOffsetX[i] = contact.localOffsetX;
                    cache.localOffsetZ[i] = contact.localOffsetZ;
                    cache.surfaceSlopeX[i] = contact.slopeX;
                    cache.surfaceSlopeZ[i] = contact.slopeZ;
                    cache.surfaceInitialized[i] = true;
                }
            }
            cache.tickBucket = bucket;

        }

        // Collision shapes are sampled every three game ticks, while the visible joints ease
        // toward those targets on each render frame to eliminate small terrain-contact snaps.
        for (int i = 0; i < legs.length; i++) {
            if (!TripodSurfaceWalker.isLegActive(i)
                    || !cache.surfaceValid[i] || !cache.surfaceInitialized[i]) {
                continue;
            }
            float heightRate = cache.targetHeightDelta[i] > cache.heightDelta[i] ? 0.22F : 0.28F;
            cache.heightDelta[i] = Mth.lerp(heightRate,
                    cache.heightDelta[i], cache.targetHeightDelta[i]);
            cache.localOffsetX[i] = Mth.lerp(0.24F,
                    cache.localOffsetX[i], cache.targetOffsetX[i]);
            cache.localOffsetZ[i] = Mth.lerp(0.24F,
                    cache.localOffsetZ[i], cache.targetOffsetZ[i]);
            cache.surfaceSlopeX[i] = Mth.lerp(0.24F,
                    cache.surfaceSlopeX[i], cache.targetSlopeX[i]);
            cache.surfaceSlopeZ[i] = Mth.lerp(0.24F,
                    cache.surfaceSlopeZ[i], cache.targetSlopeZ[i]);
        }
        return cache;
    }

    private SurfaceContact findFootSurface(TripodEntity entity, int legIndex) {
        // Transform the actual Blockbench sole center into world space.
        float localYaw = (180.0F - this.renderYaw) * Mth.DEG_TO_RAD;
        float cos = Mth.cos(localYaw);
        float sin = Mth.sin(localYaw);
        float phase = (entity.getWalkerGaitPhase() + LEG_PHASE[legIndex]) % Mth.TWO_PI;
        if (phase < 0.0F) {
            phase += Mth.TWO_PI;
        }
        boolean idleNeutral = !entity.isWalkerMoving() && !entity.isWalkerSwinging(legIndex);
        float stanceEnd = Mth.TWO_PI * TripodSurfaceWalker.STANCE_FRACTION;
        float strideLocalZ;
        if (idleNeutral) {
            strideLocalZ = 0.0F;
        } else if (phase < stanceEnd) {
            strideLocalZ = -TripodSurfaceWalker.STRIDE_LENGTH * 0.5F
                    + (phase / stanceEnd) * TripodSurfaceWalker.STRIDE_LENGTH;
        } else {
            float swing = (phase - stanceEnd) / (Mth.TWO_PI - stanceEnd);
            strideLocalZ = TripodSurfaceWalker.STRIDE_LENGTH * 0.5F
                    - swing * TripodSurfaceWalker.STRIDE_LENGTH;
        }
        float localZ = FOOT_LOCAL_Z[legIndex] + strideLocalZ;
        double footX = renderX + cos * FOOT_LOCAL_X[legIndex] + sin * localZ;
        double footZ = renderZ - sin * FOOT_LOCAL_X[legIndex] + cos * localZ;
        return findFootSurfaceAt(entity, footX, footZ, renderY);
    }

    private SurfaceContact findFootSurfaceAt(TripodEntity entity, double footX,
                                                     double footZ, double entityY) {
        float localYaw = (180.0F - this.renderYaw) * Mth.DEG_TO_RAD;
        float cos = Mth.cos(localYaw);
        float sin = Mth.sin(localYaw);

        double bestGroundScore = Double.MAX_VALUE;
        double bestGroundY = entityY;
        double bestGroundX = footX;
        double bestGroundZ = footZ;
        double bestTreeScore = Double.MAX_VALUE;
        double bestTreeY = entityY;
        double bestTreeX = footX;
        double bestTreeZ = footZ;

        int baseX = Mth.floor(footX);
        int baseY = Mth.floor(entityY);
        int baseZ = Mth.floor(footZ);

        // Inspect every real collision box, not the union AABB. Stairs and partial blocks
        // therefore cannot offer imaginary support in empty corners of their bounding box.
        for (int dy = TripodScale.CLIENT_SURFACE_SCAN_MIN_Y;
             dy <= TripodScale.CLIENT_SURFACE_SCAN_MAX_Y; dy++) {
            for (int dx = -1; dx <= 1; dx++) {
                for (int dz = -1; dz <= 1; dz++) {
                    BlockPos pos = new BlockPos(baseX + dx, baseY + dy, baseZ + dz);
                    if (!entity.level().hasChunkAt(pos)) {
                        continue;
                    }
                    BlockState state = entity.level().getBlockState(pos);
                    VoxelShape shape = state.getCollisionShape(entity.level(), pos);
                    if (shape.isEmpty()) {
                        continue;
                    }

                    for (AABB bounds : shape.toAabbs()) {
                        if (bounds.maxY <= 0.02D) {
                            continue;
                        }
                        double surfaceY = pos.getY() + bounds.maxY;
                        double deltaY = surfaceY - entityY;
                        if (deltaY < TripodScale.CLIENT_MIN_SURFACE_DELTA
                                || deltaY > TripodScale.CLIENT_MAX_SURFACE_DELTA) {
                            continue;
                        }

                        double surfaceX = pos.getX() + Math.max(bounds.minX,
                                Math.min(bounds.maxX, footX - pos.getX()));
                        double surfaceZ = pos.getZ() + Math.max(bounds.minZ,
                                Math.min(bounds.maxZ, footZ - pos.getZ()));
                        double dxWorld = surfaceX - footX;
                        double dzWorld = surfaceZ - footZ;
                        double horizontalSqr = dxWorld * dxWorld + dzWorld * dzWorld;
                        if (horizontalSqr > TripodScale.CLIENT_CONTACT_RADIUS
                                * TripodScale.CLIENT_CONTACT_RADIUS) {
                            continue;
                        }

                        boolean treeSurface = state.is(BlockTags.LOGS) || state.is(BlockTags.LEAVES);
                        if (treeSurface && deltaY > 0.35D) {
                            // Keep a raised branch as a fallback only; ordinary ground will take precedence.
                            double score = horizontalSqr * 2.4D + deltaY * 0.16D
                                    + Math.max(0.0D, deltaY - 3.0D) * 0.12D;
                            if (score < bestTreeScore) {
                                bestTreeScore = score;
                                bestTreeY = surfaceY;
                                bestTreeX = surfaceX;
                                bestTreeZ = surfaceZ;
                            }
                        } else {
                            double score = horizontalSqr * 2.0D + Math.abs(deltaY) * 0.42D;
                            if (score < bestGroundScore) {
                                bestGroundScore = score;
                                bestGroundY = surfaceY;
                                bestGroundX = surfaceX;
                                bestGroundZ = surfaceZ;
                            }
                        }
                    }
                }
            }
        }

        boolean foundTree = bestTreeScore < Double.MAX_VALUE;
        boolean foundGround = bestGroundScore < Double.MAX_VALUE;
        boolean hasSurface = foundGround || foundTree;

        // Ground is always the primary support. Elevated logs and leaves are considered only
        // when there is no ground contact near the sole; a canopy overhead must never pull a
        // walking leg vertically into the air.
        boolean useTreeFallback = !foundGround && foundTree;
        double chosenY = useTreeFallback ? bestTreeY : bestGroundY;
        double chosenX = useTreeFallback ? bestTreeX : bestGroundX;
        double chosenZ = useTreeFallback ? bestTreeZ : bestGroundZ;
        double deltaX = chosenX - footX;
        double deltaZ = chosenZ - footZ;

        // Read a small four-point height stencil around the selected contact.
        double probeOffset = TripodScale.SLOPE_PROBE_OFFSET;
        double probeDiameter = TripodScale.SLOPE_PROBE_DIAMETER;
        double leftHeight = sampleSurfaceHeight(entity, chosenX - probeOffset, chosenZ, chosenY);
        double rightHeight = sampleSurfaceHeight(entity, chosenX + probeOffset, chosenZ, chosenY);
        double backHeight = sampleSurfaceHeight(entity, chosenX, chosenZ - probeOffset, chosenY);
        double frontHeight = sampleSurfaceHeight(entity, chosenX, chosenZ + probeOffset, chosenY);
        float slopeX = (float) Mth.clamp((rightHeight - leftHeight) / probeDiameter, -1.5D, 1.5D);
        float slopeZ = (float) Mth.clamp((frontHeight - backHeight) / probeDiameter, -1.5D, 1.5D);

        float localX = (float) Mth.clamp(cos * deltaX - sin * deltaZ,
                -TripodScale.CLIENT_LOCAL_OFFSET_LIMIT, TripodScale.CLIENT_LOCAL_OFFSET_LIMIT);
        float localZ = (float) Mth.clamp(sin * deltaX + cos * deltaZ,
                -TripodScale.CLIENT_LOCAL_OFFSET_LIMIT, TripodScale.CLIENT_LOCAL_OFFSET_LIMIT);
        return new SurfaceContact((float) Mth.clamp(chosenY - entityY,
                TripodScale.CLIENT_HEIGHT_DELTA_MIN, TripodScale.CLIENT_HEIGHT_DELTA_MAX),
                localX, localZ, slopeX, slopeZ, hasSurface);
    }

    private static double sampleSurfaceHeight(TripodEntity entity, double x, double z, double referenceY) {
        int blockX = Mth.floor(x);
        int blockZ = Mth.floor(z);
        int baseY = Mth.floor(referenceY);
        double localX = x - blockX;
        double localZ = z - blockZ;
        double bestHeight = referenceY;
        double bestDifference = Double.MAX_VALUE;

        for (int by = baseY - 2; by <= baseY + 2; by++) {
            BlockPos pos = new BlockPos(blockX, by, blockZ);
            if (!entity.level().hasChunkAt(pos)) {
                continue;
            }
            BlockState state = entity.level().getBlockState(pos);
            VoxelShape shape = state.getCollisionShape(entity.level(), pos);
            if (shape.isEmpty()) {
                continue;
            }
            for (AABB bounds : shape.toAabbs()) {
                if (localX < bounds.minX - 0.001D || localX > bounds.maxX + 0.001D
                        || localZ < bounds.minZ - 0.001D || localZ > bounds.maxZ + 0.001D) {
                    continue;
                }
                double top = by + bounds.maxY;
                double difference = Math.abs(top - referenceY);
                if (difference < bestDifference && difference <= 1.25D) {
                    bestDifference = difference;
                    bestHeight = top;
                }
            }
        }
        return bestHeight;
    }

    private void updatePlantedFoot(TripodEntity entity, SurfaceCache cache, int index,
                                   float step, float stanceEnd, float walk, float swingProgress) {
        float localYaw = (180.0F - this.renderYaw) * Mth.DEG_TO_RAD;
        float cos = Mth.cos(localYaw);
        float sin = Mth.sin(localYaw);
        double entityX = renderX;
        double entityY = renderY;
        double entityZ = renderZ;

        if (cache.poseInitialized) {
            double dx = entityX - cache.lastEntityX;
            double dy = entityY - cache.lastEntityY;
            double dz = entityZ - cache.lastEntityZ;
            float yawDelta = Math.abs(Mth.wrapDegrees(renderYaw - cache.lastEntityYaw));
            if (dx * dx + dy * dy + dz * dz > 100.0D || yawDelta > 70.0F) {
                for (int i = 0; i < cache.anchorInitialized.length; i++) {
                    cache.anchorInitialized[i] = false;
                    cache.surfaceValid[i] = false;
                    cache.surfaceInitialized[i] = false;
                    cache.swinging[i] = false;
                    int jointBase = i * 4;
                    for (int joint = 0; joint < 4; joint++) {
                        cache.jointEulerInitialized[jointBase + joint] = false;
                    }
                    cache.bendPoleInitialized[i] = false;
                }
            }
        }

        boolean isSwing = entity.isWalkerSwinging(index);
        boolean idleNeutral = !entity.isWalkerMoving() && !isSwing;
        double baseWorldX = entityX + cos * FOOT_LOCAL_X[index] + sin * FOOT_LOCAL_Z[index];
        double baseWorldZ = entityZ - sin * FOOT_LOCAL_X[index] + cos * FOOT_LOCAL_Z[index];
        float strideLocalZ;
        if (idleNeutral) {
            strideLocalZ = 0.0F;
        } else if (step < stanceEnd) {
            strideLocalZ = -TripodSurfaceWalker.STRIDE_LENGTH * 0.5F
                    + (step / stanceEnd) * TripodSurfaceWalker.STRIDE_LENGTH;
        } else {
            float projectedSwingProgress = (step - stanceEnd) / (Mth.TWO_PI - stanceEnd);
            strideLocalZ = TripodSurfaceWalker.STRIDE_LENGTH * 0.5F
                    - projectedSwingProgress * TripodSurfaceWalker.STRIDE_LENGTH;
        }
        double projectedFootX = baseWorldX + sin * strideLocalZ;
        double projectedFootZ = baseWorldZ + cos * strideLocalZ;

        Vec3 serverAnchor = entity.getWalkerFootAnchor(index);
        if (!cache.anchorInitialized[index]) {
            Vec3 syncedStart = isSwing ? entity.getWalkerSwingStart(index) : null;
            Vec3 sampledSurface = cache.surfaceValid[index]
                    ? new Vec3(
                            projectedFootX + cos * cache.localOffsetX[index] + sin * cache.localOffsetZ[index],
                            entityY + cache.heightDelta[index],
                            projectedFootZ - sin * cache.localOffsetX[index] + cos * cache.localOffsetZ[index])
                    : null;
            // A missing client collision sample must not send this limb back to its authored
            // horizontal rest pose. Use the projected ground plane for VISUAL IK only; this
            // fallback is never published to the server and never participates in support physics.
            Vec3 projectedGround = new Vec3(projectedFootX, entityY, projectedFootZ);
            Vec3 initial = selectInitialVisualFootAnchor(
                    isSwing, serverAnchor, syncedStart, sampledSurface, projectedGround);
            cache.footAnchors[index] = initial;
            cache.swingStarts[index] = initial;
            cache.swingTargets[index] = initial;
            cache.anchorInitialized[index] = true;
        }
        // During stance, the server's world-space contact is the source of truth. This
        // prevents one client-side raycast mismatch from leaving an entire leg suspended.
        if (!isSwing && serverAnchor != null) {
            cache.footAnchors[index] = serverAnchor;
        }
        if (isSwing && !cache.swinging[index]) {
            cache.swinging[index] = true;
            cache.swingStarts[index] = cache.footAnchors[index];

            // Predict a local endpoint for the brief interval before the server packet arrives.
            float yaw = renderYaw * Mth.DEG_TO_RAD;
            double forwardX = -Mth.sin(yaw);
            double forwardZ = Mth.cos(yaw);
            double landingAdvance = TripodSurfaceWalker.landingAdvanceDistance();
            double targetX = baseWorldX + forwardX * landingAdvance;
            double targetZ = baseWorldZ + forwardZ * landingAdvance;
            SurfaceContact targetContact = findFootSurfaceAt(entity, targetX, targetZ, entityY);
            if (targetContact.valid) {
                double landedX = targetX + cos * targetContact.localOffsetX
                        + sin * targetContact.localOffsetZ;
                double landedZ = targetZ - sin * targetContact.localOffsetX
                        + cos * targetContact.localOffsetZ;
                double landedY = entityY + targetContact.heightDelta;
                cache.swingTargets[index] = new Vec3(landedX, landedY, landedZ);
                cache.targetSlopeX[index] = targetContact.slopeX;
                cache.targetSlopeZ[index] = targetContact.slopeZ;
            } else {
                cache.swingTargets[index] = cache.swingStarts[index];
                cache.targetSlopeX[index] = cache.surfaceSlopeX[index];
                cache.targetSlopeZ[index] = cache.surfaceSlopeZ[index];
            }
        }

        // The server-authoritative sole path is also the one used for impact and damage.
        if (isSwing) {
            Vec3 syncedStart = entity.getWalkerSwingStart(index);
            Vec3 syncedTarget = entity.getWalkerSwingTarget(index);
            if (syncedStart != null && syncedTarget != null) {
                boolean targetChanged = cache.swingTargets[index] == null
                        || cache.swingTargets[index].distanceToSqr(syncedTarget) > 0.01D;
                cache.swingStarts[index] = syncedStart;
                cache.swingTargets[index] = syncedTarget;
                if (targetChanged) {
                    SurfaceContact syncedContact = findFootSurfaceAt(
                            entity, syncedTarget.x, syncedTarget.z, syncedTarget.y);
                    if (syncedContact.valid) {
                        cache.targetSlopeX[index] = syncedContact.slopeX;
                        cache.targetSlopeZ[index] = syncedContact.slopeZ;
                    }
                }
            }
        } else if (cache.swinging[index]) {
            cache.footAnchors[index] = serverAnchor != null ? serverAnchor : cache.swingTargets[index];
            cache.surfaceSlopeX[index] = cache.targetSlopeX[index];
            cache.surfaceSlopeZ[index] = cache.targetSlopeZ[index];
            cache.swinging[index] = false;
        }

        Vec3 worldFoot = cache.footAnchors[index];
        if (!isSwing && serverAnchor == null && !cache.surfaceValid[index]) {
            // Keep the unverified limb visually articulated under the current chassis.
            // Unlike a real anchor, this projected point follows body motion and is not support data.
            worldFoot = new Vec3(projectedFootX, entityY, projectedFootZ);
        } else if (!isSwing && serverAnchor != null) {
            worldFoot = serverAnchor;
        }
        float activeSwingProgress = isSwing ? swingProgress : 0.0F;
        if (isSwing) {
            float reach = TripodSurfaceWalker.swingReach(activeSwingProgress);
            Vec3 start = cache.swingStarts[index];
            Vec3 target = cache.swingTargets[index];
            Vec3 blended = start.lerp(target, reach);
            Vec3 sideArc = TripodSurfaceWalker.swingSideOffset(
                    index, activeSwingProgress, entity.getWalkerSwingYaw());
            float pace = Mth.clamp(entity.getWalkerGaitRate() / TripodSurfaceWalker.GAIT_RATE,
                    TripodGaitController.MIN_RATE_MULTIPLIER, TripodGaitController.MAX_RATE_MULTIPLIER);
            double lift = TripodSurfaceWalker.STEP_LIFT
                    * TripodSurfaceWalker.swingLiftFactor(activeSwingProgress)
                    * (1.0D + (pace - 1.0F) * 0.08D);
            worldFoot = blended.add(sideArc).add(0.0D, lift, 0.0D);
        }

        float solveSlopeX = isSwing
                ? Mth.lerp(activeSwingProgress, cache.surfaceSlopeX[index], cache.targetSlopeX[index])
                : cache.surfaceSlopeX[index];
        float solveSlopeZ = isSwing
                ? Mth.lerp(activeSwingProgress, cache.surfaceSlopeZ[index], cache.targetSlopeZ[index])
                : cache.surfaceSlopeZ[index];
        solveAnchoredLeg(entity, cache, index, worldFoot,
                solveSlopeX, solveSlopeZ, isSwing, activeSwingProgress);

        cache.lastEntityX = entityX;
        cache.lastEntityY = entityY;
        cache.lastEntityZ = entityZ;
        cache.lastEntityYaw = renderYaw;
        cache.poseInitialized = true;
    }

    static Vec3 selectInitialVisualFootAnchor(boolean swinging, Vec3 serverAnchor,
                                                Vec3 syncedStart, Vec3 sampledSurface,
                                                Vec3 projectedGround) {
        if (!swinging && serverAnchor != null) {
            return serverAnchor;
        }
        if (syncedStart != null) {
            return syncedStart;
        }
        return sampledSurface != null ? sampledSurface : projectedGround;
    }

    /**
     * Calculate the ankle-part correction from the authored ankle-to-sole vector.
     * The neutral toe vector and the current target vector are expressed in assembly space;
     * the returned delta rotates the ankle part in its own local frame.
     */
    /**
     * Derives the actual ankle-to-sole vector from the model's real neutral pivot chain.
     * firstLink is hip->knee, secondLink is knee->hock, and thirdLink is hock->ankle.
     * The neutral child rotations must be applied before comparing against hip->sole.
     */
    static Vector3f calculateAnkleToSoleVector(Quaternionf baseHip, Quaternionf baseKnee,
                                               Quaternionf baseMid, Vector3f firstLink,
                                               Vector3f secondLink, Vector3f thirdLink,
                                               Vector3f hipToSole) {
        Vector3f kneeToHock = new Quaternionf(baseKnee)
                .transform(new Vector3f(secondLink));
        Vector3f hockToAnkle = new Quaternionf(baseKnee).mul(baseMid)
                .transform(new Vector3f(thirdLink));
        Vector3f hipToAnkleInLeg = new Vector3f(firstLink)
                .add(kneeToHock).add(hockToAnkle);
        Vector3f hipToAnkleInAssembly = new Quaternionf(baseHip)
                .transform(hipToAnkleInLeg);
        return new Vector3f(hipToSole).sub(hipToAnkleInAssembly);
    }

    static Quaternionf createFootRotationDelta(Quaternionf baseHip, Quaternionf baseKnee,
                                               Quaternionf baseMid, Quaternionf baseFoot,
                                               Quaternionf solvedParent, Vector3f restAnkleToSole,
                                               Vector3f targetAnkleToSole) {
        Quaternionf neutralFootFrame = new Quaternionf(baseHip).mul(baseKnee).mul(baseMid).mul(baseFoot);
        Vector3f restToeInFoot = new Quaternionf(neutralFootFrame).invert()
                .transform(new Vector3f(restAnkleToSole));
        Vector3f desiredToeInFoot = new Quaternionf(baseFoot).invert()
                .transform(new Quaternionf(solvedParent).invert()
                        .transform(new Vector3f(targetAnkleToSole)));
        return stableRotationTo(restToeInFoot, desiredToeInFoot);
    }

    /**
     * Quaternion shortest-arc rotation with a deterministic axis for the 180-degree case.
     * JOML's generic rotationTo is free to choose either perpendicular axis at that
     * singularity; a tiny numerical change can then flip a long mechanical limb.
     */
    static Vector3f stabilizeBendPole(Vector3f candidate, Vector3f targetDirection,
                                      Vector3f previousPole) {
        Vector3f target = new Vector3f(targetDirection);
        if (target.lengthSquared() < 1.0E-8F) {
            return previousPole != null && previousPole.lengthSquared() > 1.0E-8F
                    ? new Vector3f(previousPole).normalize()
                    : new Vector3f(1.0F, 0.0F, 0.0F);
        }
        target.normalize();
        Vector3f pole = new Vector3f(candidate)
                .fma(-candidate.dot(target), target);
        if (pole.lengthSquared() < 1.0E-6F && previousPole != null) {
            pole.set(previousPole).fma(-previousPole.dot(target), target);
        }
        if (pole.lengthSquared() < 1.0E-6F) {
            Vector3f basis = Math.abs(target.x) < 0.80F
                    ? new Vector3f(1.0F, 0.0F, 0.0F)
                    : new Vector3f(0.0F, 0.0F, 1.0F);
            pole.set(basis).fma(-basis.dot(target), target);
        }
        pole.normalize();
        if (previousPole != null && previousPole.lengthSquared() > 1.0E-6F) {
            Vector3f previous = new Vector3f(previousPole)
                    .fma(-previousPole.dot(target), target);
            if (previous.lengthSquared() > 1.0E-6F) {
                previous.normalize();
                if (pole.dot(previous) < 0.0F) {
                    pole.negate();
                }
                pole.lerp(previous, 0.62F).normalize();
            }
        }
        return pole;
    }

    static Quaternionf stableRotationTo(Vector3f from, Vector3f to) {
        if (from == null || to == null
                || from.lengthSquared() < 1.0E-8F || to.lengthSquared() < 1.0E-8F
                || !Float.isFinite(from.lengthSquared()) || !Float.isFinite(to.lengthSquared())) {
            return new Quaternionf();
        }

        Vector3f source = new Vector3f(from).normalize();
        Vector3f target = new Vector3f(to).normalize();
        float dot = Mth.clamp(source.dot(target), -1.0F, 1.0F);
        if (dot > 0.999999F) {
            return new Quaternionf();
        }
        if (dot < -0.9995F) {
            Vector3f basis = Math.abs(source.x) < 0.80F
                    ? new Vector3f(1.0F, 0.0F, 0.0F)
                    : new Vector3f(0.0F, 0.0F, 1.0F);
            Vector3f axis = source.cross(basis).normalize();
            return new Quaternionf().rotationAxis(Mth.PI, axis.x, axis.y, axis.z).normalize();
        }
        return new Quaternionf().rotationTo(source, target).normalize();
    }

    private void solveAnchoredLeg(TripodEntity entity, SurfaceCache cache, int index, Vec3 worldFoot,
                                  float worldSlopeX, float worldSlopeZ,
                                  boolean swinging, float swingProgress) {
        // Convert the locked world-space sole point into the model's assembly coordinates.
        float localYaw = (180.0F - this.renderYaw) * Mth.DEG_TO_RAD;
        float cos = Mth.cos(localYaw);
        float sin = Mth.sin(localYaw);
        double dx = worldFoot.x - renderX;
        double dz = worldFoot.z - renderZ;
        float localX = (float) (cos * dx - sin * dz) * 16.0F;
        float localZ = (float) (sin * dx + cos * dz) * 16.0F;
        float localY = -(float) (worldFoot.y - renderY) * 16.0F;

        Vector3f targetInAssembly = new Vector3f(
                localX - assembly.x,
                localY - assembly.y,
                localZ - assembly.z);
        Quaternionf inverseAssemblyRotation = new Quaternionf().rotationZYX(
                assembly.zRot, assembly.yRot, assembly.xRot).invert();
        inverseAssemblyRotation.transform(targetInAssembly);

        Vector3f hipPosition = new Vector3f(legs[index].x, legs[index].y, legs[index].z);
        Vector3f targetFromHip = new Vector3f(targetInAssembly).sub(hipPosition);

        Quaternionf baseHip = new Quaternionf().rotationZYX(
                baseLegZ[index], baseLegY[index], baseLegX[index]);
        Quaternionf baseKnee = new Quaternionf().rotationZYX(
                baseKneeZ[index], baseKneeRotY[index], baseKneeX[index]);
        Quaternionf baseMid = new Quaternionf().rotationZYX(
                baseMidZ[index], baseMidRotY[index], baseMidX[index]);
        Quaternionf baseFoot = new Quaternionf().rotationZYX(
                baseFootZ[index], baseFootRotY[index], baseFootX[index]);

        // The original beam is now four fixed-length pieces. These are the three links
        // between hip, first knee, second knee (hock), and ankle.
        Vector3f firstLink = new Vector3f(baseKneePosX[index], baseKneeY[index], baseKneePosZ[index]);
        Vector3f secondLink = new Vector3f(baseMidPosX[index], baseMidY[index], baseMidPosZ[index]);
        Vector3f thirdLink = new Vector3f(baseFootPosX[index], baseFootY[index], baseFootPosZ[index]);
        float firstLength = firstLink.length();
        float secondLength = secondLink.length();
        float thirdLength = thirdLink.length();
        if (firstLength < 0.01F || secondLength < 0.01F || thirdLength < 0.01F) {
            resetLegSolverContinuity(cache, index);
            return;
        }

        // HIP_TO_SOLE is the complete vector from the recentered hip pivot to the toe
        // contact. It is almost the whole leg (about 458 model units), not the short
        // ankle-to-sole offset. Subtract the actual neutral pivot chain to get the toe
        // segment that belongs beyond the ankle.
        Vector3f hipToSole = new Vector3f(
                HIP_TO_SOLE_X[index], HIP_TO_SOLE_Y[index], HIP_TO_SOLE_Z[index]);
        Vector3f restAnkleToSole = calculateAnkleToSoleVector(
                baseHip, baseKnee, baseMid, firstLink, secondLink, thirdLink, hipToSole);
        if (!Float.isFinite(restAnkleToSole.lengthSquared())
                || restAnkleToSole.lengthSquared() < 1.0E-4F) {
            resetLegSolverContinuity(cache, index);
            return;
        }

        // Add only the ground-normal correction across the short toe segment. The old
        // code used the entire hip-to-sole length here, forcing the three-link IK to
        // subtract ~29 blocks as if that were a toe and collapsing the knee chain.
        float localSlopeX = cos * worldSlopeX - sin * worldSlopeZ;
        float localSlopeZ = sin * worldSlopeX + cos * worldSlopeZ;
        Vector3f slopeCorrection = new Vector3f(
                localSlopeX * restAnkleToSole.y, 0.0F,
                localSlopeZ * restAnkleToSole.y);
        inverseAssemblyRotation.transform(slopeCorrection);
        Vector3f targetAnkleToSole = new Vector3f(restAnkleToSole).add(slopeCorrection);
        Vector3f ankleTargetAssembly = new Vector3f(targetFromHip).sub(targetAnkleToSole);

        Vector3f ankleTargetLeg = new Quaternionf(baseHip).invert()
                .transform(new Vector3f(ankleTargetAssembly));
        float distance = ankleTargetLeg.length();
        if (distance < 0.001F || !Float.isFinite(distance)) {
            resetLegSolverContinuity(cache, index);
            return;
        }

        float totalLength = firstLength + secondLength + thirdLength;
        float longestLink = Math.max(firstLength, Math.max(secondLength, thirdLength));
        float minimumReach = Math.max(0.02F, longestLink - (totalLength - longestLink) + 0.02F);
        float maximumReach = totalLength - 0.02F;
        float clampedDistance = Mth.clamp(distance, minimumReach, maximumReach);
        Vector3f targetDirection = new Vector3f(ankleTargetLeg).normalize();
        Vector3f fixedTarget = new Vector3f(targetDirection).mul(clampedDistance);

        // Pick the bend side from the hip's actual radial position around the chassis,
        // not from the source beam's local slant. The knee must bow away from the torso
        // for all three legs, including bone6 whose authored rotation is unusual.
        // The arc's first segment travels opposite the pole, so point the pole inward.
        Vector3f bendDirection = new Vector3f(-hipPosition.x, 0.0F, -hipPosition.z);
        if (bendDirection.lengthSquared() > 0.0001F) {
            new Quaternionf(baseHip).invert().transform(bendDirection);
            bendDirection.fma(-bendDirection.dot(targetDirection), targetDirection);
        }

        // If a leg is exactly above the chassis centre or the projection degenerates,
        // retain the authored joint offset as a safe deterministic fallback.
        if (bendDirection.lengthSquared() < 0.0001F) {
            bendDirection.set(firstLink)
                    .fma(-firstLink.dot(targetDirection), targetDirection);
        }
        if (bendDirection.lengthSquared() < 0.0001F) {
            bendDirection.set(secondLink)
                    .fma(-secondLink.dot(targetDirection), targetDirection);
        }
        if (bendDirection.lengthSquared() < 0.0001F) {
            float ax = Math.abs(targetDirection.x);
            float ay = Math.abs(targetDirection.y);
            float az = Math.abs(targetDirection.z);
            if (ax <= ay && ax <= az) {
                bendDirection.set(1.0F, 0.0F, 0.0F);
            } else if (ay <= az) {
                bendDirection.set(0.0F, 1.0F, 0.0F);
            } else {
                bendDirection.set(0.0F, 0.0F, 1.0F);
            }
            bendDirection.fma(-bendDirection.dot(targetDirection), targetDirection);
        }
        bendDirection.normalize();
        bendDirection = stabilizeBendPole(
                bendDirection, targetDirection,
                cache.bendPoleInitialized[index]
                        ? new Vector3f(cache.bendPole[index][0],
                                cache.bendPole[index][1], cache.bendPole[index][2])
                        : null);
        cache.bendPole[index][0] = bendDirection.x;
        cache.bendPole[index][1] = bendDirection.y;
        cache.bendPole[index][2] = bendDirection.z;
        cache.bendPoleInitialized[index] = true;

        Vector3f[] points = new Vector3f[]{
                new Vector3f(),
                new Vector3f(),
                new Vector3f(),
                new Vector3f(fixedTarget)
        };

        // Solve the three rigid struts as one smooth, controlled arc. The second hinge
        // folds a little deeper during recovery, like a heavy mechanical hock gathering
        // beneath the chassis before the foot reaches forward to plant.
        float swingFold = swinging
                ? TripodSurfaceWalker.swingLiftFactor(swingProgress) : 0.0F;
        float hockBias = swinging ? 0.14F + swingFold * 0.48F : 0.12F;
        if (!solveSmoothThreeLink(points, fixedTarget, targetDirection, bendDirection,
                firstLength, secondLength, thirdLength, hockBias)) {
            solveReachableThreeLinkFallback(points, fixedTarget, targetDirection, bendDirection,
                    firstLength, secondLength, thirdLength);
        }

        Vector3f desiredFirstLink = new Vector3f(points[1]).sub(points[0]);
        Vector3f desiredSecondLink = new Vector3f(points[2]).sub(points[1]);
        Vector3f desiredThirdLink = new Vector3f(points[3]).sub(points[2]);

        Quaternionf hipDelta = stableRotationTo(firstLink, desiredFirstLink);
        Quaternionf solvedHip = new Quaternionf(baseHip).mul(hipDelta);

        // points[] is solved in the authored leg-rest frame (baseHip^-1 has already
        // been applied to the world target above). Remove only the new hip delta here.
        // Using solvedHip would apply baseHip^-1 a second time; that is a severe error for
        // authored limbs such as bone6, whose neutral rotation is (-90, 80, -90).
        Vector3f secondInHipFrame = new Quaternionf(hipDelta).invert()
                .transform(new Vector3f(desiredSecondLink));
        Vector3f secondAfterBaseKnee = new Quaternionf(baseKnee).invert()
                .transform(secondInHipFrame);
        Quaternionf kneeDelta = stableRotationTo(secondLink, secondAfterBaseKnee);
        Quaternionf solvedKnee = new Quaternionf(baseKnee).mul(kneeDelta);

        // The second segment is now expressed in the leg-rest frame. Convert it back
        // through the solved hip delta and solved knee-local rotation only; baseHip is
        // deliberately excluded because it was removed before the IK solve began.
        Vector3f thirdInKneeFrame = new Quaternionf(hipDelta).mul(solvedKnee).invert()
                .transform(new Vector3f(desiredThirdLink));
        Vector3f thirdAfterBaseMid = new Quaternionf(baseMid).invert()
                .transform(thirdInKneeFrame);
        Quaternionf midDelta = stableRotationTo(thirdLink, thirdAfterBaseMid);
        Quaternionf solvedMid = new Quaternionf(baseMid).mul(midDelta);

        // Counter-rotate the final ankle joint against the ground normal. The four beam
        // sections keep their original lengths while the sole aligns to sloped surfaces.
        Quaternionf solvedParent = new Quaternionf(solvedHip).mul(solvedKnee).mul(solvedMid);
        Quaternionf footDelta = createFootRotationDelta(
                baseHip, baseKnee, baseMid, baseFoot, solvedParent,
                restAnkleToSole, targetAnkleToSole);
        Quaternionf solvedFoot = new Quaternionf(baseFoot).mul(footDelta);

        applyPartRotation(legs[index], solvedHip, cache, index * 4);
        applyPartRotation(knees[index], solvedKnee, cache, index * 4 + 1);
        applyPartRotation(midJoints[index], solvedMid, cache, index * 4 + 2);
        applyPartRotation(feet[index], solvedFoot, cache, index * 4 + 3);

        // Keep the pivot translations immutable; rotations are recalculated from the world anchor.
        knees[index].x = baseKneePosX[index];
        knees[index].y = baseKneeY[index];
        knees[index].z = baseKneePosZ[index];
        midJoints[index].x = baseMidPosX[index];
        midJoints[index].y = baseMidY[index];
        midJoints[index].z = baseMidPosZ[index];
        feet[index].x = baseFootPosX[index];
        feet[index].y = baseFootPosY[index];
        feet[index].z = baseFootPosZ[index];
    }


    /**
     * Solve a three-link chain as a smooth planar arc with a controlled extra fold at
     * the hock. Segment lengths stay exact and the resultant is aligned to the requested
     * ankle target, avoiding the abrupt mirrored S-bends that an unconstrained FABRIK
     * chain can settle into near a straight-leg singularity.
     */
    private static boolean solveSmoothThreeLink(Vector3f[] points, Vector3f fixedTarget,
                                                Vector3f targetDirection, Vector3f bendDirection,
                                                float firstLength, float secondLength, float thirdLength,
                                                float hockBias) {
        float desiredReach = fixedTarget.length();
        float previousTheta = 0.0F;
        float previousReach = firstLength + secondLength + thirdLength;
        float lowerTheta = 0.0F;
        float upperTheta = 0.0F;
        boolean bracketFound = false;
        final int samples = 48;
        final float maximumTheta = 1.70F;

        // Find the first decreasing-arc crossing. This avoids assuming the entire
        // trigonometric reach curve is monotonic for every hock-bias value.
        for (int sample = 1; sample <= samples; sample++) {
            float theta = maximumTheta * sample / samples;
            float reach = smoothArcReach(theta, firstLength, secondLength, thirdLength, hockBias);
            if (previousReach >= desiredReach && reach <= desiredReach) {
                lowerTheta = previousTheta;
                upperTheta = theta;
                bracketFound = true;
                break;
            }
            previousTheta = theta;
            previousReach = reach;
        }
        if (!bracketFound) {
            return false;
        }

        for (int iteration = 0; iteration < 32; iteration++) {
            float middle = (lowerTheta + upperTheta) * 0.5F;
            float reach = smoothArcReach(middle, firstLength, secondLength, thirdLength, hockBias);
            if (reach > desiredReach) {
                lowerTheta = middle;
            } else {
                upperTheta = middle;
            }
        }

        float theta = (lowerTheta + upperTheta) * 0.5F;
        float firstAngle = -theta;
        float thirdAngle = theta * (1.0F + hockBias);
        float resultantAlong = firstLength * Mth.cos(firstAngle)
                + secondLength + thirdLength * Mth.cos(thirdAngle);
        float resultantSide = firstLength * Mth.sin(firstAngle)
                + thirdLength * Mth.sin(thirdAngle);
        float alignmentAngle = (float) Math.atan2(resultantSide, resultantAlong);

        Vector3f firstDirection = new Vector3f(targetDirection)
                .mul(Mth.cos(firstAngle - alignmentAngle))
                .fma(Mth.sin(firstAngle - alignmentAngle), bendDirection).normalize();
        Vector3f middleDirection = new Vector3f(targetDirection)
                .mul(Mth.cos(-alignmentAngle))
                .fma(Mth.sin(-alignmentAngle), bendDirection).normalize();
        Vector3f thirdDirection = new Vector3f(targetDirection)
                .mul(Mth.cos(thirdAngle - alignmentAngle))
                .fma(Mth.sin(thirdAngle - alignmentAngle), bendDirection).normalize();

        points[1].set(firstDirection).mul(firstLength);
        points[2].set(points[1]).fma(secondLength, middleDirection);
        points[3].set(points[2]).fma(thirdLength, thirdDirection);

        // A bad or degenerate pole must never leave the sole visibly detached.
        float residual = points[3].distance(fixedTarget);
        return Float.isFinite(residual) && residual <= 0.05F;
    }

    private static float smoothArcReach(float theta, float firstLength, float secondLength,
                                        float thirdLength, float hockBias) {
        float firstAngle = -theta;
        float thirdAngle = theta * (1.0F + hockBias);
        float along = firstLength * Mth.cos(firstAngle)
                + secondLength + thirdLength * Mth.cos(thirdAngle);
        float side = firstLength * Mth.sin(firstAngle)
                + thirdLength * Mth.sin(thirdAngle);
        return (float) Math.sqrt(along * along + side * side);
    }

    /**
     * Conservative fallback for unusually compressed targets outside the smooth-arc
     * envelope. It keeps the knee and the two lower struts length-correct and still
     * lands the toe instead of allowing an unreachable floating pose.
     */
    private static void solveReachableThreeLinkFallback(Vector3f[] points, Vector3f fixedTarget,
                                                        Vector3f targetDirection, Vector3f bendDirection,
                                                        float firstLength, float secondLength,
                                                        float thirdLength) {
        float distance = fixedTarget.length();
        float lowerReach = secondLength + thirdLength;
        float along = (firstLength * firstLength + distance * distance
                - lowerReach * lowerReach) / (2.0F * Math.max(distance, 0.001F));
        along = Mth.clamp(along, -firstLength, firstLength);
        float bendHeight = (float) Math.sqrt(Math.max(0.0F,
                firstLength * firstLength - along * along));
        Vector3f reversePole = new Vector3f(bendDirection).negate();
        points[1].set(targetDirection).mul(along).fma(bendHeight, reversePole);

        Vector3f lowerDirection = new Vector3f(fixedTarget).sub(points[1]);
        if (lowerDirection.lengthSquared() < 0.0001F) {
            lowerDirection.set(targetDirection);
        }
        lowerDirection.normalize();
        points[2].set(points[1]).fma(secondLength, lowerDirection);
        points[3].set(points[2]).fma(thirdLength, lowerDirection);
    }

    static float unwrapAngle(float angle, float reference) {
        if (!Float.isFinite(angle) || !Float.isFinite(reference)) {
            return angle;
        }
        return angle + Mth.TWO_PI * Math.round((reference - angle) / Mth.TWO_PI);
    }

    private static void applyPartRotation(ModelPart part, Quaternionf rotation,
                                          SurfaceCache cache, int jointIndex) {
        Vector3f raw = new Quaternionf(rotation).normalize().getEulerAnglesZYX(new Vector3f());
        float[] previous = cache.jointEuler[jointIndex];
        float referenceX = cache.jointEulerInitialized[jointIndex] ? previous[0] : part.xRot;
        float referenceY = cache.jointEulerInitialized[jointIndex] ? previous[1] : part.yRot;
        float referenceZ = cache.jointEulerInitialized[jointIndex] ? previous[2] : part.zRot;

        float x = unwrapAngle(raw.x, referenceX);
        float y = unwrapAngle(raw.y, referenceY);
        float z = unwrapAngle(raw.z, referenceZ);
        float primaryCost = square(x - referenceX) + square(y - referenceY) + square(z - referenceZ);

        // ZYX Euler angles have a second equivalent representation. Pick whichever
        // representation is closest to the previous frame, avoiding +/-pi branch flips.
        float alternateX = unwrapAngle(raw.x + Mth.PI, referenceX);
        float alternateY = unwrapAngle(Mth.PI - raw.y, referenceY);
        float alternateZ = unwrapAngle(raw.z + Mth.PI, referenceZ);
        float alternateCost = square(alternateX - referenceX)
                + square(alternateY - referenceY) + square(alternateZ - referenceZ);
        if (alternateCost < primaryCost) {
            x = alternateX;
            y = alternateY;
            z = alternateZ;
        }

        part.xRot = x;
        part.yRot = y;
        part.zRot = z;
        previous[0] = x;
        previous[1] = y;
        previous[2] = z;
        cache.jointEulerInitialized[jointIndex] = true;
    }

    private static float square(float value) {
        return value * value;
    }

    private static void resetLegSolverContinuity(SurfaceCache cache, int index) {
        int jointBase = index * 4;
        for (int joint = 0; joint < 4; joint++) {
            cache.jointEulerInitialized[jointBase + joint] = false;
        }
        cache.bendPoleInitialized[index] = false;
    }

    /**
     * Tracks chassis yaw velocity so the visible upper tower lags behind a turn like
     * a massive structure with inertia. The sample is render-time only; it never
     * changes navigation, collision or the server-authoritative foot anchors.
     */
    private void updateTurnInertia(TripodEntity entity, SurfaceCache cache, float ageInTicks) {
        if (!cache.turnInitialized) {
            cache.lastTurnSampleYaw = renderYaw;
            cache.lastTurnSampleAge = ageInTicks;
            cache.turnVelocity = 0.0F;
            cache.turnInitialized = true;
            return;
        }

        float elapsed = Mth.clamp(ageInTicks - cache.lastTurnSampleAge, 0.0F, 1.5F);
        if (elapsed > 0.001F) {
            float yawDelta = Mth.wrapDegrees(renderYaw - cache.lastTurnSampleYaw);
            float measuredVelocity = Mth.clamp(yawDelta / elapsed, -3.2F, 3.2F);
            cache.turnVelocity = Mth.lerp(0.24F, cache.turnVelocity, measuredVelocity);
            cache.lastTurnSampleYaw = renderYaw;
            cache.lastTurnSampleAge = ageInTicks;
        } else {
            cache.turnVelocity = Mth.lerp(0.025F, cache.turnVelocity, 0.0F);
        }
    }

    private float getInterpolatedSwingProgress(TripodEntity entity, SurfaceCache cache) {
        int activeLeg = -1;
        for (int i = 0; i < TripodSurfaceWalker.LEG_COUNT; i++) {
            if (entity.isWalkerSwinging(i)) {
                activeLeg = i;
                break;
            }
        }
        if (activeLeg < 0) {
            cache.interpolatedSwingLeg = -1;
            cache.swingProgressInitialized = false;
            return 0.0F;
        }

        float authoritative = entity.getWalkerSwingProgress();
        if (!cache.swingProgressInitialized || cache.interpolatedSwingLeg != activeLeg
                || authoritative < cache.latestSwingProgress - 0.5F) {
            cache.interpolatedSwingLeg = activeLeg;
            cache.previousSwingProgress = authoritative;
            cache.latestSwingProgress = authoritative;
            cache.swingProgressInitialized = true;
        } else if (Math.abs(authoritative - cache.latestSwingProgress) > 0.0001F) {
            cache.previousSwingProgress = cache.latestSwingProgress;
            cache.latestSwingProgress = authoritative;
        }
        return Mth.clamp(Mth.lerp(renderPartialTicks,
                cache.previousSwingProgress, cache.latestSwingProgress), 0.0F, 1.0F);
    }

    private float getRenderGaitPhase(TripodEntity entity, SurfaceCache cache, float ageInTicks) {
        float authoritativePhase = entity.getWalkerGaitPhase();
        if (!cache.gaitInitialized) {
            cache.renderGaitPhase = authoritativePhase;
            cache.lastGaitAge = ageInTicks;
            cache.gaitInitialized = true;
            return cache.renderGaitPhase;
        }

        float elapsed = Mth.clamp(ageInTicks - cache.lastGaitAge, 0.0F, 1.0F);
        if (entity.isWalkerMoving()) {
            cache.renderGaitPhase += elapsed * entity.getWalkerGaitRate();
        } else {
            cache.renderGaitPhase = authoritativePhase;
        }
        float phaseError = authoritativePhase - cache.renderGaitPhase;
        while (phaseError > Mth.PI) phaseError -= Mth.TWO_PI;
        while (phaseError < -Mth.PI) phaseError += Mth.TWO_PI;
        cache.renderGaitPhase = (cache.renderGaitPhase + phaseError * 0.42F + Mth.TWO_PI) % Mth.TWO_PI;
        cache.lastGaitAge = ageInTicks;
        return cache.renderGaitPhase;
    }

    @Override
    public ModelPart root() {
        return root;
    }

    private static float smoothStep(float value) {
        float t = Mth.clamp(value, 0.0F, 1.0F);
        return t * t * t * (t * (t * 6.0F - 15.0F) + 10.0F);
    }

    @Override
    public void setupAnim(TripodEntity entity, float limbSwing, float limbSwingAmount, float ageInTicks,
                          float netHeadYaw, float headPitch) {
        renderPartialTicks = Mth.clamp(ageInTicks - entity.tickCount, 0.0F, 1.0F);
        renderX = Mth.lerp((double) renderPartialTicks, entity.xo, entity.getX());
        renderY = Mth.lerp((double) renderPartialTicks, entity.yo, entity.getY());
        renderZ = Mth.lerp((double) renderPartialTicks, entity.zo, entity.getZ());
        renderYaw = Mth.rotLerp(renderPartialTicks, entity.yRotO, entity.getYRot());
        SurfaceCache contacts = getSurfaceCache(entity);
        float swingProgress = getInterpolatedSwingProgress(entity, contacts);
        float targetWalk = entity.isWalkerMoving() ? 1.0F : 0.0F;
        contacts.walkBlend = Mth.lerp(0.12F, contacts.walkBlend, targetWalk);
        float walk = contacts.walkBlend;
        float gaitSpeed = Mth.clamp(entity.getWalkerGaitRate() / TripodSurfaceWalker.GAIT_RATE,
                TripodGaitController.MIN_RATE_MULTIPLIER, TripodGaitController.MAX_RATE_MULTIPLIER);
        float fastBlend = Mth.clamp(
                (gaitSpeed - TripodGaitController.MIN_RATE_MULTIPLIER)
                        / (TripodGaitController.MAX_RATE_MULTIPLIER - TripodGaitController.MIN_RATE_MULTIPLIER),
                0.0F, 1.0F);
        float cycle = getRenderGaitPhase(entity, contacts, ageInTicks);
        updateTurnInertia(entity, contacts, ageInTicks);
        float turnLoad = Mth.clamp(contacts.turnVelocity / 2.45F, -1.0F, 1.0F);
        float idle = Mth.sin(ageInTicks * 0.035F);
        float slowSway = Mth.sin(ageInTicks * 0.018F);

        // The three-legged machine keeps two feet planted while the third makes its long reach.
        final float stanceEnd = Mth.TWO_PI * TripodSurfaceWalker.STANCE_FRACTION;
        float supportX = 0.0F;
        float supportZ = 0.0F;
        float supportCount = 0.0F;
        float supportAx = 0.0F;
        float supportAz = 0.0F;
        float supportBx = 0.0F;
        float supportBz = 0.0F;
        float totalLift = 0.0F;
        float supportHeight = 0.0F;
        float heightMomentX = 0.0F;
        float heightMomentZ = 0.0F;
        float supportXX = 0.0F;
        float supportZZ = 0.0F;

        // Fit the chassis balance from the exact server-authored world contacts, not
        // nominal foot pivots. This includes the long fore/aft stride offset and the
        // true terrain height of each planted foot.
        float supportYaw = (180.0F - renderYaw) * Mth.DEG_TO_RAD;
        float supportCos = Mth.cos(supportYaw);
        float supportSin = Mth.sin(supportYaw);
        for (int i = 0; i < legs.length; i++) {
            if (!TripodSurfaceWalker.isLegActive(i)) {
                continue;
            }
            if (!entity.isWalkerSwinging(i)) {
                Vec3 anchor = entity.getWalkerFootAnchor(i);
                if (entity.hasWalkerFootAnchorSample(i) && anchor == null) {
                    continue;
                }
                float footX;
                float footZ;
                float footHeight;
                if (anchor != null) {
                    double worldDX = anchor.x - renderX;
                    double worldDZ = anchor.z - renderZ;
                    footX = (float) (supportCos * worldDX - supportSin * worldDZ);
                    footZ = (float) (supportSin * worldDX + supportCos * worldDZ);
                    footHeight = (float) (anchor.y - renderY);
                } else {
                    // Before the server's first sample, only a successful local collision probe
                    // may temporarily contribute to the visual balance estimate.
                    if (!contacts.surfaceValid[i]) {
                        continue;
                    }
                    footX = FOOT_LOCAL_X[i] + contacts.localOffsetX[i];
                    footZ = FOOT_LOCAL_Z[i] + contacts.localOffsetZ[i];
                    footHeight = contacts.heightDelta[i];
                }
                if (supportCount == 0.0F) {
                    supportAx = footX;
                    supportAz = footZ;
                } else if (supportCount == 1.0F) {
                    supportBx = footX;
                    supportBz = footZ;
                }
                supportX += footX;
                supportZ += footZ;
                supportHeight += footHeight;
                heightMomentX += footX * footHeight;
                heightMomentZ += footZ * footHeight;
                supportXX += footX * footX;
                supportZZ += footZ * footZ;
                supportCount += 1.0F;
            } else {
                totalLift += TripodSurfaceWalker.swingLiftFactor(swingProgress);
            }
        }

        float measuredSupportX = supportCount > 0.0F ? supportX / supportCount : 0.0F;
        float measuredSupportZ = supportCount > 0.0F ? supportZ / supportCount : 0.0F;
        if (supportCount == 2.0F) {
            // With one leg airborne, the support polygon collapses to the line between
            // the two planted feet. Project the chassis origin onto that line.
            float lineX = supportBx - supportAx;
            float lineZ = supportBz - supportAz;
            float lineLengthSqr = lineX * lineX + lineZ * lineZ;
            if (lineLengthSqr > 0.0001F) {
                float projection = Mth.clamp(
                        -(supportAx * lineX + supportAz * lineZ) / lineLengthSqr, 0.0F, 1.0F);
                measuredSupportX = supportAx + lineX * projection;
                measuredSupportZ = supportAz + lineZ * projection;
            }
        }
        // Smooth the load transfer as one pair of feet takes over from the previous pair.
        // The centroid comes from the real collision contacts, so stairs and partial blocks
        // move the chassis' balance point instead of only changing the leg pose.
        if (!contacts.supportCenterInitialized) {
            contacts.supportCenterX = measuredSupportX;
            contacts.supportCenterZ = measuredSupportZ;
            contacts.supportCenterInitialized = true;
        } else {
            float transferRate = walk > 0.05F ? 0.12F : 0.055F;
            contacts.supportCenterX = Mth.lerp(transferRate,
                    contacts.supportCenterX, measuredSupportX);
            contacts.supportCenterZ = Mth.lerp(transferRate,
                    contacts.supportCenterZ, measuredSupportZ);
        }
        float supportLeanX = contacts.supportCenterX * 0.75F
                + Mth.sin(cycle * 3.0F - 0.55F) * 0.012F;
        float supportLeanZ = contacts.supportCenterZ;
        float tripodCenterZ = (FOOT_LOCAL_Z[0] + FOOT_LOCAL_Z[1] + FOOT_LOCAL_Z[2]) / 3.0F;
        float supportForeAftOffset = supportLeanZ - tripodCenterZ;
        float meanSupportHeight = supportCount > 0.0F ? supportHeight / supportCount : 0.0F;
        float terrainVarianceX = supportCount > 1.0F
                ? supportXX - supportX * supportX / supportCount : 1.0F;
        float terrainVarianceZ = supportCount > 1.0F
                ? supportZZ - supportZ * supportZ / supportCount : 1.0F;
        float terrainSlopeX = supportCount > 1.0F
                ? (heightMomentX - supportX * supportHeight / supportCount)
                / Math.max(1.0F, terrainVarianceX) : 0.0F;
        float terrainSlopeZ = supportCount > 1.0F
                ? (heightMomentZ - supportZ * supportHeight / supportCount)
                / Math.max(1.0F, terrainVarianceZ) : 0.0F;
        float liftBob = totalLift / 3.0F;
        float strideRock = Mth.sin(cycle - 0.62F);
        // One compression impulse per actual foot plant (three per full cycle), not a
        // doubled-frequency cosine that made the chassis chatter between contacts.
        float footfallImpact = 0.0F;
        float takeoffLoad = 0.0F;
        float landingRebound = 0.0F;
        for (int i = 0; i < legs.length; i++) {
            float step = (cycle + LEG_PHASE[i]) % Mth.TWO_PI;
            if (step < 0.0F) step += Mth.TWO_PI;

            // The body compresses just before a leg unloads, as its two remaining
            // supports accept the machine's weight.
            if (step >= stanceEnd - 0.34F && step < stanceEnd) {
                float load = smoothStep((step - (stanceEnd - 0.34F)) / 0.34F);
                takeoffLoad = Math.max(takeoffLoad, load);
            }
            // Hard compression on contact, followed by one delayed, damped rebound.
            if (step < 0.24F) {
                footfallImpact = Math.max(footfallImpact, 1.0F - smoothStep(step / 0.24F));
            } else if (step < 1.10F) {
                float reboundPhase = (step - 0.24F) / 0.86F;
                landingRebound = Math.max(landingRebound, Mth.sin(reboundPhase * Mth.PI));
            }
        }

        // Shift the complete chassis toward the loaded tripod and roll it over that support.
        // The planted-foot IK below compensates for this transform, keeping soles on the ground.
        assembly.x = (supportLeanX * Mth.lerp(fastBlend, 6.10F, 7.10F)
                - turnLoad * 1.55F) * MOTION_SCALE * walk;
        // A larger vertical load transfer makes the tower settle over its planted legs.
        assembly.y = ROOT_Y + idle * 0.07F * MOTION_SCALE
                 + liftBob * Mth.lerp(fastBlend, 0.90F, 1.05F) * MOTION_SCALE * walk
                 + landingRebound * 5.80F * MOTION_SCALE * walk
                - footfallImpact * Mth.lerp(fastBlend, 13.0F, 15.0F) * MOTION_SCALE * walk
                - takeoffLoad * 3.20F * MOTION_SCALE * walk
                - Mth.clamp(meanSupportHeight, -0.5F, 2.0F) * 0.40F * MOTION_SCALE;
        // A planted leg punches the chassis backward; the delayed rebound catches up
        // after the impact while the next leg is already preparing to lift.
        float supportPitchShift = Mth.clamp(supportForeAftOffset * 0.12F, -0.55F, 0.55F);
        assembly.z = (strideRock * 1.05F + supportPitchShift - footfallImpact * 3.05F
                + takeoffLoad * 0.95F - landingRebound * 0.82F) * MOTION_SCALE * walk;
        assembly.xRot = strideRock * Mth.lerp(fastBlend, 0.035F, 0.045F) * walk
                + takeoffLoad * 0.021F * walk - footfallImpact * 0.040F * walk
                + landingRebound * 0.013F * walk
                + Mth.clamp(-supportLeanZ * 0.003F, -0.012F, 0.012F) * walk
                + Mth.clamp(terrainSlopeZ * 0.050F, -0.025F, 0.025F)
                + (slowSway * 0.004F) * (1.0F - walk)
                - turnLoad * 0.008F * walk;
        assembly.zRot = Mth.clamp(supportLeanX * Mth.lerp(fastBlend, 0.045F, 0.060F),
                -Mth.lerp(fastBlend, 0.070F, 0.085F), Mth.lerp(fastBlend, 0.070F, 0.085F)) * walk
                + Mth.clamp(terrainSlopeX * 0.050F, -0.025F, 0.025F)
                + Mth.sin(ageInTicks * 0.013F) * 0.003F
                + turnLoad * 0.030F * walk;
        // The entire tower counter-rotates a fraction behind the lower chassis.
        assembly.yRot = baseAssemblyY - turnLoad * 0.020F * walk;

        // The sensor scans independently and counteracts a fraction of the body's pitch.
        // The sensor has a longer mechanical travel than a humanoid head and visibly
        // follows the independent look controller while the chassis keeps its course.
        int rayState = entity.getHeatRayState();
        float rayProgress = entity.getHeatRayProgress();
        float rayLoad = rayState == 1 ? rayProgress
                : rayState == 2 ? 1.0F - rayProgress * 0.16F : 0.0F;
        float rayRecoil = rayState == 2 ? Mth.sin(ageInTicks * 1.45F) * 0.025F : 0.0F;
        sensor.xRot = baseSensorX + headPitch * 0.0050F - assembly.xRot * 0.56F
                + footfallImpact * 0.006F
                + Mth.sin(ageInTicks * 0.010F) * (walk > 0.05F ? 0.035F : 0.050F)
                + Mth.sin(ageInTicks * 0.027F) * (walk > 0.05F ? 0.006F : 0.009F)
                + rayLoad * 0.040F + rayRecoil * 0.60F;
        sensor.yRot = baseSensorY + netHeadYaw * 0.0058F
                + Mth.sin(ageInTicks * 0.007F) * 0.055F
                + Mth.sin(ageInTicks * 0.019F) * 0.009F
                - turnLoad * 0.015F * walk;
        sensor.zRot = baseSensorZ - assembly.zRot * 0.55F - rayLoad * 0.010F;
        float sensorServo = Mth.sin(ageInTicks * 0.015F) * (walk > 0.05F ? 0.014F : 0.022F);
        leftSide.zRot = baseLeftZ + sensorServo + footfallImpact * 0.012F + rayLoad * 0.026F;
        rightSide.zRot = baseRightZ - sensorServo - footfallImpact * 0.012F - rayLoad * 0.026F;

        for (int i = 0; i < legs.length; i++) {
            if (!TripodSurfaceWalker.isLegActive(i)) {
                continue;
            }
            float step = (cycle + LEG_PHASE[i]) % Mth.TWO_PI;
            if (step < 0.0F) {
                step += Mth.TWO_PI;
            }

            float stride;
            float lift;
            float touchdown;
            float support;
            if (!entity.isWalkerSwinging(i)) {
                // A mostly linear planted sweep reduces foot skating while the chassis advances.
                float stance = step / stanceEnd;
                stride = 0.40F - stance * 0.80F;
                lift = 0.0F;
                touchdown = 0.0F;
                support = 1.0F;
            } else {
                // Use the server's exact recovery progress rather than a separately interpolated phase.
                float swing = entity.getWalkerSwingProgress();
                stride = -0.40F + TripodSurfaceWalker.swingReach(swing) * 0.80F;
                lift = TripodSurfaceWalker.swingLiftFactor(swing);
                touchdown = smoothStep((swing - 0.76F) / 0.24F);
                support = 0.0F;
            }

            float terrainDelta = contacts.heightDelta[i];
            lift *= Mth.lerp(fastBlend, 1.0F, 1.16F);
            float contactWeight = 1.0F - walk * lift;
            float idleProbe = (1.0F - walk) * Math.max(0.0F,
                    Mth.sin(ageInTicks * 0.021F + i * 1.85F)) * 0.020F;

            // The recentered hip is now at the real proximal end of the metallic strut.
            // Swing is angular at the hip; knee flexion is delayed until the recovery phase.
            float climbBlend = smoothStep((terrainDelta - 0.30F) / 5.7F);
            // Tree and raised-branch contacts fold the leg at the hip and knee instead of
            // stretching a single lower segment into a visibly detached foot.
            float hipClimb = climbBlend * 0.50F;
            float hipSwing = stride * Mth.lerp(fastBlend, 0.82F, 0.98F) * walk
                    + idleProbe * 0.45F - hipClimb;
            legs[i].xRot = baseLegX[i] + hipSwing;
            legs[i].yRot = baseLegY[i] + LEG_SIDE_SIGN[i] * (0.020F + lift * 0.030F);
            legs[i].zRot = baseLegZ[i] + LEG_SIDE_SIGN[i] * (0.022F + (1.0F - support) * 0.020F);

            float terrainFlex = Mth.clamp(terrainDelta * 0.020F, -0.10F, 0.13F) * contactWeight;
            float kneeFlex = walk * (lift * Mth.lerp(fastBlend, 1.12F, 1.30F) + touchdown * 0.20F)
                    + terrainFlex + climbBlend * 0.82F + idleProbe * 0.25F;
            float kneeSide = walk * lift * 0.060F + terrainDelta * 0.006F * contactWeight;

            knees[i].xRot = baseKneeX[i] + kneeFlex;
            // IK below positions the knee and ankle pivots without stretching either segment.
            knees[i].y = baseKneeY[i];
            knees[i].zRot = baseKneeZ[i] + LEG_SIDE_SIGN[i] * kneeSide;

            // The ankle counters both moving joints and keeps the foot pad close to horizontal.
            feet[i].xRot = baseFootX[i] - (hipSwing + kneeFlex) * 0.94F;
            feet[i].zRot = baseFootZ[i] - LEG_SIDE_SIGN[i] * kneeSide * 0.70F;
            updatePlantedFoot(entity, contacts, i, step, stanceEnd, walk, swingProgress);
        }
    }
}
