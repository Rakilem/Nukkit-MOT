package cn.nukkit.entity;

import cn.nukkit.Player;
import cn.nukkit.block.Block;
import cn.nukkit.block.BlockID;
import cn.nukkit.block.BlockWater;
import cn.nukkit.entity.mob.EntityDrowned;
import cn.nukkit.entity.mob.EntityMob;
import cn.nukkit.entity.passive.EntityAnimal;
import cn.nukkit.entity.passive.EntityLlama;
import cn.nukkit.entity.passive.EntityPig;
import cn.nukkit.entity.route.RouteFinder;
import cn.nukkit.entity.route.RouteFinderSearchTask;
import cn.nukkit.entity.route.RouteFinderThreadPool;
import cn.nukkit.entity.route.WalkerRouteFinder;
import cn.nukkit.entity.route.WalkingProfile;
import cn.nukkit.level.Level;
import cn.nukkit.level.format.FullChunk;
import cn.nukkit.math.AxisAlignedBB;
import cn.nukkit.math.NukkitMath;
import cn.nukkit.math.Vector3;
import cn.nukkit.nbt.tag.CompoundTag;
import cn.nukkit.utils.CollisionHelper;
import cn.nukkit.utils.Utils;
import lombok.Getter;
import lombok.Setter;
import org.apache.commons.math3.util.FastMath;

public abstract class EntityWalking extends BaseEntity {
    /** {@link #getSpeed()} 为 1 时每刻前进的距离。 Blocks per tick at a speed of 1. */
    private static final double GROUND_STEP = 0.0882;
    private static final double WATER_STEP = 0.05;
    private static final double FLOW_MULTIPLIER = 0.1;
    /** 骑手的输入按以前走走停停的平均速度换算。 Keeps the average pace that riders are used to. */
    private static final double RIDDEN_STEP = 0.79;
    /** 漂浮时脚底没入水中的深度。 Depth of the feet below the surface while floating. */
    private static final double FLOAT_DEPTH = 0.4;
    /** 跳跃高度：15 倍重力，约 1.2 格。 Jump height: 15 times the gravity, about 1.2 blocks. */
    private static final double JUMP_GRAVITY = 5;
    private static final double JUMP_HEIGHT = 1.2;
    private static final double CLIMBING_SPEED = 0.2;
    private static final double LEAP_SPEED = 0.4;
    private static final int WANDER_DISTANCE = 10;
    private static final int ESCAPE_DISTANCE = 10;
    private static final double PARENT_DISTANCE_SQUARED = 9;

    /** 当前意图的步速倍率。 Pace of what the mob is up to. */
    private float pace = 1;
    private Entity knownTarget;
    /** 正扑向目标，落地前保持水平速度。 Leaping at the target, keeps the momentum until it lands. */
    private boolean leaping;

    @Getter
    @Setter
    protected RouteFinder route;

    public EntityWalking(FullChunk chunk, CompoundTag nbt) {
        super(chunk, nbt);
        this.route = new WalkerRouteFinder(this);
    }

    /** 供寻路使用的身体数据。 The body as seen by the route search. */
    public WalkingProfile getWalkingProfile() {
        MobTraits traits = MobTraits.of(this);
        double scale = this.getScale();
        return new WalkingProfile(this.getWidth() * scale, this.getHeight() * scale, traits.floats(),
                traits.avoidsWater(), this.fireProof, this.canSwimIn(BlockID.STILL_LAVA));
    }

    @Override
    protected double getStepHeight() {
        return MobTraits.of(this).stepHeight();
    }

    @Override
    protected boolean isFleeing() {
        return this.isPanicking() || super.isFleeing();
    }

    /** 正在惊慌逃跑。 Whether the mob runs around in panic. */
    protected boolean isPanicking() {
        return false;
    }

