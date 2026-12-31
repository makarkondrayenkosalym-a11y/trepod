package com.makar.alien.entity;

import com.makar.alien.AlienMod;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.util.DefaultRandomPos;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.common.ForgeMod;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ClipContext;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.EnumSet;

/**
 * Giant mechanical tripod. It inherits IronGolem for combat-mod compatibility and uses planted-foot
 * impacts to strike entities caught beneath its advancing legs.
 */
public final class TripodEntity extends IronGolem {
    private static final double PLAYER_SEARCH_RANGE = TripodScale.PLAYER_SEARCH_RANGE;
    private static final double STOP_DISTANCE = TripodScale.PLAYER_STOP_DISTANCE;
    private static final double STOP_DISTANCE_SQR = STOP_DISTANCE * STOP_DISTANCE;
    private static final EntityDataAccessor<Float> DATA_GAIT_PHASE =
            SynchedEntityData.defineId(TripodEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Boolean> DATA_WALKING =
            SynchedEntityData.defineId(TripodEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Float> DATA_GAIT_RATE =
            SynchedEntityData.defineId(TripodEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Integer> DATA_HEAT_RAY_STATE =
            SynchedEntityData.defineId(TripodEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Float> DATA_HEAT_RAY_PROGRESS =
            SynchedEntityData.defineId(TripodEntity.class, EntityDataSerializers.FLOAT);
    private static final int HEAT_RAY_CHARGE_TICKS = 48;
    private static final int HEAT_RAY_FIRE_TICKS = 18;
    private static final double HEAT_RAY_RANGE = TripodScale.HEAT_RAY_RANGE;
    private static final double HEAT_RAY_RADIUS = TripodScale.HEAT_RAY_RADIUS;
    private static final EntityDataAccessor<Integer> DATA_SWING_LEG =
            SynchedEntityData.defineId(TripodEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Boolean> DATA_SWING_ACTIVE =
            SynchedEntityData.defineId(TripodEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<BlockPos> DATA_SWING_ORIGIN =
            SynchedEntityData.defineId(TripodEntity.class, EntityDataSerializers.BLOCK_POS);
    private static final EntityDataAccessor<Float> DATA_SWING_START_X =
            SynchedEntityData.defineId(TripodEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> DATA_SWING_START_Y =
            SynchedEntityData.defineId(TripodEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> DATA_SWING_START_Z =
            SynchedEntityData.defineId(TripodEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> DATA_SWING_TARGET_X =
            SynchedEntityData.defineId(TripodEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> DATA_SWING_TARGET_Y =
            SynchedEntityData.defineId(TripodEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> DATA_SWING_TARGET_Z =
            SynchedEntityData.defineId(TripodEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> DATA_SWING_PROGRESS =
            SynchedEntityData.defineId(TripodEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> DATA_SWING_YAW =
            SynchedEntityData.defineId(TripodEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Integer> DATA_FOOT_ANCHOR_MASK =
            SynchedEntityData.defineId(TripodEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> DATA_FOOT_ANCHOR_KNOWN_MASK =
            SynchedEntityData.defineId(TripodEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<BlockPos> DATA_FOOT_0_ORIGIN =
            SynchedEntityData.defineId(TripodEntity.class, EntityDataSerializers.BLOCK_POS);
    private static final EntityDataAccessor<Float> DATA_FOOT_0_X =
            SynchedEntityData.defineId(TripodEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> DATA_FOOT_0_Y =
            SynchedEntityData.defineId(TripodEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> DATA_FOOT_0_Z =
            SynchedEntityData.defineId(TripodEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<BlockPos> DATA_FOOT_1_ORIGIN =
            SynchedEntityData.defineId(TripodEntity.class, EntityDataSerializers.BLOCK_POS);
    private static final EntityDataAccessor<Float> DATA_FOOT_1_X =
            SynchedEntityData.defineId(TripodEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> DATA_FOOT_1_Y =
            SynchedEntityData.defineId(TripodEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> DATA_FOOT_1_Z =
            SynchedEntityData.defineId(TripodEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<BlockPos> DATA_FOOT_2_ORIGIN =
            SynchedEntityData.defineId(TripodEntity.class, EntityDataSerializers.BLOCK_POS);
    private static final EntityDataAccessor<Float> DATA_FOOT_2_X =
            SynchedEntityData.defineId(TripodEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> DATA_FOOT_2_Y =
            SynchedEntityData.defineId(TripodEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> DATA_FOOT_2_Z =
            SynchedEntityData.defineId(TripodEntity.class, EntityDataSerializers.FLOAT);
    private static final float DEFAULT_GAIT_RATE = 0.03926991F;
    private int hornCooldown = 20 * 18;
    private int heatRayCooldown = 20 * 5;
    private int heatRayChargeTicks;
    private int heatRayFireTicks;
    private LivingEntity heatRayTarget;
    private Vec3 heatRayLockedPoint;
    private int stepCounter;
    private final TripodSurfaceWalker surfaceWalker = new TripodSurfaceWalker(this);

    public TripodEntity(EntityType<? extends IronGolem> type, Level level) {
        super(type, level);
        this.xpReward = 48;
        // An 81-block tower with a wide, multi-jointed three-leg chassis.
        this.setMaxUpStep(2.0F);
    }

    @Override
    protected void defineSynchedData() {
        super.defineSynchedData();
        this.entityData.define(DATA_GAIT_PHASE, 0.0F);
        this.entityData.define(DATA_WALKING, false);
        this.entityData.define(DATA_GAIT_RATE, DEFAULT_GAIT_RATE);
        this.entityData.define(DATA_HEAT_RAY_STATE, 0);
        this.entityData.define(DATA_HEAT_RAY_PROGRESS, 0.0F);
        this.entityData.define(DATA_SWING_LEG, -1);
        this.entityData.define(DATA_SWING_ACTIVE, false);
        this.entityData.define(DATA_SWING_ORIGIN, new BlockPos(0, 0, 0));
        this.entityData.define(DATA_SWING_START_X, 0.0F);
        this.entityData.define(DATA_SWING_START_Y, 0.0F);
        this.entityData.define(DATA_SWING_START_Z, 0.0F);
        this.entityData.define(DATA_SWING_TARGET_X, 0.0F);
        this.entityData.define(DATA_SWING_TARGET_Y, 0.0F);
        this.entityData.define(DATA_SWING_TARGET_Z, 0.0F);
        this.entityData.define(DATA_SWING_PROGRESS, 0.0F);
        this.entityData.define(DATA_SWING_YAW, 0.0F);
        this.entityData.define(DATA_FOOT_ANCHOR_MASK, 0);
        this.entityData.define(DATA_FOOT_ANCHOR_KNOWN_MASK, 0);
        this.entityData.define(DATA_FOOT_0_ORIGIN, BlockPos.ZERO);
        this.entityData.define(DATA_FOOT_0_X, 0.0F);
        this.entityData.define(DATA_FOOT_0_Y, 0.0F);
        this.entityData.define(DATA_FOOT_0_Z, 0.0F);
        this.entityData.define(DATA_FOOT_1_ORIGIN, BlockPos.ZERO);
        this.entityData.define(DATA_FOOT_1_X, 0.0F);
        this.entityData.define(DATA_FOOT_1_Y, 0.0F);
        this.entityData.define(DATA_FOOT_1_Z, 0.0F);
        this.entityData.define(DATA_FOOT_2_ORIGIN, BlockPos.ZERO);
        this.entityData.define(DATA_FOOT_2_X, 0.0F);
        this.entityData.define(DATA_FOOT_2_Y, 0.0F);
        this.entityData.define(DATA_FOOT_2_Z, 0.0F);
    }

    public float getWalkerGaitPhase() {
        return this.entityData.get(DATA_GAIT_PHASE);
    }

    public boolean isWalkerMoving() {
        return this.entityData.get(DATA_WALKING);
    }

    /**
     * The server owns the active swing leg. Rendering must not infer a lifted foot
     * from a locally interpolated phase, otherwise a client can show a leg in the air
     * after the server has already stopped the gait.
     */
    public boolean isWalkerSwinging(int leg) {
        return this.entityData.get(DATA_SWING_ACTIVE)
                && this.entityData.get(DATA_SWING_LEG) == leg;
    }

    /**
     * Server-authored progress of the one active recovery step. This avoids combining
     * a delayed/interpolated gait phase with a newer swing-leg flag on the client.
     */
    public float getWalkerSwingProgress() {
        return this.entityData.get(DATA_SWING_ACTIVE)
                ? Mth.clamp(this.entityData.get(DATA_SWING_PROGRESS), 0.0F, 1.0F) : 0.0F;
    }

    /** Heading captured when the swing begins; the foot arc does not swivel with the chassis. */
    public float getWalkerSwingYaw() {
        return this.entityData.get(DATA_SWING_YAW);
    }

    /** True after the server sampled this foot, including an explicit no-contact result. */
    public boolean hasWalkerFootAnchorSample(int leg) {
        return leg >= 0 && leg < TripodSurfaceWalker.LEG_COUNT
                && (this.entityData.get(DATA_FOOT_ANCHOR_KNOWN_MASK) & (1 << leg)) != 0;
    }

    /**
     * Server-authoritative world-space contact for a planted foot. The bit mask makes an
     * uninitialized anchor distinguishable from a legitimate contact at world origin.
     */
    public Vec3 getWalkerFootAnchor(int leg) {
        if (leg < 0 || leg >= TripodSurfaceWalker.LEG_COUNT
                || (this.entityData.get(DATA_FOOT_ANCHOR_MASK) & (1 << leg)) == 0) {
            return null;
        }
        BlockPos origin = this.entityData.get(footAnchorOriginAccessor(leg));
        return new Vec3(
                origin.getX() + this.entityData.get(footAnchorXAccessor(leg)),
                origin.getY() + this.entityData.get(footAnchorYAccessor(leg)),
                origin.getZ() + this.entityData.get(footAnchorZAccessor(leg)));
    }

    void setWalkerFootAnchor(int leg, Vec3 contact) {
        if (leg < 0 || leg >= TripodSurfaceWalker.LEG_COUNT || contact == null) {
            return;
        }
        BlockPos origin = BlockPos.containing(contact.x, contact.y, contact.z);
        this.entityData.set(footAnchorOriginAccessor(leg), origin);
        this.entityData.set(footAnchorXAccessor(leg), (float) (contact.x - origin.getX()));
        this.entityData.set(footAnchorYAccessor(leg), (float) (contact.y - origin.getY()));
        this.entityData.set(footAnchorZAccessor(leg), (float) (contact.z - origin.getZ()));
        this.entityData.set(DATA_FOOT_ANCHOR_MASK,
                this.entityData.get(DATA_FOOT_ANCHOR_MASK) | (1 << leg));
        this.entityData.set(DATA_FOOT_ANCHOR_KNOWN_MASK,
                this.entityData.get(DATA_FOOT_ANCHOR_KNOWN_MASK) | (1 << leg));
    }

    /** Clear a contact while preserving the fact that the server sampled this foot. */
    void clearWalkerFootAnchor(int leg) {
        if (leg < 0 || leg >= TripodSurfaceWalker.LEG_COUNT) {
            return;
        }
        this.entityData.set(DATA_FOOT_ANCHOR_MASK,
                this.entityData.get(DATA_FOOT_ANCHOR_MASK) & ~(1 << leg));
        this.entityData.set(DATA_FOOT_ANCHOR_KNOWN_MASK,
                this.entityData.get(DATA_FOOT_ANCHOR_KNOWN_MASK) | (1 << leg));
    }

    private static EntityDataAccessor<BlockPos> footAnchorOriginAccessor(int leg) {
        switch (leg) {
            case 0: return DATA_FOOT_0_ORIGIN;
            case 1: return DATA_FOOT_1_ORIGIN;
            case 2: return DATA_FOOT_2_ORIGIN;
            default: throw new IllegalArgumentException("Invalid tripod leg: " + leg);
        }
    }

    private static EntityDataAccessor<Float> footAnchorXAccessor(int leg) {
        switch (leg) {
            case 0: return DATA_FOOT_0_X;
            case 1: return DATA_FOOT_1_X;
            case 2: return DATA_FOOT_2_X;
            default: throw new IllegalArgumentException("Invalid tripod leg: " + leg);
        }
    }

    private static EntityDataAccessor<Float> footAnchorYAccessor(int leg) {
        switch (leg) {
            case 0: return DATA_FOOT_0_Y;
            case 1: return DATA_FOOT_1_Y;
            case 2: return DATA_FOOT_2_Y;
            default: throw new IllegalArgumentException("Invalid tripod leg: " + leg);
        }
    }

    private static EntityDataAccessor<Float> footAnchorZAccessor(int leg) {
        switch (leg) {
            case 0: return DATA_FOOT_0_Z;
            case 1: return DATA_FOOT_1_Z;
            case 2: return DATA_FOOT_2_Z;
            default: throw new IllegalArgumentException("Invalid tripod leg: " + leg);
        }
    }

    public float getWalkerGaitRate() {
        return this.entityData.get(DATA_GAIT_RATE);
    }

    /** 0 = idle, 1 = charging, 2 = firing. Synchronized for client-side weapon animation. */
    public int getHeatRayState() {
        return this.entityData.get(DATA_HEAT_RAY_STATE);
    }

    public float getHeatRayProgress() {
        return this.entityData.get(DATA_HEAT_RAY_PROGRESS);
    }

    public Vec3 getWalkerSwingStart(int leg) {
        if (!this.entityData.get(DATA_SWING_ACTIVE) || this.entityData.get(DATA_SWING_LEG) != leg) return null;
        BlockPos origin = this.entityData.get(DATA_SWING_ORIGIN);
        return new Vec3(
                origin.getX() + this.entityData.get(DATA_SWING_START_X),
                origin.getY() + this.entityData.get(DATA_SWING_START_Y),
                origin.getZ() + this.entityData.get(DATA_SWING_START_Z));
    }

    public Vec3 getWalkerSwingTarget(int leg) {
        if (!this.entityData.get(DATA_SWING_ACTIVE) || this.entityData.get(DATA_SWING_LEG) != leg) return null;
        BlockPos origin = this.entityData.get(DATA_SWING_ORIGIN);
        return new Vec3(
                origin.getX() + this.entityData.get(DATA_SWING_TARGET_X),
                origin.getY() + this.entityData.get(DATA_SWING_TARGET_Y),
                origin.getZ() + this.entityData.get(DATA_SWING_TARGET_Z));
    }

    void setWalkerSwing(int leg, Vec3 start, Vec3 target, float yawDegrees) {
        // Absolute doubles preserve large world coordinates; float offsets stay small and precise.
        BlockPos origin = BlockPos.containing(this.position());
        this.entityData.set(DATA_SWING_ORIGIN, origin);
        this.entityData.set(DATA_SWING_START_X, (float) (start.x - origin.getX()));
        this.entityData.set(DATA_SWING_START_Y, (float) (start.y - origin.getY()));
        this.entityData.set(DATA_SWING_START_Z, (float) (start.z - origin.getZ()));
        this.entityData.set(DATA_SWING_TARGET_X, (float) (target.x - origin.getX()));
        this.entityData.set(DATA_SWING_TARGET_Y, (float) (target.y - origin.getY()));
        this.entityData.set(DATA_SWING_TARGET_Z, (float) (target.z - origin.getZ()));
        this.entityData.set(DATA_SWING_YAW, yawDegrees);
        this.entityData.set(DATA_SWING_PROGRESS, 0.0F);
        this.entityData.set(DATA_SWING_LEG, leg);
        this.entityData.set(DATA_SWING_ACTIVE, true);
    }

    void setWalkerSwingProgress(float progress) {
        if (this.entityData.get(DATA_SWING_ACTIVE)) {
            this.entityData.set(DATA_SWING_PROGRESS, Mth.clamp(progress, 0.0F, 1.0F));
        }
    }

    void clearWalkerSwing() {
        this.entityData.set(DATA_SWING_PROGRESS, 0.0F);
        this.entityData.set(DATA_SWING_ACTIVE, false);
        this.entityData.set(DATA_SWING_LEG, -1);
    }

    void setWalkerMotion(float phase, boolean moving) {
        setWalkerMotion(phase, moving, DEFAULT_GAIT_RATE);
    }

    void setWalkerMotion(float phase, boolean moving, float gaitRate) {
        this.entityData.set(DATA_GAIT_PHASE, phase);
        this.entityData.set(DATA_WALKING, moving);
        this.entityData.set(DATA_GAIT_RATE, gaitRate);
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Mob.createMobAttributes()
                .add(Attributes.MAX_HEALTH, 520.0D)
                .add(Attributes.MOVEMENT_SPEED, 0.16D)
                .add(Attributes.ATTACK_DAMAGE, 40.0D)
                .add(Attributes.ARMOR, 28.0D)
                // Combat integrations query this value while resolving melee and projectile damage.
                .add(Attributes.ARMOR_TOUGHNESS, 10.0D)
                .add(Attributes.FOLLOW_RANGE, TripodScale.PLAYER_SEARCH_RANGE)
                .add(Attributes.KNOCKBACK_RESISTANCE, 1.0D)
                // Forge 1.20.1 reads this attribute in LivingEntity.travel; custom mobs must declare it.
                .add(ForgeMod.ENTITY_GRAVITY.get(), 0.08D);
    }

    @Override
    protected void registerGoals() {
        this.goalSelector.addGoal(1, new FollowPlayerGoal(this));
        this.goalSelector.addGoal(5, new LongPatrolGoal(this));
    }

    @Override
    protected float getStandingEyeHeight(Pose pose, EntityDimensions dimensions) {
        // The entity's collision chassis is compact, but its visible sensor sits high on the tower.
        return TripodScale.EYE_HEIGHT;
    }

    @Override
    public AABB getBoundingBoxForCulling() {
        // The reaching legs extend well beyond the central body hitbox.
        return super.getBoundingBoxForCulling().inflate(TripodScale.CULL_HORIZONTAL, 7.0D,
                TripodScale.CULL_HORIZONTAL);
    }

    @Override
    public void aiStep() {
        super.aiStep();

        if (!this.level().isClientSide && !this.isDeadOrDying()) {
            this.surfaceWalker.tick();
            tickHeatRay();
            if (this.hornCooldown > 0) {
                this.hornCooldown--;
            }
            if (this.hornCooldown <= 0) {
                Player nearby = this.level().getNearestPlayer(this, 96.0D);
                if (nearby != null && nearby.isAlive() && !nearby.isSpectator()
                        && horizontalDistanceToSqr(nearby) > 256.0D) {
                    this.playSound(AlienMod.TRIPOD_HORN.get(), 5.0F,
                            0.64F + this.random.nextFloat() * 0.06F);
                    this.hornCooldown = 20 * (48 + this.random.nextInt(32));
                } else {
                    this.hornCooldown = 20 * 12;
                }
            }
        }
    }

    private double horizontalDistanceToSqr(Player player) {
        double dx = this.getX() - player.getX();
        double dz = this.getZ() - player.getZ();
        return dx * dx + dz * dz;
    }

    void setWalkerDestination(Vec3 destination) {
        this.surfaceWalker.setDestination(destination);
    }

    void clearWalkerDestination() {
        this.surfaceWalker.clearDestination();
    }

    void onFootPlant(Vec3 footContact) {
        if (!this.level().isClientSide) {
            BlockPos pos = BlockPos.containing(footContact.x, footContact.y - 0.02D, footContact.z);
            BlockState support = this.level().getBlockState(pos);
            if (!support.isAir()) {
                // The impact is visible, but the actual support block is preserved.
                this.level().levelEvent(2001, pos, Block.getId(support));
            }

            // A heavy foot clears only small growth around its contact patch. Structural
            // blocks, logs, leaves and the block currently supporting the foot are untouched.
            crushFragileGrowth(pos);
            sendFootfallShockwave(footContact);
            this.playStepSound(pos, support);
            // Deep low-pitched impact under the ordinary block step sells the mass of
            // the 80-block machine without replacing the material-specific surface sound.
            this.playSound(SoundEvents.ANVIL_LAND, 1.55F, 0.46F);
            this.playSound(SoundEvents.GENERIC_EXPLODE, 1.10F, 0.52F);
        }
    }

    private void crushFragileGrowth(BlockPos supportPos) {
        for (int dx = -2; dx <= 2; dx++) {
            for (int dz = -2; dz <= 2; dz++) {
                if (dx * dx + dz * dz > 6) {
                    continue;
                }
                for (int dy = 0; dy <= 2; dy++) {
                    BlockPos candidate = supportPos.offset(dx, dy, dz);
                    if (!this.level().hasChunkAt(candidate)) {
                        continue;
                    }

                    BlockState state = this.level().getBlockState(candidate);
                    if (state.hasBlockEntity()) {
                        continue;
                    }

                    boolean fragileGrowth = state.is(BlockTags.FLOWERS)
                            || state.is(BlockTags.SAPLINGS)
                            || state.is(Blocks.TALL_GRASS)
                            || state.is(Blocks.LARGE_FERN)
                            || state.is(Blocks.FERN)
                            || state.is(Blocks.DEAD_BUSH)
                            || state.is(Blocks.VINE);
                    if (fragileGrowth) {
                        this.level().destroyBlock(candidate, false, this);
                    }
                }
            }
        }
    }

    private void sendFootfallShockwave(Vec3 footContact) {
        Vec3 impactCenter = footContact.add(0.0D, 0.20D, 0.0D);
        // Broadcast a broad ground-hugging dust burst as the giant foot transfers its load.
        if (this.level() instanceof ServerLevel serverLevel) {
            // Wide ground-hugging dust sheet, followed by turbulent dust and fragments
            // from the actual supporting block. It is emitted only after a real foot plant.
            serverLevel.sendParticles(ParticleTypes.CLOUD, impactCenter.x, impactCenter.y + 0.10D,
                    impactCenter.z, 176, 7.0D, 0.18D, 7.0D, 0.078D);
            serverLevel.sendParticles(ParticleTypes.POOF, impactCenter.x, impactCenter.y + 0.14D,
                    impactCenter.z, 72, 3.35D, 0.30D, 3.35D, 0.050D);
            if (!this.level().getBlockState(BlockPos.containing(
                    footContact.x, footContact.y - 0.02D, footContact.z)).isAir()) {
                serverLevel.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK,
                                this.level().getBlockState(BlockPos.containing(
                                        footContact.x, footContact.y - 0.02D, footContact.z))),
                        impactCenter.x, impactCenter.y + 0.08D, impactCenter.z,
                        58, 3.25D, 0.20D, 3.25D, 0.12D);
            }
        }
        final double impactRadius = TripodScale.SHOCKWAVE_RADIUS;
        final double impactHeight = TripodScale.SHOCKWAVE_HEIGHT;
        AABB affectedArea = new AABB(
                impactCenter.x - impactRadius, impactCenter.y - impactHeight, impactCenter.z - impactRadius,
                impactCenter.x + impactRadius, impactCenter.y + impactHeight, impactCenter.z + impactRadius);

        for (LivingEntity nearby : this.level().getEntitiesOfClass(
                LivingEntity.class, affectedArea,
                candidate -> candidate != this && candidate.isAlive() && !candidate.isSpectator())) {
            double dx = nearby.getX() - impactCenter.x;
            double dz = nearby.getZ() - impactCenter.z;
            double distanceSqr = dx * dx + dz * dz;
            if (distanceSqr > impactRadius * impactRadius
                    || Math.abs(nearby.getY() - impactCenter.y) > impactHeight) {
                continue;
            }

            if (distanceSqr < 0.0001D) {
                dx = 1.0D;
                dz = 0.0D;
                distanceSqr = 1.0D;
            }

            double distance = Math.sqrt(distanceSqr);
            // A planted leg is a true physical attack, not just a cosmetic push.
            // The damage falls off toward the edge of the contact shockwave.
            float stompDamage = (float) (58.0D - 28.0D * (distance / impactRadius));
            nearby.hurt(this.damageSources().mobAttack(this), stompDamage);

            double strength = (1.0D - distance / impactRadius) * 2.0D;
            if (nearby.isPushable()) {
                nearby.push(dx / distance * strength, 0.24D * strength, dz / distance * strength);
            }
        }
    }

    /**
     * The sensor charges a long-range thermal lance before firing a sustained beam.
     * Charging and firing state are synchronized so a renderer can animate the weapon,
     * while the authoritative ray, damage and terrain interaction stay on the server.
     */
    private void tickHeatRay() {
        if (this.heatRayCooldown > 0) {
            this.heatRayCooldown--;
        }

        int state = this.entityData.get(DATA_HEAT_RAY_STATE);
        if (state == 1) {
            if (this.heatRayTarget == null || !this.heatRayTarget.isAlive()
                    || this.heatRayTarget.isSpectator()) {
                finishHeatRay();
                this.heatRayCooldown = 20 * 4;
                return;
            }

            // The heat-ray endpoint is aimed from this synchronized target position.
            // Do not rotate the chassis through vanilla LookControl while the weapon charges.
            this.heatRayLockedPoint = this.heatRayTarget.getBoundingBox().getCenter();
            this.heatRayChargeTicks++;
            this.entityData.set(DATA_HEAT_RAY_PROGRESS,
                    Mth.clamp(this.heatRayChargeTicks / (float) HEAT_RAY_CHARGE_TICKS, 0.0F, 1.0F));

            if (this.level() instanceof ServerLevel serverLevel && (this.heatRayChargeTicks & 3) == 0) {
                Vec3 muzzle = getHeatRayOrigin();
                serverLevel.sendParticles(ParticleTypes.ELECTRIC_SPARK,
                        muzzle.x, muzzle.y, muzzle.z, 7, 0.75D, 0.55D, 0.75D, 0.035D);
                serverLevel.sendParticles(ParticleTypes.END_ROD,
                        muzzle.x, muzzle.y, muzzle.z, 3, 0.28D, 0.28D, 0.28D, 0.015D);
            }
            if (this.heatRayChargeTicks == 1 || this.heatRayChargeTicks % 16 == 0) {
                this.playSound(AlienMod.TRIPOD_SERVO.get(), 4.2F, 0.48F);
            }

            if (this.heatRayChargeTicks >= HEAT_RAY_CHARGE_TICKS) {
                this.entityData.set(DATA_HEAT_RAY_STATE, 2);
                this.heatRayFireTicks = 0;
                this.entityData.set(DATA_HEAT_RAY_PROGRESS, 0.0F);
                this.playSound(AlienMod.TRIPOD_HEAT_RAY.get(), 8.0F, 0.52F);
            }
            return;
        }

        if (state == 2) {
            if (this.heatRayTarget != null && this.heatRayTarget.isAlive()
                    && !this.heatRayTarget.isSpectator()) {
                this.heatRayLockedPoint = this.heatRayTarget.getBoundingBox().getCenter();
            }
            if (this.heatRayLockedPoint == null) {
                finishHeatRay();
                return;
            }

            emitHeatRay(this.heatRayLockedPoint, this.heatRayFireTicks % 6 == 0);
            this.heatRayFireTicks++;
            this.entityData.set(DATA_HEAT_RAY_PROGRESS,
                    this.heatRayFireTicks / (float) HEAT_RAY_FIRE_TICKS);
            if (this.heatRayFireTicks >= HEAT_RAY_FIRE_TICKS) {
                finishHeatRay();
            }
            return;
        }

        if (this.heatRayCooldown <= 0) {
            LivingEntity target = findNearestCombatTarget();
            if (target != null) {
                beginHeatRay(target);
            } else {
                // Avoid scanning the full combat volume every single server tick.
                this.heatRayCooldown = 20 * 2;
            }
        }
    }

    private LivingEntity findNearestCombatTarget() {
        AABB searchBounds = this.getBoundingBox().inflate(
                HEAT_RAY_RANGE, HEAT_RAY_RANGE, HEAT_RAY_RANGE);
        double minimumDistanceSqr = TripodScale.HEAT_RAY_MIN_RANGE * TripodScale.HEAT_RAY_MIN_RANGE;
        double maximumDistanceSqr = HEAT_RAY_RANGE * HEAT_RAY_RANGE;
        LivingEntity nearest = null;
        double nearestDistanceSqr = maximumDistanceSqr;

        for (LivingEntity candidate : this.level().getEntitiesOfClass(
                LivingEntity.class, searchBounds,
                entity -> entity != this && !(entity instanceof TripodEntity)
                        && entity.isAlive() && !entity.isSpectator())) {
            double distanceSqr = this.distanceToSqr(candidate);
            // The long-range weapon handles the outer ring; planted feet punish anything
            // that closes inside 22 blocks. Other tripods are ignored so they do not
            // automatically attack one another when several are placed together.
            if (distanceSqr < minimumDistanceSqr || distanceSqr > maximumDistanceSqr) {
                continue;
            }
            if (distanceSqr < nearestDistanceSqr) {
                nearest = candidate;
                nearestDistanceSqr = distanceSqr;
            }
        }
        return nearest;
    }

    private void beginHeatRay(LivingEntity target) {
        this.heatRayTarget = target;
        this.heatRayLockedPoint = target.getBoundingBox().getCenter();
        this.heatRayChargeTicks = 0;
        this.heatRayFireTicks = 0;
        this.heatRayCooldown = 20 * 12;
        this.entityData.set(DATA_HEAT_RAY_STATE, 1);
        this.entityData.set(DATA_HEAT_RAY_PROGRESS, 0.0F);
        this.playSound(AlienMod.TRIPOD_CHARGE.get(), 5.2F, 0.48F);
    }

    private void finishHeatRay() {
        this.entityData.set(DATA_HEAT_RAY_STATE, 0);
        this.entityData.set(DATA_HEAT_RAY_PROGRESS, 0.0F);
        this.heatRayTarget = null;
        this.heatRayLockedPoint = null;
        this.heatRayChargeTicks = 0;
        this.heatRayFireTicks = 0;
    }

    private Vec3 getHeatRayOrigin() {
        // The entity's eye height is aligned with the elevated head/sensor of the 81-block rig.
        return this.getEyePosition().add(0.0D, -0.75D, 0.0D);
    }

    private void emitHeatRay(Vec3 aimPoint, boolean impactPulse) {
        Vec3 origin = getHeatRayOrigin();
        Vec3 toAim = aimPoint.subtract(origin);
        double aimDistance = toAim.length();
        if (aimDistance < 0.01D) {
            return;
        }

        Vec3 direction = toAim.scale(1.0D / aimDistance);
        Vec3 requestedEnd = origin.add(direction.scale(Math.min(aimDistance, HEAT_RAY_RANGE)));
        BlockHitResult blockHit = this.level().clip(new ClipContext(
                origin, requestedEnd, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this));
        boolean struckBlock = blockHit.getType() != HitResult.Type.MISS;
        Vec3 beamEnd = struckBlock ? blockHit.getLocation() : requestedEnd;
        Vec3 beamVector = beamEnd.subtract(origin);
        double beamLength = beamVector.length();
        if (beamLength < 0.01D) {
            return;
        }
        Vec3 beamDirection = beamVector.scale(1.0D / beamLength);

        if (this.level() instanceof ServerLevel serverLevel) {
            // Discrete particles form a visible continuous lance without creating a huge
            // particle cloud around the entire target area.
            for (double distance = 0.0D; distance < beamLength; distance += 3.8D) {
                Vec3 point = origin.add(beamDirection.scale(distance));
                serverLevel.sendParticles(ParticleTypes.FLAME,
                        point.x, point.y, point.z, 1, 0.08D, 0.08D, 0.08D, 0.0D);
            }
            serverLevel.sendParticles(ParticleTypes.END_ROD,
                    beamEnd.x, beamEnd.y, beamEnd.z, 5, 0.38D, 0.38D, 0.38D, 0.02D);
            if (impactPulse) {
                serverLevel.sendParticles(ParticleTypes.EXPLOSION,
                        beamEnd.x, beamEnd.y, beamEnd.z, 3, 0.7D, 0.55D, 0.7D, 0.0D);
                serverLevel.sendParticles(ParticleTypes.SMOKE,
                        beamEnd.x, beamEnd.y, beamEnd.z, 26, 1.15D, 0.85D, 1.15D, 0.045D);
                serverLevel.sendParticles(ParticleTypes.FLAME,
                        beamEnd.x, beamEnd.y, beamEnd.z, 34, 0.85D, 0.65D, 0.85D, 0.025D);
            }
        }

        if (!impactPulse) {
            return;
        }

        AABB beamBounds = new AABB(origin, beamEnd).inflate(HEAT_RAY_RADIUS);
        for (LivingEntity victim : this.level().getEntitiesOfClass(
                LivingEntity.class, beamBounds,
                candidate -> candidate != this && candidate.isAlive() && !candidate.isSpectator())) {
            Vec3 center = victim.getBoundingBox().getCenter();
            double alongBeam = center.subtract(origin).dot(beamDirection);
            if (alongBeam < 0.0D || alongBeam > beamLength) {
                continue;
            }

            Vec3 nearestPoint = origin.add(beamDirection.scale(alongBeam));
            if (center.distanceToSqr(nearestPoint) > HEAT_RAY_RADIUS * HEAT_RAY_RADIUS) {
                continue;
            }

            float damage = victim == this.heatRayTarget ? 24.0F : 16.0F;
            if (victim.hurt(this.damageSources().mobAttack(this), damage)) {
                victim.setSecondsOnFire(6);
                if (victim.isPushable()) {
                    Vec3 knockback = victim.position().subtract(origin);
                    Vec3 horizontal = new Vec3(knockback.x, 0.0D, knockback.z);
                    if (horizontal.lengthSqr() > 0.0001D) {
                        horizontal = horizontal.normalize().scale(0.48D);
                        victim.push(horizontal.x, 0.22D, horizontal.z);
                    }
                }
            }
        }

        // If the ray reaches the aimed entity rather than a wall, its thermal bloom bites
        // into the ground just behind the target. Block entities and unbreakable blocks are
        // never touched; each pulse has a strict destruction cap.
        Vec3 impactCenter = struckBlock ? beamEnd : beamEnd.add(0.0D, -1.0D, 0.0D);
        scorchImpact(impactCenter);
    }

    private void scorchImpact(Vec3 impact) {
        BlockPos center = BlockPos.containing(impact);
        int broken = 0;
        for (int dx = -2; dx <= 2 && broken < 36; dx++) {
            for (int dy = -2; dy <= 2 && broken < 36; dy++) {
                for (int dz = -2; dz <= 2 && broken < 36; dz++) {
                    if (dx * dx + dy * dy + dz * dz > 6) {
                        continue;
                    }
                    BlockPos pos = center.offset(dx, dy, dz);
                    if (!this.level().hasChunkAt(pos)) {
                        continue;
                    }

                    BlockState state = this.level().getBlockState(pos);
                    if (state.isAir() || state.hasBlockEntity() || !isHeatRayBreakable(state)) {
                        continue;
                    }
                    float hardness = state.getDestroySpeed(this.level(), pos);
                    if (hardness < 0.0F || hardness > 3.5F) {
                        continue;
                    }

                    this.level().levelEvent(2001, pos, Block.getId(state));
                    if (this.level().destroyBlock(pos, false, this)) {
                        broken++;
                    }
                }
            }
        }
    }

    private boolean isHeatRayBreakable(BlockState state) {
        return state.is(BlockTags.LOGS)
                || state.is(BlockTags.LEAVES)
                || state.is(BlockTags.PLANKS)
                || state.is(BlockTags.WOOL)
                || state.is(BlockTags.BASE_STONE_OVERWORLD)
                || state.is(Blocks.COBBLESTONE)
                || state.is(Blocks.BRICKS)
                || state.is(Blocks.STONE_BRICKS)
                || state.is(Blocks.GLASS)
                || state.is(Blocks.GLASS_PANE)
                || state.is(Blocks.COBWEB)
                || state.is(Blocks.HAY_BLOCK)
                || state.is(Blocks.SAND)
                || state.is(Blocks.GRAVEL)
                || state.is(Blocks.ICE)
                || state.is(Blocks.PACKED_ICE)
                || state.is(Blocks.SNOW_BLOCK);
    }

    @Override
    protected SoundEvent getAmbientSound() {
        return null;
    }

    @Override
    protected SoundEvent getHurtSound(DamageSource source) {
        return AlienMod.TRIPOD_HIT.get();
    }

    @Override
    protected SoundEvent getDeathSound() {
        return AlienMod.TRIPOD_SHUTDOWN.get();
    }

    @Override
    protected void playStepSound(BlockPos pos, BlockState state) {
        this.playSound(AlienMod.TRIPOD_STEP.get(), 8.2F,
                0.74F + this.random.nextFloat() * 0.045F);
        if ((this.stepCounter++ & 1) == 0) {
            this.playSound(AlienMod.TRIPOD_SERVO.get(), 1.70F,
                    0.72F + this.random.nextFloat() * 0.06F);
        }
    }

    private static final class FollowPlayerGoal extends Goal {
        private final TripodEntity walker;
        private Player target;
        private int repathDelay;

        private FollowPlayerGoal(TripodEntity walker) {
            this.walker = walker;
            this.setFlags(EnumSet.of(Flag.MOVE));
        }

        @Override
        public boolean canUse() {
            Player candidate = this.walker.level().getNearestPlayer(this.walker, PLAYER_SEARCH_RANGE);
            if (candidate == null || !candidate.isAlive() || candidate.isSpectator()
                    || this.walker.horizontalDistanceToSqr(candidate) <= STOP_DISTANCE_SQR) {
                return false;
            }
            this.target = candidate;
            return true;
        }

        @Override
        public boolean canContinueToUse() {
            return this.target != null && this.target.isAlive() && !this.target.isSpectator()
                    && this.walker.horizontalDistanceToSqr(this.target) > STOP_DISTANCE_SQR
                    && this.walker.horizontalDistanceToSqr(this.target)
                    < PLAYER_SEARCH_RANGE * PLAYER_SEARCH_RANGE;
        }

        @Override
        public void start() {
            this.repathDelay = 0;
        }

        @Override
        public void tick() {
            if (this.target == null) {
                return;
            }

            // Chassis yaw belongs exclusively to TripodSurfaceWalker. Vanilla LookControl
            // also rotated Mob.yRot every tick, fighting the foot-anchored steering.
            if (this.repathDelay-- > 0) {
                return;
            }
            this.repathDelay = 6;

            // Approach the player's actual position, not the point behind the direction
            // they happen to be looking. Keep the 14.5-block body stand-off; the reaching
            // leg, rather than the central chassis, enters striking range.
            Vec3 toPlayer = this.target.position().subtract(this.walker.position());
            Vec3 horizontalToPlayer = new Vec3(toPlayer.x, 0.0D, toPlayer.z);
            double distanceSqr = horizontalToPlayer.lengthSqr();
            if (distanceSqr <= STOP_DISTANCE_SQR) {
                this.walker.clearWalkerDestination();
                return;
            }
            if (distanceSqr > 0.0001D) {
                Vec3 approachDirection = horizontalToPlayer.normalize();
                Vec3 destination = this.target.position().subtract(
                        approachDirection.scale(STOP_DISTANCE));
                this.walker.setWalkerDestination(destination);
            }
        }

        @Override
        public void stop() {
            this.target = null;
            this.walker.clearWalkerDestination();
        }
    }

    private static final class LongPatrolGoal extends Goal {
        private final TripodEntity walker;
        private Vec3 destination;
        private int repathDelay;
        private int patrolTicks;

        private LongPatrolGoal(TripodEntity walker) {
            this.walker = walker;
            this.setFlags(EnumSet.of(Flag.MOVE));
        }

        @Override
        public boolean canUse() {
            if (this.walker.level().getNearestPlayer(this.walker, PLAYER_SEARCH_RANGE) != null) {
                return false;
            }
            // Do not jitter around every tick; wait before choosing the next long patrol route.
            if (this.walker.getRandom().nextInt(100) != 0) {
                return false;
            }
            this.destination = DefaultRandomPos.getPos(this.walker, 48, 16);
            return this.destination != null;
        }

        @Override
        public boolean canContinueToUse() {
            return this.destination != null && this.patrolTicks < 900
                    && this.walker.distanceToSqr(this.destination) > 16.0D
                    && this.walker.level().getNearestPlayer(this.walker, PLAYER_SEARCH_RANGE) == null;
        }

        @Override
        public void start() {
            this.repathDelay = 30;
            this.patrolTicks = 0;
            if (this.destination != null) {
                this.walker.setWalkerDestination(this.destination);
            }
        }

        @Override
        public void tick() {
            this.patrolTicks++;
            if (this.repathDelay-- <= 0 && this.destination != null
                    && this.walker.distanceToSqr(this.destination) > 16.0D) {
                this.repathDelay = 45;
                this.walker.setWalkerDestination(this.destination);
            }
        }

        @Override
        public void stop() {
            this.destination = null;
            this.walker.clearWalkerDestination();
        }
    }
}