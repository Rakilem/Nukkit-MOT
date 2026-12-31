package cn.nukkit.entity;

import cn.nukkit.block.Block;
import cn.nukkit.entity.mob.EntityMob;
import cn.nukkit.entity.route.FlightNavigation;
import cn.nukkit.entity.route.FlightPath;
import cn.nukkit.level.LineOfSight;
import cn.nukkit.level.format.FullChunk;
import cn.nukkit.math.Vector3;
import cn.nukkit.nbt.tag.CompoundTag;
import cn.nukkit.utils.Utils;
import org.apache.commons.math3.util.FastMath;

public abstract class EntityFlying extends BaseEntity {

    /** {@link #getSpeed()} 为 1 时每刻前进的距离。 Blocks per tick at a speed of 1. */
    protected static final double FLY_STEP = 0.15;
    private static final int FLY_DISTANCE = 10;
    private static final double AGILITY = 0.15;

    private FlightPath detour;
    private int retryFlightAt;
    private Entity knownTarget;

    public EntityFlying(FullChunk chunk, CompoundTag nbt) {
        super(chunk, nbt);
        this.noFallDamage = true;
    }

    /** 两次飞行之间停留的刻数。 Ticks to rest between two flights. */
    protected int getRestTime() {
        return Utils.rand(20, 80);
    }

    /** 休息时降落到地面。 Lands on the ground to rest. */
    protected boolean landsToRest() {
        return false;
    }

    /** 离地面多高，没有上限时为 0。 Highest altitude above the ground, 0 without a limit. */
    protected int getMaxAltitude() {
        return 8;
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
        if (!this.shouldRunTargetCheck() || !TargetFinder.acquire(this)) {
            this.wander();
        }
    }

    @Override
    protected void runAwayFrom(Entity danger, float pace) {
        double angle = FastMath.atan2(this.z - danger.z, this.x - danger.x);
        for (int i = 0; i < 8; i++) {
            double direction = angle + Utils.rand(-1.0, 1.0);
            Vector3 spot = new Vector3(this.x + FastMath.cos(direction) * FLY_DISTANCE, this.y + Utils.rand(0.0, 3.0),
                    this.z + FastMath.sin(direction) * FLY_DISTANCE);
            if (this.canFlyTo(spot)) {
                this.target = spot;
                this.stayTime = 0;
                this.moveTime = 40;
                return;
            }
        }
    }

    /** 该位置是空气，并且能直接飞到。 The spot is air and can be reached in a straight line. */
    private boolean canFlyTo(Vector3 spot) {
        FullChunk chunk = this.level.getChunkIfLoaded(spot.getFloorX() >> 4, spot.getFloorZ() >> 4);
        return chunk != null && this.level.isYInRange(spot.getFloorY())
                && chunk.getBlockId(spot.getFloorX() & 15, spot.getFloorY(), spot.getFloorZ() & 15) == Block.AIR
                && LineOfSight.isClear(this.level, new Vector3(this.x, this.y + this.getHeight() / 2, this.z), spot);
    }

    /** 飞往附近的某处，到达后歇一会儿。 Flies to some spot nearby and rests there for a while. */
    protected void wander() {
        if (this.target != null) {
            if (this.moveTime > 0 && this.distanceSquared(this.target) > 1) {
                return;
            }
            this.target = null;
            this.stayTime = this.landsToRest() && !this.canLandBelow(this.chunk, this) ? 0 : this.getRestTime();
        }
        if (this.stayTime > 0 && this.landsToRest() && !this.onGround && this.age % 5 == 0
                && !this.canLandBelow(this.chunk, this)) {
            this.stayTime = 0; // 飘到了水面上 drifted over water
        }
        if (this.stayTime <= 0) {
            this.target = this.chooseSpot();
            this.moveTime = 120;
        }
    }

    /** 该位置正下方有能停落的方块，而不是水或岩浆。 There is a block to land on below instead of water or lava. */
    private boolean canLandBelow(FullChunk chunk, Vector3 spot) {
        int x = spot.getFloorX() & 15, z = spot.getFloorZ() & 15;
        for (int y = Math.min(spot.getFloorY(), this.level.getMaxBlockY()); y >= this.level.getMinBlockY(); y--) {
            int id = chunk.getBlockId(x, y, z);
            if (id != Block.AIR) {
                return Block.isBlockSolidById(id);
            }
        }
        return false;
    }

    /** 能直接飞到的位置，没有时为 null。 A spot that can be reached in a straight line, or null. */
    protected Vector3 chooseSpot() {
        Vector3 fallback = null;
        for (int i = 0; i < 8; i++) {
            Vector3 spot = new Vector3(this.x + Utils.rand(-FLY_DISTANCE, FLY_DISTANCE), this.y + Utils.rand(-4.0, 4.0),
                    this.z + Utils.rand(-FLY_DISTANCE, FLY_DISTANCE));
            FullChunk chunk = this.level.getChunkIfLoaded(spot.getFloorX() >> 4, spot.getFloorZ() >> 4);
            if (chunk == null || !this.level.isYInRange(spot.getFloorY())) {
                continue;
            }
            int altitude = this.getMaxAltitude();
            int above = this.altitudeAt(chunk, spot, altitude + 8);
            if (above <= 1) {
                spot.y++; // 不贴着地面或水面飞，否则惯性会让它碰到水。 Inertia would carry it into the water below.
            } else if (altitude > 0 && above > altitude) {
                spot.y -= above - altitude;
            }
            if (!this.canFlyTo(spot)) {
                continue;
            }
            if (!this.landsToRest() || this.canLandBelow(chunk, spot)) {
                return spot;
            }
            fallback = spot;
        }
        return fallback;
    }