    protected void checkTarget() {
        if (this.isKnockback()) {
            return;
        }

        boolean search = this.shouldRunTargetCheck();
        if (this.isPanicking()) {
            this.followTarget = null;
            this.runAwayFrom(this.getLastAttacker(), MobTraits.of(this).panic());
            return;
        }
        if (TargetFinder.flee(this) || this.keepsFollowing()) {
            return;
        }

        this.followTarget = null;
        if (this.target instanceof Entity) {
            this.target = null;
        }

        if (this.hasPlayerPassenger() && !(this instanceof EntityLlama) && !(this instanceof EntityPig)) {
            return;
        }

        if (search) {
            TargetFinder.acquire(this);
        }

        if (!this.canSetTemporalTarget()) {
            return;
        }

        if (search && this.followParent()) {
            return;
        }
        this.wander();
    }

    private boolean hasPlayerPassenger() {
        for (int i = 0; i < this.passengers.size(); i++) {
            if (this.passengers.get(i) instanceof Player) {
                return true;
            }
        }
        return false;
    }

    private boolean keepsFollowing() {
        if (!(this.followTarget instanceof EntityCreature creature) || creature.closed || !creature.isAlive()
                || !creature.canBeFollowed() || this.target == null && !(this.route instanceof WalkerRouteFinder)) {
            return false;
        }
        return this.targetOption(creature, this.followDistance(creature)) && this.remembers(creature);
    }

    @Override
    protected void runAwayFrom(Entity danger, float pace) {
        this.pace = pace;
        this.stayTime = 0;
        if (this.target != null && !(this.target instanceof Entity) && this.moveTime > 0 && (danger == null
                || this.target.distanceSquared(danger) > this.distanceSquared(danger))) {
            return;
        }
        double angle = danger == null ? Utils.rand(-Math.PI, Math.PI)
                : FastMath.atan2(this.z - danger.z, this.x - danger.x) + Utils.rand(-0.8, 0.8);
        double distance = Utils.rand(ESCAPE_DISTANCE * 0.6, ESCAPE_DISTANCE);
        this.target = new Vector3(this.x + FastMath.cos(angle) * distance, this.y, this.z + FastMath.sin(angle) * distance);
        this.moveTime = 60;
    }

    /** 幼崽跟着最近的成年同类。 A baby stays close to the nearest adult of its kind. */
    private boolean followParent() {
        if (!this.isBaby() || !(this instanceof EntityAnimal)) {
            return false;
        }
        Entity parent = null;
        double nearest = Double.POSITIVE_INFINITY;
        for (Entity entity : this.level.getNearbyEntities(this.boundingBox.grow(8, 4, 8), this, false)) {
            if (entity.getNetworkId() == this.getNetworkId() && entity instanceof BaseEntity adult && !adult.isBaby()
                    && adult.isAlive() && this.distanceSquared(adult) < nearest) {
                parent = adult;
                nearest = this.distanceSquared(adult);
            }
        }
        if (parent == null || nearest <= PARENT_DISTANCE_SQUARED) {
            return false;
        }
        if (!(this.target != null && this.target.distanceSquared(parent) < PARENT_DISTANCE_SQUARED && this.moveTime > 0)) {
            this.target = new Vector3(parent.x, parent.y, parent.z);
            this.moveTime = 100;
        }
        this.stayTime = 0;
        this.pace = MobTraits.of(this).parent();
        return true;
    }

    private void wander() {
        if (this.getSpeed() <= 0) {
            return;
        }
        if (this.target != null ? this.moveTime > 0 : this.stayTime > 0
                && !this.canSwimIn(this.blockIdAt(NukkitMath.floorDouble(this.y)))) {
            return;
        }
        if (this.target != null) {
            this.rest();
            return;
        }
        this.pace = MobTraits.of(this).stroll();
        this.moveTime = Utils.rand(200, 300);
        this.target = new Vector3(this.x + Utils.rand(-WANDER_DISTANCE, WANDER_DISTANCE), this.y,
                this.z + Utils.rand(-WANDER_DISTANCE, WANDER_DISTANCE));
    }

