package cn.nukkit.entity;

import cn.nukkit.Player;
import cn.nukkit.Server;
import cn.nukkit.block.Block;
import cn.nukkit.block.BlockID;
import cn.nukkit.entity.data.LongEntityData;
import cn.nukkit.entity.mob.EntityFlyingMob;
import cn.nukkit.entity.mob.EntityMob;
import cn.nukkit.entity.mob.EntityRavager;
import cn.nukkit.entity.mob.EntityWolf;
import cn.nukkit.entity.passive.EntityAnimal;
import cn.nukkit.entity.passive.EntityCow;
import cn.nukkit.entity.projectile.EntityArrow;
import cn.nukkit.entity.projectile.EntityProjectile;
import cn.nukkit.event.entity.EntityDamageByEntityEvent;
import cn.nukkit.event.entity.EntityDamageEvent;
import cn.nukkit.event.entity.EntityShootBowEvent;
import cn.nukkit.event.entity.ProjectileLaunchEvent;
import cn.nukkit.inventory.PlayerInventory;
import cn.nukkit.item.Item;
import cn.nukkit.item.ItemID;
import cn.nukkit.level.Level;
import cn.nukkit.level.LineOfSight;
import cn.nukkit.level.Location;
import cn.nukkit.level.PlayerRangeMap;
import cn.nukkit.level.format.FullChunk;
import cn.nukkit.level.particle.HeartParticle;
import cn.nukkit.math.AxisAlignedBB;
import cn.nukkit.math.SimpleAxisAlignedBB;
import cn.nukkit.math.Vector3;
import cn.nukkit.nbt.tag.CompoundTag;
import cn.nukkit.network.protocol.EntityEventPacket;
import cn.nukkit.utils.CollisionHelper;
import cn.nukkit.utils.Utils;
import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import lombok.Getter;
import lombok.Setter;
import org.apache.commons.math3.util.FastMath;

import java.util.Arrays;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Consumer;

/**
 * The base class of all entities that have an AI
 */
public abstract class BaseEntity extends EntityCreature implements EntityAgeable {

    private static final Int2ObjectMap<Float> ARMOR_POINTS = new Int2ObjectOpenHashMap<>() {
        {
            put(Item.LEATHER_CAP, Float.valueOf(1));
            put(Item.LEATHER_TUNIC, Float.valueOf(3));
            put(Item.LEATHER_PANTS, Float.valueOf(2));
            put(Item.LEATHER_BOOTS, Float.valueOf(1));
            put(Item.CHAIN_HELMET, Float.valueOf(2));
            put(Item.CHAIN_CHESTPLATE, Float.valueOf(5));
            put(Item.CHAIN_LEGGINGS, Float.valueOf(4));
            put(Item.CHAIN_BOOTS, Float.valueOf(1));
            put(Item.GOLD_HELMET, Float.valueOf(2));
            put(Item.GOLD_CHESTPLATE, Float.valueOf(5));
            put(Item.GOLD_LEGGINGS, Float.valueOf(3));
            put(Item.GOLD_BOOTS, Float.valueOf(1));
            put(Item.IRON_HELMET, Float.valueOf(2));
            put(Item.IRON_CHESTPLATE, Float.valueOf(6));
            put(Item.IRON_LEGGINGS, Float.valueOf(5));
            put(Item.IRON_BOOTS, Float.valueOf(2));
            put(Item.DIAMOND_HELMET, Float.valueOf(3));
            put(Item.DIAMOND_CHESTPLATE, Float.valueOf(8));
            put(Item.DIAMOND_LEGGINGS, Float.valueOf(6));
            put(Item.DIAMOND_BOOTS, Float.valueOf(3));
            put(Item.NETHERITE_HELMET, Float.valueOf(3));
            put(Item.NETHERITE_CHESTPLATE, Float.valueOf(8));
            put(Item.NETHERITE_LEGGINGS, Float.valueOf(6));
            put(Item.NETHERITE_BOOTS, Float.valueOf(3));
            put(Item.TURTLE_SHELL, Float.valueOf(2));
        }
    };

    /**
     * Empty inventory
     * Used to fix the problem of getting the player's hand-held item null pointer
     */
    protected static PlayerInventory EMPTY_INVENTORY;

    public int stayTime = 0;
    protected int moveTime = 0;
    protected int noRotateTicks;

    protected float moveMultiplier = 1.0f;

    protected Vector3 target = null;
    protected Entity followTarget = null;
    protected boolean lookupForTarget = true;
    protected int attackDelay = 0;
    private long leadHolder = -1L;
    protected Player lastInteract;
    private short inLoveTicks = 0;
    private short inLoveCooldown = 0;

    private boolean baby;
    private boolean friendly = false;
    private int lastDamageTick;
    /** 每隔多少刻检查一次视线。 Ticks between two checks of the line of sight. */
    private static final int SIGHT_INTERVAL = 10;
    /** {@link TargetFinder} 反复使用的搜索范围。 Reused by every scan of {@link TargetFinder}. */
    SimpleAxisAlignedBB targetSearchBox;
    private int lastSeen;
    private int nextSightCheck;
    private boolean inSight;
    /** 躲避天敌到这一刻为止，见 {@link TargetFinder#flee}。 Runs away from an enemy until this age, see TargetFinder.flee. */
    int fleeingUntil;
    /** 闲着时看向的玩家，或随意的方向。 A player or some direction to look at while idle. */
    private Player lookPlayer;
    private double lookYaw;
    private int lookTicks;
    @Setter
    @Getter
    private boolean persistent;

    public Item[] armor;

    public BaseEntity(FullChunk chunk, CompoundTag nbt) {
        super(chunk, nbt);

        if (EMPTY_INVENTORY == null) {
            EMPTY_INVENTORY = new PlayerInventory(null);
        }

        this.setHealth(this.getMaxHealth());
        this.setAirTicks(400);
    }

    public abstract Vector3 updateMove(int tickDiff);

    @Override
    public boolean canFreeze() {
        return super.canFreeze() && !hasFreezeImmuneArmor(this.armor);
    }

    /** A sleeping mob catches up once per this many ticks. */
    static final int ACTIVATION_INTERVAL = 20;
    /** Recently hurt mobs stay awake so knock-back, hurt windows and panic keep the per-tick cadence. */
    static final int ACTIVATION_DAMAGE_GRACE_TICKS = 100;
    /**
     * Only this core's own mob classes may sleep: a plugin subclass can hang arbitrary per-tick logic on
     * {@link #onUpdate(int)}. Snow golems, creakings and elder guardians keep tick-phase timers that a
     * once-per-second catch-up would either always or never hit.
     */
    private static final ClassValue<Boolean> ACTIVATION_CLASS = new ClassValue<>() {
        @Override
        protected Boolean computeValue(Class<?> type) {
            return type.getName().startsWith("cn.nukkit.entity.")
                    && !EntityBoss.class.isAssignableFrom(type)
                    && !cn.nukkit.entity.mob.EntitySnowGolem.class.isAssignableFrom(type)
                    && !cn.nukkit.entity.mob.EntityCreaking.class.isAssignableFrom(type)
                    && !cn.nukkit.entity.mob.EntityElderGuardian.class.isAssignableFrom(type);
        }
    };

