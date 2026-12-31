package cn.nukkit.entity;

import cn.nukkit.block.Block;
import cn.nukkit.event.entity.EntityDamageEvent;
import cn.nukkit.level.LineOfSight;
import cn.nukkit.level.format.FullChunk;
import cn.nukkit.math.NukkitMath;
import cn.nukkit.math.Vector3;
import cn.nukkit.nbt.tag.CompoundTag;
import cn.nukkit.utils.Utils;
import org.apache.commons.math3.util.FastMath;

public abstract class EntitySwimming extends BaseEntity {

    /** {@link #getSpeed()} 为 1 时每刻前进的距离。 Blocks per tick at a speed of 1. */
    private static final double SWIM_STEP = 0.1;
    private static final double LAND_STEP = 0.03;
    private static final int SWIM_DISTANCE = 10;

    private boolean inWaterCached = true;
    private boolean inBubbleColumnCached = false;
    private float pace = 1;
    private Entity knownTarget;

    public EntitySwimming(FullChunk chunk, CompoundTag nbt) {
        super(chunk, nbt);
    }

    /** 离开水后会窒息。 Suffocates out of water. */
    protected boolean needsWater() {
        return true;
    }

    /** 两次游动之间停留的刻数。 Ticks to rest between two swims. */
    protected int getRestTime() {
        return Utils.rand(0, 30);
    }

    protected void checkTarget() {
        if (this.isKnockback()) {
            return;
        }

        if (TargetFinder.flee(this) || TargetFinder.keeps(this)) {
            return;
        }

        this.followTarget = null;
        if (this.target instanceof Entity) {
            this.target = null;
        }
        if (this.shouldRunTargetCheck() && TargetFinder.acquire(this)) {
            return;
        }

        if (this.target != null) {
            if (this.moveTime > 0 && this.distanceSquared(this.target) > 1) {
                return;
            }
            this.target = null;
            this.stayTime = this.getRestTime();
        }
        if (this.stayTime <= 0) {
            this.pace = MobTraits.of(this).stroll();
            this.moveTime = 100;
            this.target = this.chooseSpot();
        }
    }

    /** 附近能直接游到的水中位置，没有时为 null。 A spot in the water that can be reached in a straight line, or null. */
    protected Vector3 chooseSpot() {
        for (int i = 0; i < 8; i++) {
            Vector3 spot = this.add(Utils.rand(-SWIM_DISTANCE, SWIM_DISTANCE), Utils.rand(-4.0, 4.0), Utils.rand(-SWIM_DISTANCE, SWIM_DISTANCE));
            if (this.canSwimTo(spot)) {
                return new Vector3(spot.x, spot.y, spot.z);
            }
        }
        return null;
    }

    private boolean canSwimTo(Vector3 spot) {
        return this.isWater(spot.x, spot.y, spot.z)
                && this.isWater((spot.x + this.x) / 2, (spot.y + this.y) / 2, (spot.z + this.z) / 2)
                && LineOfSight.isClear(this.level, new Vector3(this.x, this.y + this.getHeight() / 2, this.z), spot);
    }

    @Override
    protected void runAwayFrom(Entity danger, float pace) {
        this.pace = pace;
        if (this.target != null && !(this.target instanceof Entity) && this.moveTime > 0
                && this.target.distanceSquared(danger) > this.distanceSquared(danger)) {
            return;
        }
        double angle = FastMath.atan2(this.z - danger.z, this.x - danger.x);
        for (int i = 0; i < 8; i++) {
            double direction = angle + Utils.rand(-1.0, 1.0);
            Vector3 spot = new Vector3(this.x + FastMath.cos(direction) * 6, this.y + Utils.rand(-3.0, 1.0),
                    this.z + FastMath.sin(direction) * 6);
            if (this.canSwimTo(spot)) {
                this.target = spot;
                this.moveTime = 40;
                return;
            }
        }
    }

    private boolean isWater(double x, double y, double z) {
        int bx = NukkitMath.floorDouble(x), by = NukkitMath.floorDouble(y), bz = NukkitMath.floorDouble(z);
        FullChunk chunk = this.level.getChunkIfLoaded(bx >> 4, bz >> 4);
        return chunk != null && this.level.isYInRange(by) && this.isWaterBlock(chunk, bx & 15, by, bz & 15);
    }

    private boolean isWaterBlock(FullChunk chunk, int x, int y, int z) {
        int id = chunk.getBlockId(x, y, z);
        return this.canSwimIn(id) || id != Block.AIR && this.canSwimIn(chunk.getBlockId(x, y, z, Block.LAYER_WATERLOGGED));
    }

    /** 本刻的游动速度倍率，例如鱿鱼一下一下地游。 Pace within a stroke, a squid for example moves in pulses. */
    protected double getStroke() {
        return 1;
    }