    /** 到达后歇一会儿。 Stands around for a while after a stroll. */
    private void rest() {
        this.target = null;
        this.moveTime = 0;
        this.stayTime = this.getRestTime();
    }

    /** 两次闲逛之间休息的刻数。 Ticks to rest between two strolls. */
    protected int getRestTime() {
        return Utils.rand(40, 200);
    }

    private boolean isFollowing() {
        return this.followTarget != null && !this.followTarget.closed && this.followTarget.isAlive()
                && this.followTarget.canBeFollowed();
    }

    /** 与目标保持的距离。 Distance to keep from the target. */
    protected double stoppingDistance(Entity goal) {
        double touching = this.getWidth() / 2 + 0.3;
        if (goal instanceof Player && this instanceof EntityAnimal) {
            return touching + 1.2;
        }
        int multiplier = this.nearbyDistanceMultiplier();
        // 远程生物看不到目标时会继续靠近。 Ranged mobs keep approaching while the target is out of sight.
        return multiplier <= 1 || !this.isInSight() ? touching : touching * multiplier;
    }

    /** 决定本刻的水平移动。 Sets the horizontal motion of this tick. */
    private void steer(int blockId, Block block, boolean inWater) {
        if (isLookupForTarget()) {
            checkTarget();
        }
        boolean following = isFollowing();
        Vector3 goal = following ? followTarget : target;
        if (goal == null || getSpeed() <= 0) {
            if (!hasPlayerPassenger()) {
                stop(inWater);
            }
            return;
        }
        boolean near = goal instanceof EntityLiving && distance((Entity) goal) <= stoppingDistance((Entity) goal);
        Vector3 point = goal;
        if (route != null && route.getClass() == WalkerRouteFinder.class) {
            point = nextPoint((WalkerRouteFinder) route, near ? null : goal, inWater);
        }
        if (point == null || near || stayTime > 0 && !inWater || riding != null) {
            stop(inWater);
            return;
        }
        double dx = point.x - x, dz = point.z - z;
        double distance = Math.sqrt(dx * dx + dz * dz);
        if (distance <= (goal instanceof Entity ? 0.05 : getWidth() / 2 + 0.1) && point == goal) {
            stop(inWater);
            return;
        }
        if (blockId == BlockID.WATER) {
            BlockWater water = (BlockWater) (block != null ? block : level.getBlock(chunk, getFloorX(), getFloorY(), getFloorZ(), false));
            Vector3 flow = water.getFlowVector();
            motionX = flow.getX() * FLOW_MULTIPLIER;
            motionZ = flow.getZ() * FLOW_MULTIPLIER;
            return;
        }
        double speed = getSpeed() * moveMultiplier * (following ? followPace() : pace)
                * (inWater ? WATER_STEP : GROUND_STEP);
        if (noRotateTicks <= 0 && !hasPlayerPassenger()) {
            double yaw = FastMath.toDegrees(-FastMath.atan2(dx, dz));
            turnTowards(yaw);
            // 先转身再走，不会倒着或横着滑行。 Turn first instead of sliding sideways or backwards.
            speed *= Math.max(0, FastMath.cos(FastMath.toRadians(yaw - this.yaw)));
        }
        speed = Math.min(speed, distance);
        motionX = speed * dx / Math.max(distance, 0.001);
        motionZ = speed * dz / Math.max(distance, 0.001);
    }

    private Vector3 nextPoint(WalkerRouteFinder walker, Vector3 goal, boolean inWater) {
        if (goal == null || goal instanceof Entity) {
            Vector3 waypoint = walker.waypoint(goal);
            // 水中或会爬墙时，没有路线也直接前进。 Swimmers and climbers go straight ahead without a route.
            return waypoint == null && (inWater || MobTraits.of(this).climbs()) ? goal : waypoint;
        }
        Vector3 waypoint = walker.roam(goal);
        if (walker.hasEnded()) {
            this.moveTime = 0;
        }
        return waypoint;
    }