    private boolean activationAsleep;
    /** tickDiff of the base tick in progress; lets the despawn cadence survive a caught-up tick. */
    protected int lastBaseTickDiff = 1;

    /**
     * Entity activation: a mob that is farther than {@code entity-settings.activation-blocks} from every player
     * of its level is updated only on its own phase tick, once per {@link #ACTIVATION_INTERVAL} ticks, with the
     * elapsed ticks as {@code tickDiff}. Mobs already stop walking past that range, so a sleeping mob only defers
     * its environment checks (block collisions, suffocation, air). Anything that makes the per-tick cadence
     * matter wakes the mob at once: fire, effects, recent damage, riders, leash, love, a name tag or an owner.
     * The range is re-evaluated on every phase tick, so an approaching player wakes a mob within one second.
     */
    @Override
    public boolean isActivationThrottled(int currentTick) {
        double range = this.server.entityActivationRangeSquared;
        if (range <= 0 || !this.canSleepOutOfRange()) {
            this.activationAsleep = false;
            return false;
        }
        if (Math.floorMod(currentTick + (int) (this.id % ACTIVATION_INTERVAL), ACTIVATION_INTERVAL) == 0) {
            this.activationAsleep = !this.isInTickingRange(range);
            return false;
        }
        return this.activationAsleep;
    }

    /** Whether this mob is currently sleeping out of the activation range. */
    public boolean isActivationAsleep() {
        return this.activationAsleep;
    }

    protected boolean canSleepOutOfRange() {
        return ACTIVATION_CLASS.get(this.getClass())
                && !this.closed && this.isAlive()
                && this.riding == null && this.passengers.isEmpty()
                && this.fireTicks <= 0 && this.effects.isEmpty()
                && this.noDamageTicks <= 0 && this.attackTime <= 0
                && this.inLoveTicks <= 0
                && !this.isLeashed()
                && this.server.getTick() - this.lastDamageTick > ACTIVATION_DAMAGE_GRACE_TICKS
                // Wool regrowth counts updates, not tickDiff; keep its existing cadence while sheared.
                && !(this instanceof cn.nukkit.entity.passive.EntitySheep sheep && sheep.isSheared())
                && !this.hasCustomName()
                && !(this instanceof EntityOwnable ownable && ownable.getOwnerName() != null && !ownable.getOwnerName().isEmpty());
    }

    public abstract int getKillExperience();

    public boolean isFriendly() {
        return this.friendly;
    }

    @Deprecated
    public boolean isMovement() {
        return !this.isImmobile();
    }

    public boolean isKnockback() {
        return this.knockBackTime > 0;
    }

    public boolean isLeashed() {
        return this.leadHolder != -1L;
    }

    public long getLeadHolderId() {
        return this.leadHolder;
    }

    public void leash(Entity leadHolder) {
        this.leadHolder = leadHolder.getId();
        this.setDataProperty(new LongEntityData(DATA_LEAD_HOLDER_EID, this.leadHolder));
        this.setDataFlag(DATA_FLAGS, DATA_FLAG_LEASHED, true);
    }

    public void unleash() {
        this.leadHolder = -1L;
        this.setDataProperty(new LongEntityData(DATA_LEAD_HOLDER_EID, this.leadHolder));
        this.setDataFlag(DATA_FLAGS, DATA_FLAG_LEASHED, false);
        this.level.dropItem(this.add(0, 0.5, 0), Item.get(ItemID.LEAD));

        EntityEventPacket pk = new EntityEventPacket();
        pk.eid = this.getId();
        pk.event = EntityEventPacket.REMOVE_LEASH;
        Server.broadcastPacket(this.hasSpawned.values(), pk);
    }

    public boolean isLookupForTarget() {
        return this.lookupForTarget;
    }

    /**
     * 无目标时仅对候选扫描按实体相位降频；游走和休息仍逐 tick 更新。
     * 补偿更新也覆盖跨过的搜索相位。
     * <p>
     * Phase-spread candidate scans, including caught-up ticks; wandering and resting still update every tick.
     */
    protected boolean shouldRunTargetCheck() {
        if (this.followTarget != null || this.target instanceof EntityCreature || this.isKnockback() || this.attackTime > 0) {
            return true;
        }
        int interval = this.server.entityTargetSearchInterval;
        if (interval <= 1) {
            return true;
        }
        int tickDiff = Math.max(1, this.lastBaseTickDiff);
        return hitsResidue((long) this.age - tickDiff + 1 + this.id % interval, tickDiff, interval, 0);
    }

    public void setLookupForTarget(boolean lookupForTarget) {
        this.lookupForTarget = lookupForTarget;
    }

    public void setFriendly(boolean bool) {
        this.friendly = bool;
    }

    /** 移动速度，1 约等于每秒 1.76 格。 Movement speed, 1 is about 1.76 blocks per second. */
    public double getSpeed() {
        return MobTraits.of(this).speed(this.baby);
    }

    public int getAge() {
        return this.age;
    }

    public Entity getTarget() {
        return this.followTarget != null ? this.followTarget : (this.target instanceof Entity ? (Entity) this.target : null);
    }

    public void setTarget(Entity target) {
        this.followTarget = target;
        this.moveTime = 0;
        this.stayTime = 0;
        this.target = null;
        this.markSeen();
    }

    /** 刚看到目标。 The target has just been seen. */
    protected void markSeen() {
        this.lastSeen = this.age;
        this.nextSightCheck = this.age + SIGHT_INTERVAL;
        this.inSight = true;
    }

    /** 最近一次检查时能否看到目标。 Whether the target was visible at the latest check. */
    protected boolean isInSight() {
        return this.inSight;
    }

    /**
     * 去了其他世界的目标，或离开视线太久的敌人，都会被忘记。
     * <p>
     * A target that went to another level is forgotten, and so is an enemy that stays out of sight for too long.
     */
    protected boolean remembers(Entity enemy) {
        if (enemy.level != this.level) {
            return false;
        }
        if (!(this instanceof EntityMob) || this.isInLove()) {
            return true;
        }
        if (this.age >= this.nextSightCheck || this.age < this.lastSeen) {
            this.nextSightCheck = this.age + SIGHT_INTERVAL;
            this.inSight = this.hasLineOfSight(enemy);
            if (this.inSight) {
                this.lastSeen = this.age;
            }
        }
        return this.age - this.lastSeen <= MobTraits.of(this).memory();
    }

