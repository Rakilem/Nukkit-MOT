package cn.nukkit.entity;

import cn.nukkit.Player;
import cn.nukkit.entity.mob.EntityMob;
import cn.nukkit.level.Level;
import cn.nukkit.math.AxisAlignedBB;
import cn.nukkit.math.SimpleAxisAlignedBB;

import java.util.List;

/**
 * 为生物挑选最近的目标与要躲避的天敌；敌对生物还必须能看到目标。
 * <p>
 * Picks the nearest target of a mob and the enemy it runs away from. Hostile mobs also have to see their target.
 */
final class TargetFinder {

    /** 天敌近到这个距离时全力逃跑。 Runs at full speed from an enemy this close. */
    private static final double SPRINT_DISTANCE_SQUARED = 49;
    /** 每隔多少刻查看一次天敌。 Ticks between two looks for natural enemies. */
    private static final int THREAT_INTERVAL = 10;

    private final BaseEntity mob;
    private EntityCreature nearest;
    private double nearestDistance = Double.POSITIVE_INFINITY;

    private TargetFinder(BaseEntity mob) {
        this.mob = mob;
    }

    static EntityCreature find(BaseEntity mob) {
        TargetFinder finder = new TargetFinder(mob);
        finder.scan(mob.getLevel());
        return finder.nearest;
    }

    /** 寻找新目标，找到后开始跟随。 Looks for a new target and starts to follow it. */
    static boolean acquire(BaseEntity mob) {
        EntityCreature found = find(mob);
        if (found == null) {
            return false;
        }
        mob.stayTime = 0;
        mob.moveTime = 0;
        mob.followTarget = found;
        mob.target = found;
        mob.markSeen();
        return true;
    }

    /** 是否继续跟随现在的目标；插件指定的目标一直保留。 Whether to keep the target. One that was set from outside is always kept. */
    static boolean keeps(BaseEntity mob) {
        Entity followed = mob.followTarget;
        if (followed == null || followed.closed || !followed.isAlive()) {
            return false;
        }
        return mob.target != followed || followed instanceof EntityCreature creature && creature.canBeFollowed()
                && mob.targetOption(creature, mob.followDistance(creature)) && mob.remembers(creature);
    }

    /**
     * 天敌靠近时逃跑，并放弃现在的目标。
     * <p>
     * Lets the mob run away from natural enemies nearby and give up its target.
     *
     * @return 是否正在逃跑 whether it is running away
     */
    static boolean flee(BaseEntity mob) {
        if (Math.floorMod(mob.age + mob.getId(), THREAT_INTERVAL) == 0) {
            Danger danger = findDanger(mob);
            if (danger != null) {
                if (mob.target instanceof Entity) {
                    mob.target = null;
                }
                mob.runAwayFrom(danger.entity(), danger.pace());
                mob.fleeingUntil = mob.age + 2 * THREAT_INTERVAL;
            }
        }
        if (!isFleeing(mob)) {
            return false;
        }
        mob.followTarget = null;
        return true;
    }

    static boolean isFleeing(BaseEntity mob) {
        return mob.age < mob.fleeingUntil && mob.age > mob.fleeingUntil - 3 * THREAT_INTERVAL;
    }

    /** 附近的天敌以及逃离它的步速倍率。 A natural enemy nearby and the pace for running away from it. */
    record Danger(Entity entity, float pace) {
    }

    /** 最近的天敌，没有时为 null。 The nearest natural enemy, or null. */
    static Danger findDanger(BaseEntity mob) {
        MobTraits.Threat[] threats = MobTraits.of(mob).threats();
        if (threats.length == 0) {
            return null;
        }
        double range = 0;
        for (MobTraits.Threat threat : threats) {
            range = Math.max(range, threat.distance());
        }
        Danger danger = null;
        double nearest = Double.POSITIVE_INFINITY;
        // 走在地上的生物不在意上下隔得很远的天敌。 On the ground an enemy far above or below does not matter.
        double height = mob instanceof EntityFlying ? range : range / 2;
        for (Entity entity : mob.getLevel().getNearbyEntities(mob.boundingBox.grow(range, height, range), mob, false)) {
            double distance = mob.distanceSquared(entity);
            if (distance >= nearest || !entity.isAlive() || !mob.fears(entity)) {
                continue;
            }
            for (MobTraits.Threat threat : threats) {
                if (distance <= threat.distance() * threat.distance() && MobTraits.isAny(entity, threat.types())) {
                    danger = new Danger(entity, distance < SPRINT_DISTANCE_SQUARED ? threat.sprint() : threat.walk());
                    nearest = distance;
                    break;
                }
            }
        }
        return danger;
    }

    private void scan(Level level) {
        // Preserve clone/grow overrides and boxes retained by custom queries.
        if (this.mob.boundingBox.getClass() != SimpleAxisAlignedBB.class || !EntityRanges.hasNativeNearbyQuery(level)) {
            this.considerAll(level, EntityRanges.createTargetSearchBox(this.mob));
            return;
        }
        if (this.mob instanceof EntityMob && !this.mob.isInLove()) {
            // 玩家列表很短，先查玩家就不必扫描大片区块。
            // The list of players is short, asking it first saves scanning many chunks.
            for (Player player : BaseEntity.playersOf(level)) {
                this.consider(player);
            }
            if (this.nearest != null || EntityRanges.huntsOnlyPlayers(this.mob)) {
                return;
            }
        }
        if (this.mob.targetSearchBox == null) {
            this.mob.targetSearchBox = new SimpleAxisAlignedBB(0, 0, 0, 0, 0, 0);
        }
        AxisAlignedBB box = EntityRanges.updateTargetSearchBox(this.mob, this.mob.targetSearchBox);
        Level.NearbyPlayerTargets nearby = EntityRanges.targetsOnlyPlayersWhenNotInLove(this.mob)
                ? level.getNearbyPlayerTargets(box, this.mob) : null;
        if (nearby == null) {
            this.considerAll(level, box);
            return;
        }
        List<Player> players = nearby.players();
        for (int i = 0; i < players.size(); i++) {
            this.consider(players.get(i));
        }
    }

    private void considerAll(Level level, AxisAlignedBB box) {
        for (Entity entity : level.getNearbyEntities(box, this.mob, false, true)) {
            this.consider(entity);
        }
    }

    private void consider(Entity entity) {
        if (entity == this.mob || !(entity instanceof EntityCreature creature) || entity.closed || !this.mob.canTarget(entity)) {
            return;
        }
        boolean inLove = this.mob.isInLove();
        if (creature instanceof BaseEntity other && other.isFriendly() == this.mob.isFriendly() && !inLove
                && !MobTraits.of(this.mob).hunts(creature)) {
            return;
        }
        double distance = this.mob.distanceSquared(creature);
        if (distance >= this.nearestDistance || !this.mob.targetOption(creature, distance)
                || this.mob instanceof EntityMob && !inLove && !this.mob.hasLineOfSight(creature)) {
            return;
        }
        this.nearest = creature;
        this.nearestDistance = distance;
    }
}