    private float followPace() {
        MobTraits traits = MobTraits.of(this);
        if (this instanceof EntityMob) {
            return traits.chase();
        }
        return this.isInLove() ? 1 : traits.tempt();
    }

    private void stop(boolean inWater) {
        if (!inWater) {
            motionX = 0;
            motionZ = 0;
        } else {
            motionX *= 0.8;
            motionZ *= 0.8;
        }
    }

    /**
     * 在水中上浮，或跳上挡路的方块。
     * <p>
     * Floats in water, or jumps onto the block in the way.
     *
     * @return 本刻的竖直速度已经确定 whether the vertical motion of this tick is settled
     */
    protected boolean checkJump(double dx, double dz) {
        int feet = NukkitMath.floorDouble(this.y);
        if (MobTraits.of(this).floats() && this.canSwimIn(this.blockIdAt(feet))) {
            boolean deep = this.canSwimIn(this.blockIdAt(feet + 1));
            double depth = deep ? 1 : feet + 0.89 - this.y;
            this.motionY = Math.max(-0.05, Math.min(0.12, (depth - FLOAT_DEPTH) * 0.3));
            if (this.isCollidedHorizontally && (dx != 0 || dz != 0) && !deep) {
                this.motionY = this.getGravity() * JUMP_GRAVITY; // 爬上岸 climb out
            }
            return true;
        }
        if (this instanceof EntityDrowned && this.isFollowing() && this.canSwimIn(this.blockIdAt(feet))) {
            this.motionY = this.getSpeed() * WATER_STEP * Math.max(-1, Math.min(1, this.followTarget.y - this.y));
            return true;
        }
        if (this.stayTime > 0 || !this.isCollidedHorizontally || dx == 0 && dz == 0) {
            return false;
        }
        if (this.onGround && this.canJumpForward(dx, dz)) {
            this.motionY = this.getGravity() * JUMP_GRAVITY;
            return true;
        }
        if (MobTraits.of(this).climbs()) {
            this.motionY = CLIMBING_SPEED;
            return true;
        }
        return false;
    }

    /** 水平移动的倍率。 Multiplier of the horizontal motion. */
    protected double getStride(boolean jumping) {
        return this.followTarget == null && this.target == null && this.hasPlayerPassenger() ? RIDDEN_STEP : 1;
    }

    /**
     * 扑向目标。
     * <p>
     * Leaps at the target.
     */
    protected void leapAt(Entity prey) {
        double dx = prey.x - this.x, dz = prey.z - this.z;
        double distance = Math.sqrt(dx * dx + dz * dz);
        if (distance < 0.1) {
            return;
        }
        this.leaping = true;
        this.onGround = false;
        this.motionX = dx / distance * LEAP_SPEED;
        this.motionY = LEAP_SPEED;
        this.motionZ = dz / distance * LEAP_SPEED;
    }

    /** 距离合适时偶尔扑过去。 Leaps now and then from the right distance. */
    protected void leapNow(Entity prey) {
        double distance = this.distanceSquared(prey);
        if (this.onGround && distance >= 4 && distance <= 16 && Utils.rand(1, 5) == 1) {
            this.leapAt(prey);
        }
    }

    private int blockIdAt(int y) {
        return this.level.getBlockIdAt(this.chunk, NukkitMath.floorDouble(this.x), y, NukkitMath.floorDouble(this.z));
    }

    /** 前方的障碍跳得上去，且上面有足够的空间。 The obstacle ahead is low enough and there is room above it. */
    private boolean canJumpForward(double dx, double dz) {
        double reach = 0.2 / Math.sqrt(dx * dx + dz * dz);
        AxisAlignedBB ahead = this.boundingBox.getOffsetBoundingBox(dx * reach, 0, dz * reach);
        double top = this.y;
        for (AxisAlignedBB box : CollisionHelper.getCollisionCubes(this.level, this, ahead, false)) {
            top = Math.max(top, box.getMaxY());
        }
        double rise = top - this.y;
        if (rise <= 0 || rise > JUMP_HEIGHT) {
            return false;
        }
        AxisAlignedBB above = this.boundingBox.addCoord(dx * reach, 0, dz * reach);
        above.offset(0, rise + 0.001, 0);
        return !CollisionHelper.hasCollisionBlocks(this.level, this, above, true);
    }