    /**
     * 用于判断是否继续追踪的距离平方：在追踪距离之内都按发现距离计算。
     * <p>
     * Squared distance for deciding whether to keep a target. Anything within the follow range counts as noticeable.
     */
    protected double followDistance(Entity followed) {
        double distance = this.distanceSquared(followed);
        MobTraits traits = MobTraits.of(this);
        double follow = traits.followRange(), notice = traits.targetRange();
        return distance <= follow * follow ? Math.min(distance, notice * notice) : distance;
    }

    /** 正在逃跑。 Whether the mob is running away. */
    protected boolean isFleeing() {
        return TargetFinder.isFleeing(this);
    }

    /** 选择远离危险的去处。 Picks a place away from the danger. */
    protected void runAwayFrom(Entity danger, float pace) {
    }

    /** 眼睛离脚底的高度，用于视线、注视与射击。 Height of the eyes above the feet, for its view, its gaze and its shots. */
    protected double getHeadHeight() {
        return this.getHeight() * this.getScale() * MobTraits.of(this).eyeLevel();
    }

    private static Vector3 headOf(Entity entity) {
        return new Vector3(entity.x, entity.y + (entity instanceof BaseEntity mob ? mob.getHeadHeight() : entity.getEyeHeight()), entity.z);
    }

    @Override
    public boolean hasLineOfSight(Entity entity) {
        return entity.getLevel() == this.level && LineOfSight.isClear(this.level, headOf(this), headOf(entity));
    }

    /** 最近伤害过它的实体。 The entity that hurt it last. */
    protected Entity getLastAttacker() {
        return this.getLastDamageCause() instanceof EntityDamageByEntityEvent event ? event.getDamager() : null;
    }

    @Override
    public boolean isBaby() {
        return this.baby;
    }

    @Override
    public void setBaby(boolean baby) {
        this.baby = baby;
        this.setDataFlag(DATA_FLAGS, DATA_FLAG_BABY, baby);
        if (baby) {
            this.setScale(0.5f);
            this.age = Utils.rand(-2400, -1800);
        } else {
            this.setScale(1.0f);
        }
    }

    @Override
    protected void initEntity() {
        super.initEntity();

        this.persistent = this.namedTag.getBoolean("Persistent");

        if (this.namedTag.getBoolean("Immobile")) {
            this.setImmobile();
        }

        if (this.namedTag.contains("Age")) {
            this.age = this.namedTag.getShort("Age");
        }

        if (this.namedTag.getBoolean("Baby")) {
            this.setBaby(true);
        }

        if (this.namedTag.contains("InLoveTicks")) {
            this.inLoveTicks = (short) this.namedTag.getShort("InLoveTicks");
        }

        if (this.namedTag.contains("InLoveCooldown")) {
            this.inLoveCooldown = (short) this.namedTag.getShort("InLoveCooldown");
        }
    }

    @Override
    public void saveNBT() {
        super.saveNBT();

        this.namedTag.putBoolean("Baby", this.baby);
        this.namedTag.putBoolean("Persistent", this.isPersistent());
        this.namedTag.putBoolean("Immobile", this.isImmobile());
        this.namedTag.putShort("Age", this.age);
        this.namedTag.putShort("InLoveTicks", this.inLoveTicks);
        this.namedTag.putShort("InLoveCooldown", this.inLoveCooldown);
    }

    public boolean targetOption(EntityCreature creature, double distance) {
        if (this instanceof EntityMob) {
            if (creature instanceof Player player) {
                return !player.closed && player.spawned && player.isAlive() && (player.isSurvival() || player.isAdventure()) && this.notices(player, distance);
            }
            return creature.isAlive() && !creature.closed && this.notices(creature, distance);
        } else if (this instanceof EntityAnimal && this.isInLove()) {
            return creature instanceof BaseEntity && ((BaseEntity) creature).isInLove() && creature.isAlive() && !creature.closed && creature.getNetworkId() == this.getNetworkId() && distance <= 100;
        }
        return false;
    }

    /** 是否近到能被发现；潜行的玩家更难被发现。 Near enough to be noticed. Sneaking makes that harder. */
    protected boolean notices(Entity entity, double distanceSquared) {
        double range = MobTraits.of(this).targetRange();
        if (entity instanceof Player player && player.isSneaking() && entity != this.followTarget) {
            range *= 0.8;
        }
        return distanceSquared <= range * range;
    }

    @Override
    public boolean entityBaseTick(int tickDiff) {
        this.lastBaseTickDiff = tickDiff;
        if (this.canDespawn() && this.age > Server.getInstance().mobDespawnTicks && !this.hasCustomName() && !(this instanceof EntityBoss)) {
            this.close();
            return true;
        }

        boolean hasUpdate = super.entityBaseTick(tickDiff);

        if (this instanceof EntityMob && this.attackDelay < 200) {
            this.attackDelay++;
        }

        if (this.moveTime > 0) {
            this.moveTime -= tickDiff;
        }

        if (this.noRotateTicks > 0) {
            this.noRotateTicks -= tickDiff;
        }

        if (this.isBaby() && this.age > 0) {
            this.setBaby(false);
        }

        if (this.isInLove()) {
            this.inLoveTicks -= tickDiff;
            if (!this.isBaby() && this.age > 0 && this.age % 20 == 0) {
                for (int i = 0; i < 3; i++) {
                    this.level.addParticle(new HeartParticle(this.add(Utils.rand(-1.0, 1.0), this.getMountedYOffset() + Utils.rand(-1.0, 1.0), Utils.rand(-1.0, 1.0))));
                }
                List<Entity> collidingEntities = CollisionHelper.getCollidingEntities(this.level, this.boundingBox.grow(0.5d, 0.5d, 0.5d));
                for (Entity entity : collidingEntities) {
                    if (this.checkSpawnBaby(entity)) {
                        break;
                    }
                }
            }
        } else if (this.isInLoveCooldown()) {
            this.inLoveCooldown -= tickDiff;
        }

        return hasUpdate;
    }

    protected boolean checkSpawnBaby(Entity entity) {
        if (!(entity instanceof BaseEntity baseEntity) || entity == this || entity.getNetworkId() != this.getNetworkId()) {
            return false;
        }
        if (!baseEntity.isInLove() || baseEntity.isBaby() || baseEntity.age <= 0) {
            return false;
        }

        Player player = baseEntity.lastInteract;
        baseEntity.lastInteract = null;

        this.setInLove(false);
        baseEntity.setInLove(false);

        this.setInLoveCooldown((short) 1200);
        baseEntity.setInLoveCooldown((short) 1200);

        this.stayTime = 60;
        baseEntity.stayTime = 60;

        int i = 0;
        for (Entity entity2 : this.chunk.getEntities().values()) {
            if (entity2.getNetworkId() == getNetworkId()) {
                i++;
                if (i > 10) {
                    return true;
                }
            }
        }

        BaseEntity baby = (BaseEntity) Entity.createEntity(this.getNetworkId(), this);
        baby.setBaby(true);
        baby.setPersistent(true); // TODO: different flag for this?
        baby.spawnToAll();
        if (baby instanceof EntityCow) {
            if (player != null) {
                player.awardAchievement("breedCow");
            }
        }
        this.level.dropExpOrb(this, Utils.rand(1, 7));
        return true;
    }


