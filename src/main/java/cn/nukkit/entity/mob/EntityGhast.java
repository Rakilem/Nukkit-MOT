package cn.nukkit.entity.mob;

import cn.nukkit.Player;
import cn.nukkit.entity.Entity;
import cn.nukkit.entity.EntityCreature;
import cn.nukkit.entity.projectile.EntityGhastFireBall;
import cn.nukkit.event.entity.EntityDamageByChildEntityEvent;
import cn.nukkit.item.Item;
import cn.nukkit.level.format.FullChunk;
import cn.nukkit.math.Vector3;
import cn.nukkit.nbt.tag.CompoundTag;
import cn.nukkit.network.protocol.LevelEventPacket;
import cn.nukkit.utils.Utils;

import java.util.ArrayList;
import java.util.List;

public class EntityGhast extends EntityFlyingMob {

    public static final int NETWORK_ID = 41;

    private Vector3 drift;
    private int driftTime;

    public EntityGhast(FullChunk chunk, CompoundTag nbt) {
        super(chunk, nbt);
    }

    @Override
    public int getNetworkId() {
        return NETWORK_ID;
    }

    @Override
    public float getWidth() {
        return 4;
    }

    @Override
    public float getHeight() {
        return 4;
    }

    @Override
    public void initEntity() {
        this.setMaxHealth(10);

        super.initEntity();

        this.fireProof = true;
        this.setDataFlag(DATA_FLAGS, DATA_FLAG_FIRE_IMMUNE, true);
    }

    @Override
    public boolean targetOption(EntityCreature creature, double distance) {
        return creature instanceof Player && super.targetOption(creature, distance);
    }

    @Override
    public void attackEntity(Entity player) {
        if (this.distanceSquared(player) > 4096) {
            return;
        }
        if (this.attackDelay == 50) {
            this.level.addLevelEvent(this, LevelEventPacket.EVENT_SOUND_GHAST);
            this.setDataFlag(DATA_FLAGS, DATA_FLAG_CHARGED, true);
        }
        if (this.attackDelay > 60) {
            this.attackDelay = 0;
            this.setDataFlag(DATA_FLAGS, DATA_FLAG_CHARGED, false);
            if (this.aimProjectile("GhastFireBall", player, 1, 0.02) instanceof EntityGhastFireBall fireball) {
                fireball.setExplode(true);
                if (this.launch(fireball)) {
                    this.level.addLevelEvent(this, LevelEventPacket.EVENT_SOUND_GHAST_SHOOT);
                }
            }
        }
    }

    @Override
    protected void onTargetChanged(Entity target) {
        this.attackDelay = Math.min(this.attackDelay, 20);
        this.setDataFlag(DATA_FLAGS, DATA_FLAG_CHARGED, false);
    }

    @Override
    protected int getMaxAltitude() {
        return 0;
    }

    /** 攻击时也只是四处飘荡。 Keeps drifting around while it attacks. */
    @Override
    protected Vector3 getFlightGoal() {
        if (this.drift == null || --this.driftTime <= 0 || this.distanceSquared(this.drift) < 4) {
            this.drift = this.chooseSpot();
            this.driftTime = 200;
        }
        return this.drift;
    }

    @Override
    protected double getPace() {
        return 0.5;
    }

    @Override
    public Item[] getDrops() {
        List<Item> drops = new ArrayList<>();

        drops.add(Item.get(Item.GUNPOWDER, 0, Utils.rand(0, 2)));
        drops.add(Item.get(Item.GHAST_TEAR, 0, Utils.rand(0, 1)));

        return drops.toArray(Item.EMPTY_ARRAY);
    }

    @Override
    public int getKillExperience() {
        return 5;
    }

    @Override
    public void kill() {
        if (this.isAlive()) {
            super.kill();

            if (this.getLastDamageCause() instanceof EntityDamageByChildEntityEvent && ((EntityDamageByChildEntityEvent) this.getLastDamageCause()).getDamager() == this) {
                Entity damager = ((EntityDamageByChildEntityEvent) this.getLastDamageCause()).getChild();
                if (damager instanceof EntityGhastFireBall && ((EntityGhastFireBall) damager).directionChanged != null) {
                    ((EntityGhastFireBall) damager).directionChanged.awardAchievement("ghast");
                }
            }
        }
    }
}
