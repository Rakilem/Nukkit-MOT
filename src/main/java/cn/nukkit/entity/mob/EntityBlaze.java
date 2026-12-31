package cn.nukkit.entity.mob;

import cn.nukkit.Player;
import cn.nukkit.entity.Entity;
import cn.nukkit.entity.EntityCreature;
import cn.nukkit.entity.projectile.EntityProjectile;
import cn.nukkit.item.Item;
import cn.nukkit.level.format.FullChunk;
import cn.nukkit.math.Vector3;
import cn.nukkit.nbt.tag.CompoundTag;
import cn.nukkit.network.protocol.LevelEventPacket;
import cn.nukkit.utils.Utils;

public class EntityBlaze extends EntityFlyingMob {

    public static final int NETWORK_ID = 43;

    private int fireball;

    public EntityBlaze(FullChunk chunk, CompoundTag nbt) {
        super(chunk, nbt);
    }

    @Override
    public int getNetworkId() {
        return NETWORK_ID;
    }

    @Override
    public float getWidth() {
        return 0.6f;
    }

    @Override
    public float getHeight() {
        return 1.8f;
    }

    @Override
    public void initEntity() {
        this.setMaxHealth(20);

        super.initEntity();

        this.fireProof = true;
        this.setDamage(new int[] { 0, 4, 6, 9 });
    }

    @Override
    public boolean targetOption(EntityCreature creature, double distance) {
        return creature instanceof Player && super.targetOption(creature, distance);
    }

    @Override
    public void attackEntity(Entity player) {
        if (this.attackDelay > 23 && this.fireball == 0 && this.canReach(player)) {
            this.hit(player);
            return;
        }
        if (this.attackDelay == 60 && this.fireball == 0) {
            this.setDataFlag(DATA_FLAGS, DATA_FLAG_CHARGED, true);
        }
        // 充能后连续发射三发。 Three shots in a row once it is charged.
        if (this.attackDelay <= (this.fireball > 0 ? 6 : 80) || this.distanceSquared(player) > 1024) {
            return;
        }
        this.attackDelay = 0;
        if (++this.fireball == 3) {
            this.fireball = 0;
            this.setDataFlag(DATA_FLAGS, DATA_FLAG_CHARGED, false);
        }
        EntityProjectile projectile = this.aimProjectile("SmallFireBall", player, 1.2, 0.05);
        if (projectile != null && this.launch(projectile)) {
            this.level.addLevelEvent(this, LevelEventPacket.EVENT_SOUND_BLAZE_SHOOT);
        }
    }

    @Override
    protected void onTargetChanged(Entity target) {
        this.fireball = 0;
        this.attackDelay = Math.min(this.attackDelay, 40);
        this.setDataFlag(DATA_FLAGS, DATA_FLAG_CHARGED, false);
    }

    @Override
    protected boolean landsToRest() {
        return true;
    }

    /** 攻击时升到目标上方并保持距离。 Rises above its target and keeps a distance while it attacks. */
    @Override
    protected Vector3 getFlightGoal() {
        if (this.followTarget == null) {
            return super.getFlightGoal();
        }
        double dx = this.x - this.followTarget.x, dz = this.z - this.followTarget.z;
        double distance = Math.max(0.1, Math.sqrt(dx * dx + dz * dz));
        double wanted = this.isInSight() ? Math.max(4, Math.min(12, distance)) : 1;
        return new Vector3(this.followTarget.x + dx / distance * wanted, this.followTarget.y + 1.5
                + Math.sin(this.age * 0.05), this.followTarget.z + dz / distance * wanted);
    }

    @Override
    public Item[] getDrops() {
        return new Item[]{Item.get(Item.BLAZE_ROD, 0, Utils.rand(0, 1))};
    }

    @Override
    public int getKillExperience() {
        return 10;
    }

    @Override
    public int getFrostbiteInjury() {
        return 5;
    }
}