    @Override
    public boolean attack(EntityDamageEvent source) {
        if (this.isKnockback() && source instanceof EntityDamageByEntityEvent && ((EntityDamageByEntityEvent) source).getDamager() instanceof Player) {
            return false;
        }

        if (this.fireProof && (source.getCause() == EntityDamageEvent.DamageCause.FIRE || source.getCause() == EntityDamageEvent.DamageCause.FIRE_TICK || source.getCause() == EntityDamageEvent.DamageCause.LAVA || source.getCause() == EntityDamageEvent.DamageCause.MAGMA)) {
            return false;
        }

        if (source instanceof EntityDamageByEntityEvent) {
            if (this instanceof EntityRavager && Utils.rand()) {
                ((EntityDamageByEntityEvent) source).setKnockBack(0f);
            } else {
                ((EntityDamageByEntityEvent) source).setKnockBack(0.25f);
            }
        }

        super.attack(source);

        if (!source.isCancelled()) {
            this.target = null;
            this.stayTime = 0;
            this.lastDamageTick = server.getTick();
            if (source instanceof EntityDamageByEntityEvent event && event.getDamager() instanceof EntityCreature attacker
                    && attacker != this && this.canRetaliate(attacker)) {
                this.setTarget(attacker);
                this.target = attacker;
                int alertRange = MobTraits.of(this).alertRange();
                if (alertRange > 0) {
                    this.forEachNearby(this.getClass(), alertRange, mate -> mate.setTarget(attacker));
                }
            }
        }

        return true;
    }

    /** 被攻击后是否反击。 Whether the mob turns against its attacker. */
    protected boolean canRetaliate(EntityCreature attacker) {
        if (!(this instanceof EntityMob) || !attacker.isAlive() || attacker.getNetworkId() == this.getNetworkId()) {
            return false;
        }
        return !(attacker instanceof Player player) || player.isSurvival() || player.isAdventure();
    }

    /**
     * 跟随或攻击的对象改变后调用；没有对象时为 null。
     * <p>
     * Called after the followed or attacked entity changed, with null when there is none any more.
     */
    protected void onTargetChanged(Entity target) {
    }

    /**
     * 玩家是否正看着它的头。
     * <p>
     * Whether the player looks at its head.
     *
     * @param tolerance 允许的偏差，近处更宽松 allowed deviation, more forgiving at close range
     */
    protected boolean isWatchedBy(Player player, double tolerance) {
        double dx = this.x - player.x, dz = this.z - player.z;
        double dy = this.y + this.getHeadHeight() - player.y - player.getEyeHeight();
        double distance = Math.sqrt(dx * dx + dy * dy + dz * dz);
        double yaw = FastMath.toRadians(player.yaw), pitch = FastMath.toRadians(player.pitch);
        double aligned = (-FastMath.sin(yaw) * FastMath.cos(pitch) * dx - FastMath.sin(pitch) * dy
                + FastMath.cos(yaw) * FastMath.cos(pitch) * dz) / Math.max(0.001, distance);
        return aligned > 1 - tolerance / Math.max(1, distance) && this.hasLineOfSight(player);
    }

    /** 是否会躲避该实体。 Whether the mob keeps away from this entity when its kind is feared. */
    protected boolean fears(Entity entity) {
        return !(entity instanceof Player player) || player.isSurvival() || player.isAdventure();
    }

    /**
     * 对附近的同类执行操作，用于群体反应。
     * <p>
     * Runs an action for other mobs of a kind nearby, for reactions of a group.
     */
    protected <T extends BaseEntity> void forEachNearby(Class<T> type, double range, Consumer<T> action) {
        for (Entity entity : this.level.getNearbyEntities(this.boundingBox.grow(range, range, range), this, false)) {
            if (type.isInstance(entity) && entity.isAlive()) {
                action.accept(type.cast(entity));
            }
        }
    }

    @Override
    public boolean move(double dx, double dy, double dz) {
        if (dy < -10 || dy > 10) {
            if (!(this instanceof EntityFlyingMob)) {
                this.kill();
            }
            return false;
        }

        if (this.leadHolder != -1L) {
            Entity leadHolder = level.getEntity(this.leadHolder);

            if (leadHolder == null) {
                this.unleash();
            } else {
                double distance = this.distanceSquared(leadHolder);

                if (distance > 100) {
                    this.unleash();
                } else if (distance > 49) {
                    Vector3 toTarget = leadHolder.subtract(this).normalize();
                    toTarget.x *= 0.5;
                    toTarget.y *= 0.5;
                    toTarget.z *= 0.5;

                    this.setMotion(toTarget);

                    dx = toTarget.x;
                    dy = toTarget.y;
                    dz = toTarget.z;
                }
            }
        }

        if (dx == 0 && dz == 0 && dy == 0) {
            return false;
        }

        this.blocksAround = null;

        double movX = dx;
        double movY = dy;
        double movZ = dz;

        List<AxisAlignedBB> list = CollisionHelper.getCollisionCubes(this.level, this, this.boundingBox.addCoord(dx, dy, dz), false);

        for (AxisAlignedBB bb : list) {
            dx = bb.calculateXOffset(this.boundingBox, dx);
        }
        this.boundingBox.offset(dx, 0, 0);

        for (AxisAlignedBB bb : list) {
            dz = bb.calculateZOffset(this.boundingBox, dz);
        }
        this.boundingBox.offset(0, 0, dz);

        for (AxisAlignedBB bb : list) {
            dy = bb.calculateYOffset(this.boundingBox, dy);
        }
        this.boundingBox.offset(0, dy, 0);

        if (this.onGround && movY < 0 && (movX != dx || movZ != dz) && this.getStepHeight() > 0) {
            AxisAlignedBB raised = this.stepUp(movX, movZ, dx, dy, dz);
            if (raised != null) {
                dx += raised.getMinX() - this.boundingBox.getMinX();
                dy += raised.getMinY() - this.boundingBox.getMinY();
                dz += raised.getMinZ() - this.boundingBox.getMinZ();
                this.boundingBox.setBB(raised);
            }
        }

        this.setComponents(this.x + dx, this.y + dy, this.z + dz);
        this.checkChunks();

        this.checkGroundState(movX, movY, movZ, dx, dy, dz);
        this.updateFallState(this.onGround);

        return true;
    }

