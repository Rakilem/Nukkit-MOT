package cn.nukkit.entity;

import cn.nukkit.Player;
import cn.nukkit.entity.mob.*;
import cn.nukkit.entity.passive.*;

import java.util.HashMap;
import java.util.Map;

/**
 * 生物的行为数值，取自 bedrock-samples 1.26.70 的 behavior_pack/entities。
 * 未登记的类沿用最近的已登记父类；插件直接继承基类的生物使用默认值，行为与以前一致。
 * <p>
 * Behavior values of mobs from behavior_pack/entities of bedrock-samples 1.26.70. A class without an entry uses
 * its nearest registered superclass. Custom mobs that extend a base class keep the defaults.
 */
final class MobTraits {

    /**
     * 原版的移动速度值作用于加速度，因此实际速度随其平方变化：每秒 43.17 * value² 格。
     * <p>
     * A vanilla movement value scales the acceleration, so the walking speed grows with its square:
     * 43.17 * value² blocks per second. {@link BaseEntity#getSpeed()} counts in steps of 1.764 blocks per second.
     */
    private static final double SPEED_PER_SQUARED_VALUE = 43.17 / 1.764;

    private static final Class<?>[] GOLEMS = {EntityIronGolem.class, EntitySnowGolem.class};
    private static final Class<?>[] VILLAGE = {EntityIronGolem.class, EntitySnowGolem.class,
            EntityVillager.class, EntityWanderingTrader.class};
    private static final Class<?>[] RAIDED = {EntityIronGolem.class, EntityVillager.class,
            EntityWanderingTrader.class};
    private static final Class<?>[] RAIDERS = {EntityZombie.class, EntityHusk.class, EntityDrowned.class,
            EntityFrostbite.class, EntityVindicator.class, EntityPillager.class, EntityEvoker.class,
            EntityVex.class, EntityZoglin.class};
    /** 实现 EntityMob 但不属于原版 monster 家族。 Implement EntityMob without being a monster in vanilla. */
    private static final Class<?>[] NO_MONSTERS = {EntityIronGolem.class, EntitySnowGolem.class, EntityWolf.class,
            EntityPolarBear.class, EntityBee.class, EntityEnderDragon.class};

    private static final MobTraits DEFAULTS = new MobTraits();
    private static final Map<Class<?>, MobTraits> REGISTERED = new HashMap<>();
    private static final ClassValue<MobTraits> TRAITS = new ClassValue<>() {
        @Override
        protected MobTraits computeValue(Class<?> type) {
            for (Class<?> current = type; current != null; current = current.getSuperclass()) {
                MobTraits traits = REGISTERED.get(current);
                if (traits != null) {
                    return traits;
                }
            }
            return DEFAULTS;
        }
    };

    /** 躲避的对象。 A kind of creature to keep away from. */
    record Threat(double distance, float walk, float sprint, Class<?>... types) {
    }

    private double speed = 1;
    private double babySpeed = 1.2;
    private float stroll = 1;
    private float panic = 1.8f;
    private float tempt = 1;
    private float parent = 1;
    private float chase = 1;
    private double stepHeight = 0.5625;
    private double lookDistance = 6;
    private double eyeLevel = 0.85;
    private int targetRange = 10;
    private int followRange = 10;
    private int memory = 60;
    private boolean floats = true;
    private boolean avoidsWater = true;
    private boolean climbs;
    private int alertRange;
    private Class<?>[] prey = {};
    private Class<?>[] spared = {};
    private Threat[] threats = {};

    static MobTraits of(Entity mob) {
        return TRAITS.get(mob.getClass());
    }

    static MobTraits of(Class<?> type) {
        return TRAITS.get(type);
    }

    double speed(boolean baby) {
        return baby ? this.babySpeed : this.speed;
    }

    float stroll() {
        return this.stroll;
    }

    float panic() {
        return this.panic;
    }

    float tempt() {
        return this.tempt;
    }

    float parent() {
        return this.parent;
    }

    float chase() {
        return this.chase;
    }

    double stepHeight() {
        return this.stepHeight;
    }

    double lookDistance() {
        return this.lookDistance;
    }

    /** 眼睛的高度，相对于身高。 Height of the eyes relative to the height of the body. */
    double eyeLevel() {
        return this.eyeLevel;
    }

    /** 发现目标的距离。 How far a new target is noticed. */
    int targetRange() {
        return this.targetRange;
    }

    /** 追踪已有目标的距离。 How far a known target is followed. */
    int followRange() {
        return this.followRange;
    }

    /** 看不到目标后还会追多少刻。 Ticks until a target out of sight is forgotten. */
    int memory() {
        return this.memory;
    }