    /**
     * 本刻要游向的位置，null 表示停在原处。
     * <p>
     * Where to swim in this tick, null to stay where it is.
     */
    protected Vector3 getSwimGoal() {
        if (this.followTarget == null || !this.followTarget.canBeFollowed()) {
            return this.stayTime > 0 ? null : this.target;
        }
        double near = (this.getWidth() / 2 + 0.05) * this.nearbyDistanceMultiplier();
        return this.distanceSquared(this.followTarget) <= near * near ? null : this.followTarget;
    }

    private void swim() {
        Vector3 goal = this.getSwimGoal();
        if (goal == null) {
            this.motionX *= 0.8;
            this.motionY *= 0.8;
            this.motionZ *= 0.8;
            return;
        }
        this.glideTo(goal, this.getSpeed() * this.moveMultiplier * (goal instanceof Entity ? 1 : this.pace)
                * this.getStroke() * SWIM_STEP, 0.2);
        // 不会自己跃出水面或冲上岸。 Does not leave the water on its own.
        if (this.motionY > 0 && !this.isWater(this.x, this.y + this.getHeight() + this.motionY, this.z)) {
            this.motionY = 0;
        }
        if (!this.isWater(this.x + this.motionX * 3, this.y + this.getHeight() / 2, this.z + this.motionZ * 3)) {
            this.motionX = 0;
            this.motionZ = 0;
            if (!(goal instanceof Entity)) {
                this.moveTime = 0;
            }
        }
    }

    /** 在陆地上：鱼会扑腾，其他生物慢慢爬行。 On land: fish flop around, others crawl. */
    private void moveOnLand() {
        if (!this.onGround) {
            this.motionY -= this.getGravity();
            return;
        }
        this.motionY = 0;
        if (this.needsWater()) {
            this.motionX *= 0.5;
            this.motionZ *= 0.5;
            if (Utils.rand(1, 10) == 1) {
                this.motionX = Utils.rand(-0.1, 0.1);
                this.motionY = this.getGravity() * 4;
                this.motionZ = Utils.rand(-0.1, 0.1);
                this.yaw += Utils.rand(-60.0, 60.0);
            }
            return;
        }
        if (this.target == null || this.moveTime <= 0) {
            this.moveTime = Utils.rand(60, 120);
            this.target = this.add(Utils.rand(-SWIM_DISTANCE, SWIM_DISTANCE), 0, Utils.rand(-SWIM_DISTANCE, SWIM_DISTANCE));
        }
        double y = this.motionY;
        this.glideTo(this.target, this.getSpeed() * LAND_STEP, 0.3);
        this.motionY = this.isCollidedHorizontally ? this.getGravity() * 5 : y - this.getGravity();
    }

    @Override
    public Vector3 updateMove(int tickDiff) {
        if (!this.isInTickingRange()) {
            return null;
        }

        if (this.isMovement() && !isImmobile()) {
            if (this.isKnockback()) {
                this.move(this.motionX, this.motionY, this.motionZ);
                this.motionY -= this.getGravity() * (this.isInsideOfWater() ? 0.5 : 1);
                this.updateMovement();
                return null;
            }

            boolean inWater = this.isInsideOfWater() || this.isWater(this.x, this.y + this.getHeight() / 2, this.z);
            this.inWaterCached = inWater;
            this.inBubbleColumnCached = this.isInsideBubbleColumn();

            if (this.getServer().getMobAiEnabled()) {
                this.checkTarget();
                if (this.followTarget != this.knownTarget) {
                    this.knownTarget = this.followTarget;
                    this.onTargetChanged(this.followTarget);
                }
                if (inWater) {
                    this.swim();
                } else {
                    this.moveOnLand();
                }
            } else if (!inWater) {
                this.motionY = this.onGround ? 0 : this.motionY - this.getGravity();
            }

            if (this.stayTime > 0) {
                this.stayTime -= tickDiff;
            }
            this.move(this.motionX, this.motionY, this.motionZ);
            if (this.isCollidedHorizontally) {
                this.moveTime -= 10;
            }

            if (this.followTarget != null) {
                this.updateGaze(true);
            } else {
                double speed = Math.sqrt(this.motionX * this.motionX + this.motionZ * this.motionZ);
                this.headYaw = this.yaw;
                this.pitch = inWater && speed > 0.01 ? -FastMath.toDegrees(FastMath.atan2(this.motionY, speed)) : 0;
            }
            this.updateMovement();
            return this.followTarget != null ? this.followTarget : this.target;
        }

        return null;
    }

    @Override
    public boolean entityBaseTick(int tickDiff) {
        boolean result = super.entityBaseTick(tickDiff);
        if (this.inWaterCached && !this.inBubbleColumnCached || !this.needsWater()) {
            this.setAirTicks(300);
        } else {
            int airTicks = getAirTicks() - tickDiff * 6;

            if (airTicks <= -20) {
                airTicks = 0;
                this.attack(new EntityDamageEvent(this, EntityDamageEvent.DamageCause.SUFFOCATION, 2));
            }

            setAirTicks(airTicks);
        }
        return result;
    }
}