    /**
     * 抬脚走上不高于步高的方块，例如台阶、楼梯和地毯。
     * <p>
     * Walks onto blocks up to the step height, such as slabs, stairs and carpets.
     *
     * @param movX 原本要走的距离 wanted distance
     * @param dx   被挡住时走了的距离 distance covered when blocked
     * @return 走上去之后的碰撞箱，走不上去时为 null the box after the step, or null when it does not help
     */
    private AxisAlignedBB stepUp(double movX, double movZ, double dx, double dy, double dz) {
        AxisAlignedBB box = this.boundingBox.getOffsetBoundingBox(-dx, -dy, -dz);
        double up = this.getStepHeight(), x = movX, z = movZ;
        List<AxisAlignedBB> cubes = CollisionHelper.getCollisionCubes(this.level, this, box.addCoord(movX, up, movZ), false);
        for (AxisAlignedBB cube : cubes) {
            up = cube.calculateYOffset(box, up);
        }
        box.offset(0, up, 0);
        for (AxisAlignedBB cube : cubes) {
            x = cube.calculateXOffset(box, x);
        }
        box.offset(x, 0, 0);
        for (AxisAlignedBB cube : cubes) {
            z = cube.calculateZOffset(box, z);
        }
        box.offset(0, 0, z);
        if (x * x + z * z <= dx * dx + dz * dz + 1.0E-7) {
            return null;
        }
        double down = -up;
        for (AxisAlignedBB cube : cubes) {
            down = cube.calculateYOffset(box, down);
        }
        box.offset(0, down, 0);
        return box;
    }

    @Override
    protected boolean applyNameTag(Player player, Item nameTag) {
        String name = nameTag.getCustomName();

        if (!name.isEmpty()) {
            this.namedTag.putString("CustomName", name);
            this.namedTag.putBoolean("CustomNameVisible", true);
            this.setNameTag(name);
            this.setNameTagVisible(true);
            return true; // onInteract: true = decrease count
        }

        return false;
    }

    public void setInLove() {
        this.setInLove(true);
    }

    public void setInLove(boolean inLove) {
        if (inLove) {
            if (!this.isBaby() && (this instanceof EntityAnimal || this instanceof EntityWolf)) {
                this.inLoveTicks = 600;
                this.setDataFlag(DATA_FLAGS, DATA_FLAG_INLOVE, true);
            }
            this.setPersistent(true); // TODO: different flag for this?
        } else {
            this.inLoveTicks = 0;
            this.setDataFlag(DATA_FLAGS, DATA_FLAG_INLOVE, false);
        }
    }

    public boolean isInLove() {
        return inLoveTicks > 0;
    }

    public void setInLoveCooldown(short inLoveCooldown) {
        this.inLoveCooldown = inLoveCooldown;
    }

    public boolean isInLoveCooldown() {
        return this.inLoveCooldown > 0;
    }

    /**
     * 判断手持该物品与本实体交互是否会触发繁殖（进入求爱期）。
     * 仅回答物品是否匹配，幼年、求爱冷却等前置状态由调用方自行判断。
     * <p>
     * Whether interacting with this entity using the given item starts breeding (love mode).
     * Only answers the item match; preconditions like baby or love cooldown are up to the caller.
     */
    public boolean isBreedingItem(Item item) {
        return false;
    }

    /**
     * Check if the entity can swim in the block
     *
     * @param block block id
     * @return can swim
     */
    protected boolean canSwimIn(int block) {
        return block == BlockID.WATER || block == BlockID.STILL_WATER;
    }

    /**
     * Get a random set of armor
     *
     * @return armor items
     */
    public Item[] getRandomArmor() {
        Item[] slots = new Item[4];
        Item helmet = Item.get(0);
        Item chestplate = Item.get(0);
        Item leggings = Item.get(0);
        Item boots = Item.get(0);

        switch (Utils.rand(1, 5)) {
            case 1 -> {
                if (Utils.rand(1, 100) < 39 && Utils.rand(0, 1) == 0) {
                    helmet = Item.get(Item.LEATHER_HELMET, Utils.rand(30, 48), 1);
                }
            }
            case 2 -> {
                if (Utils.rand(1, 100) < 50 && Utils.rand(0, 1) == 0) {
                    helmet = Item.get(Item.GOLD_HELMET, Utils.rand(40, 70), 1);
                }
            }
            case 3 -> {
                if (Utils.rand(1, 100) < 14 && Utils.rand(0, 1) == 0) {
                    helmet = Item.get(Item.CHAIN_HELMET, Utils.rand(100, 160), 1);
                }
            }
            case 4 -> {
                if (Utils.rand(1, 100) < 3 && Utils.rand(0, 1) == 0) {
                    helmet = Item.get(Item.IRON_HELMET, Utils.rand(100, 160), 1);
                }
            }
            case 5 -> {
                if (Utils.rand(1, 100) == 100 && Utils.rand(0, 1) == 0) {
                    helmet = Item.get(Item.DIAMOND_HELMET, Utils.rand(190, 256), 1);
                }
            }
        }

        slots[0] = helmet;

        if (Utils.rand(1, 4) != 1) {
            switch (Utils.rand(1, 5)) {
                case 1 -> {
                    if (Utils.rand(1, 100) < 39 && Utils.rand(0, 1) == 0) {
                        chestplate = Item.get(Item.LEATHER_CHESTPLATE, Utils.rand(60, 73), 1);
                    }
                }
                case 2 -> {
                    if (Utils.rand(1, 100) < 50 && Utils.rand(0, 1) == 0) {
                        chestplate = Item.get(Item.GOLD_CHESTPLATE, Utils.rand(65, 105), 1);
                    }
                }
                case 3 -> {
                    if (Utils.rand(1, 100) < 14 && Utils.rand(0, 1) == 0) {
                        chestplate = Item.get(Item.CHAIN_CHESTPLATE, Utils.rand(170, 233), 1);
                    }
                }
                case 4 -> {
                    if (Utils.rand(1, 100) < 3 && Utils.rand(0, 1) == 0) {
                        chestplate = Item.get(Item.IRON_CHESTPLATE, Utils.rand(170, 233), 1);
                    }
                }
                case 5 -> {
                    if (Utils.rand(1, 100) == 100 && Utils.rand(0, 1) == 0) {
                        chestplate = Item.get(Item.DIAMOND_CHESTPLATE, Utils.rand(421, 521), 1);
                    }
                }
            }
        }

        slots[1] = chestplate;

        if (Utils.rand(1, 2) == 2) {
            switch (Utils.rand(1, 5)) {
                case 1 -> {
                    if (Utils.rand(1, 100) < 39 && Utils.rand(0, 1) == 0) {
                        leggings = Item.get(Item.LEATHER_LEGGINGS, Utils.rand(35, 68), 1);
                    }
                }
                case 2 -> {
                    if (Utils.rand(1, 100) < 50 && Utils.rand(0, 1) == 0) {
                        leggings = Item.get(Item.GOLD_LEGGINGS, Utils.rand(50, 98), 1);
                    }
                }
                case 3 -> {
                    if (Utils.rand(1, 100) < 14 && Utils.rand(0, 1) == 0) {
                        leggings = Item.get(Item.CHAIN_LEGGINGS, Utils.rand(170, 218), 1);
                    }
                }
                case 4 -> {
                    if (Utils.rand(1, 100) < 3 && Utils.rand(0, 1) == 0) {
                        leggings = Item.get(Item.IRON_LEGGINGS, Utils.rand(170, 218), 1);
                    }
                }
                case 5 -> {
                    if (Utils.rand(1, 100) == 100 && Utils.rand(0, 1) == 0) {
                        leggings = Item.get(Item.DIAMOND_LEGGINGS, Utils.rand(388, 488), 1);
                    }
                }
            }
        }

        slots[2] = leggings;

        if (Utils.rand(1, 5) < 3) {
            switch (Utils.rand(1, 5)) {
                case 1 -> {
                    if (Utils.rand(1, 100) < 39 && Utils.rand(0, 1) == 0) {
                        boots = Item.get(Item.LEATHER_BOOTS, Utils.rand(35, 58), 1);
                    }
                }
                case 2 -> {
                    if (Utils.rand(1, 100) < 50 && Utils.rand(0, 1) == 0) {
                        boots = Item.get(Item.GOLD_BOOTS, Utils.rand(50, 86), 1);
                    }
                }
                case 3 -> {
                    if (Utils.rand(1, 100) < 14 && Utils.rand(0, 1) == 0) {
                        boots = Item.get(Item.CHAIN_BOOTS, Utils.rand(100, 188), 1);
                    }
                }
                case 4 -> {
                    if (Utils.rand(1, 100) < 3 && Utils.rand(0, 1) == 0) {
                        boots = Item.get(Item.IRON_BOOTS, Utils.rand(100, 188), 1);
                    }
                }
                case 5 -> {
                    if (Utils.rand(1, 100) == 100 && Utils.rand(0, 1) == 0) {
                        boots = Item.get(Item.DIAMOND_BOOTS, Utils.rand(350, 428), 1);
                    }
                }
            }
        }

        slots[3] = boots;

        return slots;
    }