    /** 受到攻击时召集多远的同类，0 表示不召集。 How far it calls for help when attacked, 0 for not at all. */
    int alertRange() {
        return this.alertRange;
    }

    /** 浮在水面，否则沿水底行走。 Floats in water instead of walking on the bottom. */
    boolean floats() {
        return this.floats;
    }

    boolean avoidsWater() {
        return this.avoidsWater;
    }

    /** 会爬墙。 Climbs walls. */
    boolean climbs() {
        return this.climbs;
    }

    Threat[] threats() {
        return this.threats;
    }

    boolean hasPrey() {
        return this.prey.length > 0;
    }

    /** 玩家以外的天然目标。 Natural targets other than players. */
    boolean hunts(Entity entity) {
        return isAny(entity, this.prey) && !isAny(entity, this.spared);
    }

    static boolean isAny(Entity entity, Class<?>[] types) {
        for (Class<?> type : types) {
            if (type.isInstance(entity)) {
                return true;
            }
        }
        return false;
    }

    private static float squared(double multiplier) {
        return (float) (multiplier * multiplier);
    }

    private MobTraits speed(double value, double babyValue) {
        this.speed = SPEED_PER_SQUARED_VALUE * value * value;
        this.babySpeed = SPEED_PER_SQUARED_VALUE * babyValue * babyValue;
        return this;
    }

    private MobTraits stroll(double multiplier) {
        this.stroll = squared(multiplier);
        return this;
    }

    private MobTraits chase(double multiplier) {
        this.chase = squared(multiplier);
        return this;
    }

    private MobTraits step(double height) {
        this.stepHeight = height;
        return this;
    }

    private MobTraits look(double distance) {
        this.lookDistance = distance;
        return this;
    }

    private MobTraits eyes(double level) {
        this.eyeLevel = level;
        return this;
    }

    private MobTraits range(int target, int follow, int memory) {
        this.targetRange = target;
        this.followRange = Math.max(target, follow);
        this.memory = memory;
        return this;
    }

    private MobTraits alerting(int range) {
        this.alertRange = range;
        return this;
    }

    private MobTraits sinks() {
        this.floats = false;
        return this;
    }

    private MobTraits wades() {
        this.avoidsWater = false;
        return this;
    }

    private MobTraits climber() {
        this.climbs = true;
        return this;
    }

    private MobTraits hunting(Class<?>... types) {
        this.prey = types;
        return this;
    }

    private MobTraits except(Class<?>... types) {
        this.spared = types;
        return this;
    }

    private MobTraits avoiding(Threat... threats) {
        this.threats = threats;
        return this;
    }

    private static Threat threat(double distance, double walk, double sprint, Class<?>... types) {
        return new Threat(distance, squared(walk), squared(sprint), types);
    }

    private static MobTraits animal(double speed, double stroll, double panic, double tempt, double parent) {
        MobTraits traits = new MobTraits().speed(speed, speed).stroll(stroll);
        traits.panic = squared(panic);
        traits.tempt = squared(tempt);
        traits.parent = squared(parent);
        return traits;
    }

    /** 游泳或飞行的生物，速度直接以 getSpeed() 的单位给出。 Swimmers and flyers, with the speed in units of getSpeed(). */
    private static MobTraits free(double speed, double stroll) {
        MobTraits traits = new MobTraits();
        traits.speed = speed;
        traits.babySpeed = speed;
        traits.stroll = (float) stroll;
        return traits;
    }

    private static MobTraits mob(double speed, double stroll) {
        MobTraits traits = new MobTraits().speed(speed, speed).stroll(stroll);
        return traits.range(16, 16, 60);
    }

    private static void add(MobTraits traits, Class<?>... types) {
        for (Class<?> type : types) {
            REGISTERED.put(type, traits);
        }
    }