    private void moveKnockback() {
        if (riding != null) {
            return;
        }
        move(motionX, motionY, motionZ);
        motionY -= this instanceof EntityDrowned && isInsideOfWater() ? getGravity() * 0.3 : getGravity();
        updateMovement();
    }

    @Override
    public Vector3 updateMove(int tickDiff) {
        if (!this.isInTickingRange() || isImmobile()) {
            return null;
        }

        if (this.isKnockback()) {
            moveKnockback();
            return this.followTarget != null ? this.followTarget : this.target;
        }

        Level level = this.level;
        int fx = this.getFloorX();
        int fy = this.getFloorY();
        int fz = this.getFloorZ();
        int levelBlockId = this.getBuiltinBlockIdAt(fx, fy, fz, 0);
        Block levelBlock = null;
        if (levelBlockId < 0) {
            levelBlock = this.getLevelBlock();
            levelBlockId = levelBlock.getId();
        }
        boolean inWater = levelBlockId == BlockID.WATER || levelBlockId == BlockID.STILL_WATER;

        if (this.leaping && (this.onGround || inWater)) {
            this.leaping = false;
        }
        if (this.getServer().getMobAiEnabled() && !this.leaping) {
            this.steer(levelBlockId, levelBlock, inWater);
            if (this.followTarget != this.knownTarget) {
                this.knownTarget = this.followTarget;
                this.onTargetChanged(this.followTarget);
            }
        }

        if (this.stayTime > 0) {
            this.stayTime -= tickDiff;
        }
        boolean moves = this.motionX != 0 || this.motionZ != 0;

        if (!moves && this.onGround && !this.hasGround(fx, fy - 1, fz)) {
            this.onGround = false;
        }
        boolean settled = this.leaping || this.checkJump(this.motionX, this.motionZ);
        if (!settled && this.onGround) {
            // 走动时贴着地面，站着不动时无需检测碰撞。
            // Press against the ground while walking, a standing mob needs no collision checks.
            this.motionY = moves ? -this.getGravity() : 0;
        }
        double stride = this.leaping ? 1 : this.getStride(settled);
        this.move(this.motionX * stride, this.motionY, this.motionZ * stride);
        if (this.leaping) {
            this.motionX *= 0.91;
            this.motionZ *= 0.91;
        }
        if (moves && this.isCollidedHorizontally && !settled) {
            this.moveTime -= 10;
        }
        if (!this.onGround && !(settled && inWater)) {
            this.fall(inWater);
        }
        this.updateGaze(moves);
        this.updateMovement();

        if (this.route != null && this.route.getClass() != WalkerRouteFinder.class && !this.route.isSearching()) {
            if (this.route.hasArrivedNode(this)) {
                this.target = this.route.next();
            }
            if (this.age % 10 == 0) {
                RouteFinderThreadPool.executeRouteFinderThread(new RouteFinderSearchTask(this.route));
            }
        }
        return this.followTarget != null ? this.followTarget : this.target;
    }

    private boolean hasGround(int x, int y, int z) {
        int id = this.getBuiltinBlockIdAt(x, y, z, 0);
        if (id < 0) {
            id = this.level.getBlock(this.chunk, x, y, z, false).getId();
        }
        return Block.passableState(id) != 1;
    }

    private void fall(boolean inWater) {
        if (inWater) {
            // 不会漂浮的生物慢慢沉到水底。 Mobs that cannot float slowly sink to the bottom.
            this.motionY = Math.max(this.motionY - this.getGravity() * 0.25, -this.getGravity());
        } else {
            this.motionY -= this.getGravity();
        }
    }
}