    /**
     * Increases mob's health according to armor the mob has (temporary workaround until armor damage modifiers are implemented for mobs)
     */
    protected void addArmorExtraHealth() {
        if (this.armor != null && this.armor.length == 4) {
            switch (armor[0].getId()) {
                case Item.LEATHER_CAP -> this.addHealth(1);
                case Item.GOLD_HELMET, Item.CHAIN_HELMET, Item.IRON_HELMET -> this.addHealth(2);
                case Item.DIAMOND_HELMET -> this.addHealth(3);
            }
            switch (armor[1].getId()) {
                case Item.LEATHER_TUNIC -> this.addHealth(2);
                case Item.GOLD_CHESTPLATE, Item.CHAIN_CHESTPLATE, Item.IRON_CHESTPLATE -> this.addHealth(3);
                case Item.DIAMOND_CHESTPLATE -> this.addHealth(4);
            }
            switch (armor[2].getId()) {
                case Item.LEATHER_PANTS -> this.addHealth(1);
                case Item.GOLD_LEGGINGS, Item.CHAIN_LEGGINGS, Item.IRON_LEGGINGS -> this.addHealth(2);
                case Item.DIAMOND_LEGGINGS -> this.addHealth(3);
            }
            switch (armor[3].getId()) {
                case Item.LEATHER_BOOTS -> this.addHealth(1);
                case Item.GOLD_BOOTS, Item.CHAIN_BOOTS, Item.IRON_BOOTS -> this.addHealth(2);
                case Item.DIAMOND_BOOTS -> this.addHealth(3);
            }
        }
    }

    /**
     * Increase the maximum health and health. Used for armored mobs.
     *
     * @param health amount of health to add
     */
    private void addHealth(int health) {
        boolean wasMaxHealth = this.getHealth() == this.getMaxHealth();
        this.setMaxHealth(this.getMaxHealth() + health);
        if (wasMaxHealth) {
            this.setHealth(this.getHealth() + health);
        }
    }

    /**
     * Check whether a mob is allowed to despawn
     *
     * @return can despawn
     */
    public boolean canDespawn() {
        return this.y < -128 || (this.server.despawnMobs &&
                !this.persistent && this.isDespawnCheckTick() && this.riding == null && this.inLoveTicks <= 0 && this.inLoveCooldown <= 0 &&
                !this.isLeashed() && !this.hasCustomName() && server.getTick() - this.lastDamageTick > 600 && // no damage in 30 seconds
                !this.isInTickingRange(9216) // 96 blocks
        );
    }


    protected boolean canSetTemporalTarget() {
        return this.followTarget == null;
    }

    /**
     * How near a player the mob should get before it starts attacking
     *
     * @return distance
     */
    public int nearbyDistanceMultiplier() {
        return 1;
    }

    @Override
    protected void checkGroundState(double movX, double movY, double movZ, double dx, double dy, double dz) {
        if (onGround && movX == 0 && movY == 0 && movZ == 0 && dx == 0 && dy == 0 && dz == 0) {
            return;
        }
        this.isCollidedVertically = movY != dy;
        this.isCollidedHorizontally = (movX != dx || movZ != dz);
        this.isCollided = (this.isCollidedHorizontally || this.isCollidedVertically);
        this.onGround = (movY != dy && movY < 0);
    }

    public static void setProjectileMotion(EntityProjectile projectile, double pitch, double yawR, double pitchR, double speed) {
        double verticalMultiplier = Math.cos(pitchR);
        double x = verticalMultiplier * Math.sin(-yawR);
        double z = verticalMultiplier * Math.cos(yawR);
        double y = Math.sin(-(FastMath.toRadians(pitch)));
        double magnitude = Math.sqrt(x * x + y * y + z * z);
        if (magnitude > 0) {
            x += (x * (speed - magnitude)) / magnitude;
            y += (y * (speed - magnitude)) / magnitude;
            z += (z * (speed - magnitude)) / magnitude;
        }
        ThreadLocalRandom rand = ThreadLocalRandom.current();
        x += rand.nextGaussian() * 0.007499999832361937 * 6;
        y += rand.nextGaussian() * 0.007499999832361937 * 6;
        z += rand.nextGaussian() * 0.007499999832361937 * 6;
        projectile.setMotion(new Vector3(x, y, z));
    }

