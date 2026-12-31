package cn.nukkit.entity.mob;

import cn.nukkit.entity.Entity;
import cn.nukkit.entity.data.LongEntityData;
import cn.nukkit.level.format.FullChunk;
import cn.nukkit.math.Vector3;
import cn.nukkit.nbt.tag.CompoundTag;
import cn.nukkit.utils.Utils;

/**
 * 守卫者：用光束锁定目标，充能后才造成伤害，之后游到别处再攻击。
 * <p>
 * Guardians lock on to a target with their beam, which deals its damage once it is charged. Then they swim
 * somewhere else before they attack again.
 */
public abstract class EntityGuardianBase extends EntitySwimmingMob {

    private static final double BEAM_RANGE_SQUARED = 15 * 15;
    private static final int BEAM_COOLDOWN = 60;

    /** 上次更新时可以攻击的目标。 Target that could be attacked during the last update. */
    private Entity seen;
    private Entity beamTarget;
    private int beamCharge;
    private int beamCooldown;
    private Vector3 nextSpot;

    protected EntityGuardianBase(FullChunk chunk, CompoundTag nbt) {
        super(chunk, nbt);
    }

    /** 光束充能所需的刻数。 Ticks the beam needs to charge. */
    protected abstract int getBeamChargeTicks();

    @Override
    public void attackEntity(Entity player) {
        this.seen = player;
    }

    @Override
    public boolean entityBaseTick(int tickDiff) {
        if (getServer().getDifficulty() == 0) {
            this.close();
            return true;
        }

        boolean hasUpdate = super.entityBaseTick(tickDiff);
        if (!this.closed && this.isAlive()) {
            this.updateBeam(tickDiff);
        }
        return hasUpdate;
    }

    private void updateBeam(int tickDiff) {
        Entity victim = this.seen;
        this.seen = null;
        if (this.beamCooldown > 0) {
            this.beamCooldown -= tickDiff;
            victim = null;
        }
        if (victim != null && this.distanceSquared(victim) > BEAM_RANGE_SQUARED) {
            victim = null;
        }
        if (victim != this.beamTarget) {
            this.beamTarget = victim;
            this.beamCharge = 0;
            this.setDataProperty(new LongEntityData(DATA_TARGET_EID, victim == null ? -1 : victim.getId()));
        }
        if (victim == null) {
            return;
        }
        this.beamCharge += tickDiff;
        if (this.beamCharge >= this.getBeamChargeTicks()) {
            this.beamCooldown = BEAM_COOLDOWN;
            this.nextSpot = this.chooseSpot();
            this.hit(victim);
        }
    }

    @Override
    protected Vector3 getSwimGoal() {
        return this.followTarget != null && this.beamCooldown > 0 ? this.nextSpot : super.getSwimGoal();
    }

    /** 与目标保持距离。 Keeps its distance. */
    @Override
    public int nearbyDistanceMultiplier() {
        return 14;
    }

    @Override
    protected boolean needsWater() {
        return false;
    }

    @Override
    protected int getRestTime() {
        return Utils.rand(20, 80);
    }
}