    private int altitudeAt(FullChunk chunk, Vector3 spot, int limit) {
        int x = spot.getFloorX() & 15, y = spot.getFloorY(), z = spot.getFloorZ() & 15;
        for (int height = 0; height < limit; height++) {
            if (y - height <= this.level.getMinBlockY() || chunk.getBlockId(x, y - height, z) != Block.AIR) {
                return height;
            }
        }
        return limit;
    }

    /**
     * 本刻要飞向的位置，null 表示停在原处。
     * <p>
     * Where to fly in this tick, null to stay where it is.
     */
    protected Vector3 getFlightGoal() {
        if (this.followTarget == null || !this.followTarget.canBeFollowed()) {
            return this.stayTime > 0 ? null : this.target;
        }
        double stop = (this.getWidth() / 2 + 0.05) * (this.target == this.followTarget ? this.nearbyDistanceMultiplier() : 1);
        if (this.distanceSquared(this.followTarget) <= stop * stop) {
            return null;
        }
        return this.levelWith(this.followTarget);
    }

    /** 让身体中心与对方对齐的位置。 The position that brings the centres of both bodies to one height. */
    protected Vector3 levelWith(Entity other) {
        return new Vector3(other.x, other.y + (other.getHeight() - this.getHeight()) / 2, other.z);
    }

    /** 本刻的速度倍率。 Pace of this tick. */
    protected double getPace() {
        return 1;
    }

    private Vector3 steer() {
        this.checkTarget();
        if (this.followTarget != this.knownTarget) {
            this.knownTarget = this.followTarget;
            this.onTargetChanged(this.followTarget);
        }
        this.fly(this.getFlightGoal());
        return this.followTarget != null ? this.followTarget : this.target;
    }

    /** 飞向目标位置，为 null 时停下或降落。 Flies to the goal. Without one it comes to a stop or lands. */
    protected void fly(Vector3 goal) {
        if (goal == null) {
            this.detour = null;
            this.motionX *= 0.8;
            this.motionZ *= 0.8;
            this.motionY = this.followTarget == null && this.landsToRest() && !this.onGround
                    ? Math.max(-0.1, this.motionY - 0.02) : this.motionY * 0.8;
        } else if (!this.followDetour(goal)) {
            this.glideTo(goal, this.getSpeed() * this.moveMultiplier * this.getPace() * FLY_STEP, AGILITY);
        }
    }

    private boolean followDetour(Vector3 goal) {
        if (detour != null && (detour.arrived(this) || detour.target().distanceSquared(goal) > 4)) {
            detour = null;
        }
        if (detour == null) {
            if (!isCollidedHorizontally || age < retryFlightAt || !FlightPath.fitsCell(this)) {
                return false;
            }
            FlightNavigation.Result result = level.getFlightNavigation().findRoute(this,
                    new FlightNavigation.Point(goal.asBlockVector3()));
            if (result.deferred()) {
                return false;
            }
            detour = result.flight();
            retryFlightAt = age + (detour == null ? 40 : 10);
            if (detour == null) {
                return false;
            }
        }
        Vector3 next = detour.waypoint(this);
        if (next == null) {
            detour = null;
            return false;
        }
        double dx = next.x - x, dy = next.y - y, dz = next.z - z;
        double speed = Math.min(1, getSpeed() * FLY_STEP / Math.max(0.001, distance(next)));
        motionX = dx * speed;
        motionY = dy * speed;
        motionZ = dz * speed;
        if (dx != 0 || dz != 0) {
            turnTowards(FastMath.toDegrees(-FastMath.atan2(dx, dz)));
        }
        return true;
    }

    @Override
    public Vector3 updateMove(int tickDiff) {
        if (!this.isInTickingRange()) {
            return null;
        }

        if (this.isMovement() && !isImmobile()) {
            if (this.isKnockback()) {
                this.move(this.motionX, this.motionY, this.motionZ);
                this.updateMovement();
                return null;
            }

            Vector3 goal = this.getServer().getMobAiEnabled() ? steer() : this.target;
            // 落地之后才开始休息。 The rest starts after the landing.
            if (this.stayTime > 0 && (this.onGround || this.followTarget != null || !this.landsToRest())) {
                this.stayTime -= tickDiff;
            }
            this.move(this.motionX, this.motionY, this.motionZ);
            if (this.isCollided && detour == null) {
                this.moveTime -= 10;
            }
            this.updateGaze(this.motionX * this.motionX + this.motionZ * this.motionZ > 1.0E-4);
            if (this instanceof EntityMob && this.followTarget != null) {
                this.turnTowards(this.headYaw);
            }
            this.updateMovement();
            return goal;
        }
        return null;
    }
}