    /**
     * 从眼前朝目标的身体发射，并抬高弹道以抵消重力。
     * <p>
     * Creates a projectile in front of the eyes that heads for the body of the target, raised to make up for gravity.
     *
     * @param speed  初速度 initial speed in blocks per tick
     * @param spread 每个方向的偏差，相对于速度 deviation per axis relative to the speed
     * @return 尚未生成的弹射物；眼前有方块时为 null the projectile before it is spawned, null if a block is in the way
     */
    protected EntityProjectile aimProjectile(String type, Entity target, double speed, double spread) {
        double startY = this.y + this.getHeadHeight() - 0.1;
        double dx = target.x - this.x, dz = target.z - this.z;
        double dy = target.y + target.getHeight() * 0.5 - startY;
        double distance = Math.max(0.001, Math.sqrt(dx * dx + dz * dz));
        double ahead = Math.min(0.5, distance / 2);
        Location start = new Location(this.x + dx / distance * ahead, startY, this.z + dz / distance * ahead,
                FastMath.toDegrees(-FastMath.atan2(dx, dz)), -FastMath.toDegrees(FastMath.atan2(dy, distance)), this.level);
        if (!this.level.getBlock(start, false).canPassThrough()
                || !(Entity.createEntity(type, start, this) instanceof EntityProjectile projectile)) {
            return null;
        }
        double ticks = Math.sqrt(distance * distance + dy * dy) / speed;
        dy += ((Entity) projectile).getGravity() * ticks * ticks / 2;
        double length = Math.sqrt(dx * dx + dy * dy + dz * dz);
        ThreadLocalRandom random = ThreadLocalRandom.current();
        projectile.setMotion(new Vector3(
                (dx / length + random.nextGaussian() * spread) * speed,
                (dy / length + random.nextGaussian() * spread) * speed,
                (dz / length + random.nextGaussian() * spread) * speed));
        return projectile;
    }

    /** 难度越高射得越准，与原版一致。 Shots get more precise with the difficulty, as in vanilla. */
    protected double shootingSpread() {
        return 0.0075 * (14 - 4 * this.server.getDifficulty());
    }

    /**
     * 触发射击与发射事件，未被取消时生成弹射物。
     * <p>
     * Calls the events of a shot and spawns the projectile unless one of them is cancelled.
     */
    protected boolean shoot(EntityProjectile projectile, Item ammunition, double force) {
        EntityShootBowEvent shot = new EntityShootBowEvent(this, ammunition, projectile, force);
        this.server.getPluginManager().callEvent(shot);
        if (shot.isCancelled()) {
            shot.getProjectile().close();
            return false;
        }
        return this.launch(shot.getProjectile());
    }

    /**
     * 朝目标射一支箭。
     * <p>
     * Shoots an arrow at the target.
     *
     * @param prepare 射出前修改箭 changes the arrow before it is shot
     */
    protected void shootArrow(Entity target, double speed, int sound, Consumer<EntityArrow> prepare) {
        if (this.aimProjectile("Arrow", target, speed, this.shootingSpread()) instanceof EntityArrow arrow) {
            prepare.accept(arrow);
            if (this.shoot(arrow, Item.get(Item.ARROW, 0, 1), speed)) {
                this.level.addLevelSoundEvent(this, sound);
            }
        }
    }

    /** 触发发射事件，未被取消时生成弹射物。 Calls the launch event and spawns the projectile unless it is cancelled. */
    protected boolean launch(EntityProjectile projectile) {
        ProjectileLaunchEvent launch = new ProjectileLaunchEvent(projectile);
        this.server.getPluginManager().callEvent(launch);
        if (launch.isCancelled()) {
            projectile.close();
            return false;
        }
        if (projectile instanceof EntityArrow arrow) {
            arrow.setPickupMode(EntityArrow.PICKUP_NONE);
        }
        projectile.spawnToAll();
        return true;
    }

    public boolean canTarget(Entity entity) {
        return (entity instanceof Player || MobTraits.of(this).hunts(entity)) && entity.canBeFollowed();
    }

    @Override
    protected void checkBlockCollision() {
        for (Block block : getCollisionHelper().getCollisionBlocks()) {
            block.onEntityCollide(this);
        }

        // TODO: portals
    }

    /**
     * Get armor defense points for item
     *
     * @param item item id
     * @return defense points
     */
    protected float getArmorPoints(int item) {
        Float points = ARMOR_POINTS.get(item);
        if (points == null) {
            return 0;
        }
        return points;
    }

    /**
     * Play attack animation to viewers
     */
    protected void playAttack() {
        EntityEventPacket pk = new EntityEventPacket();
        pk.eid = this.getId();
        pk.event = EntityEventPacket.ARM_SWING;
        Server.broadcastPacket(this.getViewers().values(), pk);
    }

    /**
     * 满足攻击目标条件
     *
     * @return 是否满足
     */
    public boolean isMeetAttackConditions(Vector3 target) {
        return target instanceof Entity && this.getServer().getMobAiEnabled();
    }

    /**
     * 获取攻击目标
     *
     * @param target 目标
     * @return 有可能为空指针
     */
    protected Entity getAttackTarget(Vector3 target) {
        if (isMeetAttackConditions(target)) {
            Entity entity = (Entity) target;
            if (!entity.isClosed() && target != this.followTarget) {
                return entity;
            }
        }
        return null;
    }

    /** 近战时碰撞箱向四周伸出的距离。 How far a melee attack reaches beyond the own box. */
    protected double getMeleeReach() {
        return 0.8;
    }

    /** 近战能否够到目标。 Whether a melee attack reaches the target. */
    protected boolean canReach(Entity target) {
        double reach = (this.getWidth() + target.getWidth()) / 2 + this.getMeleeReach();
        return Math.abs(target.x - this.x) <= reach && Math.abs(target.z - this.z) <= reach
                && target.y <= this.y + this.getHeight() && target.y + target.getHeight() >= this.y;
    }

    /**
     * 近战命中目标并重置冷却。
     * <p>
     * Hits the target in melee and starts the cooldown.
     *
     * @return 目标是否受到伤害 whether the target took damage
     */
    protected boolean hit(Entity target) {
        this.attackDelay = 0;
        Map<EntityDamageEvent.DamageModifier, Float> damage = new EnumMap<>(EntityDamageEvent.DamageModifier.class);
        float base = ((EntityMob) this).getDamage();
        damage.put(EntityDamageEvent.DamageModifier.BASE, base);
        if (target instanceof Player player) {
            float points = 0;
            for (Item item : player.getInventory().getArmorContents()) {
                points += this.getArmorPoints(item.getId());
            }
            damage.put(EntityDamageEvent.DamageModifier.ARMOR, (float) (0 - Math.floor(base * points * 0.04)));
        }
        return target.attack(new EntityDamageByEntityEvent(this, target, EntityDamageEvent.DamageCause.ENTITY_ATTACK, damage));
    }

    /**
     * Max body yaw change per tick. Clients render yaw exactly as sent, so instant snaps
     * to a new wander point or path node read as jitter.
     */
    private static final double MAX_BODY_TURN_PER_TICK = 30.0D;

    /**
     * Turns the body towards the given yaw, clamped to {@link #MAX_BODY_TURN_PER_TICK} per tick.
     */
    protected void turnBodyTowards(double yaw) {
        double delta = yaw - this.yaw;
        while (delta < -180.0D) {
            delta += 360.0D;
        }
        while (delta > 180.0D) {
            delta -= 360.0D;
        }
        if (delta > MAX_BODY_TURN_PER_TICK) {
            delta = MAX_BODY_TURN_PER_TICK;
        } else if (delta < -MAX_BODY_TURN_PER_TICK) {
            delta = -MAX_BODY_TURN_PER_TICK;
        }
        this.setBothYaw(this.yaw + delta);
    }