    static {
        // 动物 Animals: movement, stroll, panic, tempt, follow parent
        add(animal(0.14, 1, 2, 1.25, 1.25).wades(), EntityArmadillo.class);
        add(animal(0.09, 2, 4, 2.5, 2.5).wades().step(1.5625), EntityCamel.class);
        add(animal(0.3, 0.8, 1.25, 0.5, 1.1).look(8)
                .avoiding(threat(10, 0.8, 1.33, Player.class)), EntityCat.class, EntityOcelot.class);
        add(animal(0.25, 1, 1.5, 1, 1.1).wades(), EntityChicken.class);
        add(animal(0.2, 1, 1.5, 1, 1).sinks(), EntityCopperGolem.class);
        add(animal(0.25, 0.8, 1.25, 1.25, 1.1), EntityCow.class, EntityMooshroom.class, EntitySheep.class);
        add(animal(0.175, 0.7, 1.2, 1.2, 1), EntityDonkey.class, EntityMule.class);
        add(animal(0.3, 0.8, 1.25, 0.5, 1.1).avoiding(
                threat(10, 1, 1.5, Player.class, EntityPolarBear.class, EntityWolf.class)), EntityFox.class);
        add(animal(0.4, 0.6, 1, 0.75, 1), EntityGoat.class);
        add(animal(0.225, 0.7, 1.2, 1.2, 1), EntityHorseBase.class);
        add(animal(0.25, 0.7, 1.2, 1.2, 1).wades(), EntityLlama.class);
        add(animal(0.15, 0.8, 1.25, 1.25, 1.1), EntityPanda.class);
        add(animal(0.25, 1, 1.25, 1.2, 1.1), EntityPig.class);
        add(animal(0.3, 0.6, 1.5, 1, 1.1).avoiding(
                threat(8, 1.2, 1.4, Player.class), threat(4, 1.2, 1.4, EntityWolf.class),
                threat(4, 1.2, 1.2, EntityMob.class)), EntityRabbit.class);
        add(animal(0.1, 1, 2, 1.25, 1), EntityFrog.class);
        add(animal(0.2, 0.7, 1.2, 1.2, 1).sinks(), EntitySkeletonHorse.class);
        add(animal(0.24, 0.7, 1.2, 1.2, 1), EntityZombieHorse.class);
        add(animal(0.09, 1, 2, 1.25, 1), EntitySniffer.class);
        add(animal(0.16, 0.8, 1.1, 1.2, 1.1), EntityStrider.class);
        add(animal(0.35, 0.6, 1, 1, 1).sinks(), EntitySulfurCube.class);
        add(animal(0.5, 0.6, 0.6, 0.6, 0.6).look(8).avoiding(threat(8, 0.6, 0.6, RAIDERS)), EntityVillager.class);
        add(animal(0.5, 0.6, 0.6, 0.6, 0.6).look(8).avoiding(threat(6, 0.6, 0.6, RAIDERS),
                threat(6, 0.6, 0.6, EntityZombiePigman.class)), EntityWanderingTrader.class);

        // 水中与空中 Swimmers and flyers: speed, stroll
        Threat divers = new Threat(6, 1.5f, 2, Player.class, EntityAxolotl.class);
        add(free(0.8, 1).eyes(0.65).avoiding(divers), EntityFish.class);
        add(free(0.9, 1).eyes(0.65).avoiding(new Threat(3, 1.5f, 2, Player.class, EntityAxolotl.class)), EntitySalmon.class);
        add(free(0.6, 1), EntityTadpole.class);
        add(free(1, 0.8), EntityAxolotl.class);
        add(free(0.9, 1).eyes(0.5), EntitySquid.class);
        add(free(2.2, 0.7).avoiding(new Threat(8, 1, 1, EntityGuardian.class, EntityElderGuardian.class)),
                EntityDolphin.class);
        add(free(0.8, 0.8), EntityTurtle.class, EntityWaterAnimal.class);
        add(free(0.9, 0.7).eyes(0.5).range(15, 16, 60).hunting(EntitySquid.class, EntityAxolotl.class),
                EntityGuardian.class, EntityElderGuardian.class);
        add(free(1.2, 1), EntityParrot.class);
        add(free(0.8, 1), EntityAllay.class);
        add(free(0.9, 1), EntityBat.class);
        add(free(0.3, 1).eyes(0.65), EntityHappyGhast.class);
        add(free(1.2, 1).eyes(0.65).range(28, 64, 200), EntityGhast.class);
        add(free(0.8, 1).range(48, 48, 60), EntityBlaze.class);
        add(free(1, 1).range(24, 32, 60).hunting(EntityIronGolem.class), EntityBreeze.class);
        add(free(1.8, 1).eyes(0.5).range(64, 64, 200).avoiding(
                new Threat(16, 1, 1, EntityCat.class, EntityOcelot.class)), EntityPhantom.class);
        add(free(1.6, 0.5).range(32, 70, 60).hunting(RAIDED), EntityVex.class);

        // 怪物 Mobs: movement, stroll
        Threat wolves = threat(6, 1.2, 1.2, EntityWolf.class);
        Threat creakings = threat(8, 1, 1.2, EntityCreaking.class);
        add(mob(0.25, 1).look(8).sinks().hunting(EntityIronGolem.class).avoiding(wolves),
                EntitySkeleton.class, EntityStray.class);
        add(mob(0.25, 1).look(8).sinks().chase(1.25).hunting(EntityIronGolem.class, EntityPiglin.class),
                EntityWitherSkeleton.class);
        add(mob(0.23, 1).speed(0.23, 0.35).sinks().wades().range(35, 35, 340).hunting(VILLAGE),
                EntityZombie.class, EntityHusk.class);
        add(mob(0.35, 1).sinks().wades().range(35, 35, 340).hunting(VILLAGE), EntityDefaultJockey.class);
        add(mob(0.21, 1).speed(0.21, 0.35).sinks().wades().range(35, 35, 340).hunting(VILLAGE), EntityFrostbite.class);
        add(mob(0.23, 1).speed(0.23, 0.35).sinks().wades().range(20, 20, 340).hunting(VILLAGE), EntityDrowned.class);
        add(mob(0.23, 1).speed(0.23, 0.35).sinks().chase(1.5), EntityZombiePigman.class);
        add(mob(0.2, 1).look(8).wades().chase(1.25).avoiding(
                threat(6, 1, 1.2, EntityCat.class, EntityOcelot.class)), EntityCreeper.class);
        add(mob(0.3, 0.8).wades().climber().hunting(GOLEMS).avoiding(threat(6, 1, 1.2, EntityArmadillo.class)),
                EntitySpider.class, EntityCaveSpider.class);
        add(mob(0.3, 1).look(8).step(1.0625).range(64, 64, 60).hunting(EntityEndermite.class), EntityEnderman.class);
        add(mob(0.25, 1).wades().hunting(EntityEnderman.class), EntityEndermite.class);
        add(mob(0.3, 1).eyes(0.6).hunting(GOLEMS), EntitySlime.class);
        add(mob(0.3, 1).eyes(0.6).hunting(EntityIronGolem.class), EntityMagmaCube.class);
        add(mob(0.25, 1).wades().range(8, 16, 60).alerting(20).hunting(GOLEMS), EntitySilverfish.class);
        add(mob(0.25, 1).look(16).wades().range(10, 64, 60).hunting(GOLEMS), EntityWitch.class);
        add(mob(0.35, 1).look(8).wades().range(12, 64, 800).hunting(VILLAGE).avoiding(creakings),
                EntityVindicator.class);
        add(mob(0.35, 1).look(8).wades().range(16, 64, 60).hunting(RAIDED).avoiding(creakings), EntityPillager.class);
        add(mob(0.5, 0.6).look(3).range(20, 64, 60).hunting(VILLAGE), EntityEvoker.class);
        add(mob(0.4, 0.4).wades().range(16, 64, 60).hunting(RAIDED), EntityRavager.class);
        add(mob(0.3, 0.4).speed(0.3, 0.36).alerting(16), EntityHoglin.class);
        add(mob(0.35, 0.6).speed(0.35, 0.42).look(8).sinks().range(16, 64, 60), EntityPiglin.class);
        add(mob(0.35, 0.6).look(8).sinks().range(12, 64, 60).alerting(16), EntityPiglinBrute.class);
        add(mob(0.25, 1).sinks().chase(1.15).hunting(EntityCreature.class).except(EntityZoglin.class, EntityCreeper.class),
                EntityZoglin.class);
        add(mob(0.4, 0.75).step(1.0625).range(32, 32, 60), EntityCreaking.class);
        add(mob(0.3, 0.5).chase(1.2).range(16, 30, 200), EntityWarden.class);
        add(mob(0.3, 1).wades().hunting(EntitySheep.class, EntityRabbit.class, EntityFox.class, EntityTurtle.class,
                EntitySkeleton.class, EntityStray.class).avoiding(
                threat(24, 1.5, 1.5, EntityLlama.class)), EntityWolf.class);
        add(mob(0.25, 0.6).sinks().step(1.0625).range(16, 64, 60).hunting(EntityMob.class).except(
                EntityCreeper.class, EntityIronGolem.class, EntitySnowGolem.class, EntityWolf.class,
                EntityPolarBear.class, EntityBee.class, EntityEnderDragon.class), EntityIronGolem.class);
        add(mob(0.2, 1).sinks().range(10, 16, 60).hunting(EntityMob.class).except(NO_MONSTERS), EntitySnowGolem.class);
        add(mob(0.25, 1).wades().range(16, 48, 60).hunting(EntityFox.class), EntityPolarBear.class);
        add(mob(0, 1).look(6).eyes(0.5).sinks(), EntityShulker.class);
        add(free(1.3, 1).look(8).range(70, 100, 200).hunting(EntityCreature.class).except(EntitySmite.class),
                EntityWither.class);
    }
}