    /**
     * 在水中或空中平滑地朝一点移动，并转向前进方向。
     * <p>
     * Glides towards a point in water or air and turns to where it is going.
     *
     * @param agility 每刻改变多少速度 share of the velocity that changes per tick
     */
    protected void glideTo(Vector3 point, double speed, double agility) {
        double dx = point.x - this.x, dy = point.y - this.y, dz = point.z - this.z;
        double distance = Math.sqrt(dx * dx + dy * dy + dz * dz);
        double factor = distance < 0.001 ? 0 : Math.min(speed, distance) / distance;
        this.motionX += (dx * factor - this.motionX) * agility;
        this.motionY += (dy * factor - this.motionY) * agility;
        this.motionZ += (dz * factor - this.motionZ) * agility;
        if (this.motionX * this.motionX + this.motionZ * this.motionZ > 1.0E-4) {
            this.turnTowards(FastMath.toDegrees(-FastMath.atan2(this.motionX, this.motionZ)));
        }
    }

    /** 只转身体，头由 {@link #updateGaze} 控制。 Turns only the body, {@link #updateGaze} controls the head. */
    protected void turnTowards(double yaw) {
        this.yaw = approach(this.yaw, yaw, MAX_BODY_TURN_PER_TICK);
    }

    /** 从 current 转向 wanted，最多 step 度。 Turns from current towards wanted by at most step degrees. */
    private static double approach(double current, double wanted, double step) {
        double delta = Math.IEEEremainder(wanted - current, 360);
        return Math.IEEEremainder(current + Math.max(-step, Math.min(step, delta)), 360);
    }

    /**
     * 转动头部：看着跟随的目标，闲着时看看附近的玩家或四周。
     * <p>
     * Moves the head: looks at the followed target, or now and then at a nearby player or around while idle.
     */
    protected void updateGaze(boolean moving) {
        Entity focus = this.followTarget != null && !this.followTarget.closed ? this.followTarget
                : this.target instanceof Entity entity && !entity.closed ? entity : null;
        // 站着不动时每 3 刻更新一次，减少数据包。 Every third tick while standing still, to send fewer packets.
        int step = moving ? 1 : 3;
        if (!moving && Math.floorMod(this.age + (int) this.id, step) != 0) {
            return;
        }
        double wantedYaw = this.yaw, wantedPitch = 0;
        if (focus == null && !moving) {
            focus = this.chooseGaze(step);
            if (focus == null && this.lookTicks > 0) {
                wantedYaw = this.lookYaw;
            }
        } else {
            this.lookTicks = 0;
            this.lookPlayer = null;
        }
        if (focus != null) {
            double dx = focus.x - this.x, dz = focus.z - this.z;
            double dy = headOf(focus).y - this.y - this.getHeadHeight();
            double distance = Math.sqrt(dx * dx + dz * dz);
            if (distance > 0.1) {
                wantedYaw = FastMath.toDegrees(-FastMath.atan2(dx, dz));
                wantedPitch = -FastMath.toDegrees(FastMath.atan2(dy, distance));
            }
        }
        double turn = (focus == this.followTarget && focus != null ? 30 : 10) * step;
        this.headYaw = approach(this.headYaw, wantedYaw, turn);
        this.pitch = approach(this.pitch, Math.max(-60, Math.min(60, wantedPitch)), turn);
        double twist = Math.IEEEremainder(this.headYaw - this.yaw, 360);
        double limit = moving ? 75 : 45;
        if (Math.abs(twist) > limit) {
            if (moving) {
                this.headYaw = this.yaw + Math.copySign(limit, twist);
            } else {
                // 头转得太远时身体跟着转。 The body follows a head that turned too far.
                this.yaw = this.headYaw - Math.copySign(limit, twist);
            }
        }
    }

    private Player chooseGaze(int step) {
        if (this.lookTicks > 0) {
            this.lookTicks -= step;
            if (this.lookPlayer != null && (this.lookPlayer.closed || this.lookPlayer.level != this.level
                    || this.distanceSquared(this.lookPlayer) > 256)) {
                this.lookPlayer = null;
                this.lookTicks = 0;
            }
            return this.lookPlayer;
        }
        this.lookPlayer = null;
        int choice = Utils.rand(0, 999);
        if (choice < 20 * step) {
            double range = MobTraits.of(this).lookDistance();
            this.lookPlayer = this.nearestPlayer(range);
            this.lookTicks = this.lookPlayer == null ? 0 : Utils.rand(40, 80);
        } else if (choice < 40 * step) {
            this.lookYaw = this.yaw + Utils.rand(-60.0, 60.0);
            this.lookTicks = Utils.rand(20, 40);
        }
        return this.lookPlayer;
    }

    private Player nearestPlayer(double range) {
        Player nearest = null;
        double best = range * range;
        for (Player player : playersOf(this.level)) {
            double distance = this.distanceSquared(player);
            if (distance <= best && player.spawned && !player.isSpectator()) {
                nearest = player;
                best = distance;
            }
        }
        return nearest;
    }

    /** 某个世界的玩家。 Players of a level. */
    protected static Iterable<Player> playersOf(Level level) {
        Player[] snapshot = level.getPlayers() instanceof PlayerRangeMap map ? map.tickSnapshot() : null;
        return snapshot != null ? Arrays.asList(snapshot) : level.getPlayers().values();
    }

    /**
     * Despawn is probed when age hits a multiple of 100. A caught-up tick covers ages
     * [age, age + tickDiff - 1] (age advances after this check), so it must not step over the multiple.
     */
    private boolean isDespawnCheckTick() {
        return this.lastBaseTickDiff <= 1 ? this.age % 100 == 0 : hitsResidue(this.age, this.lastBaseTickDiff, 100, 0);
    }

    protected boolean isInTickingRange() {
        // Walking range and activation range must agree: a mob that sleeps but still walks would jump once a second.
        double activation = this.server.entityActivationRangeSquared;
        return this.isInTickingRange(activation > 0 ? activation : 6400); // 80 blocks by default
    }

    protected boolean isInTickingRange(double rangeSquared) {
        Player[] snapshot = this.level.getPlayers() instanceof PlayerRangeMap map ? map.tickSnapshot() : null;
        if (snapshot != null) {
            for (Player player : snapshot) {
                if (this.withinHorizontalRange(player, rangeSquared)) {
                    return true;
                }
            }
            return false;
        }
        for (Player player : this.level.getPlayers().values()) {
            if (this.withinHorizontalRange(player, rangeSquared)) {
                return true;
            }
        }
        return false;
    }

    private boolean withinHorizontalRange(Player player, double rangeSquared) {
        // 忽略高度，避免生物掉入虚空时因垂直距离超范围而被冻结。
        // Ignore height so mobs falling into the void keep moving instead of freezing once only the vertical gap exceeds the range.
        double dx = player.x - this.x;
        double dz = player.z - this.z;
        return dx * dx + dz * dz < rangeSquared;
    }
}
