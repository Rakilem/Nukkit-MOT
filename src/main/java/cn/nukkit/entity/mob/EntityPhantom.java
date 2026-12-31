package cn.nukkit.entity.mob;

import cn.nukkit.entity.Entity;
import cn.nukkit.entity.EntitySmite;
import cn.nukkit.item.Item;
import cn.nukkit.level.format.FullChunk;
import cn.nukkit.math.Vector3;
import cn.nukkit.nbt.tag.CompoundTag;
import cn.nukkit.utils.Utils;

public class EntityPhantom extends EntityFlyingMob implements EntitySmite {

    public static final int NETWORK_ID = 58;

    private boolean swooping;
    private int nextTurn;
    private double circle;

    public EntityPhantom(FullChunk chunk, CompoundTag nbt) {
        super(chunk, nbt);
    }

    @Override
    public int getNetworkId() {
        return NETWORK_ID;
    }

    @Override
    public float getWidth() {
        return 0.9f;
    }

    @Override
    public float getHeight() {
        return 0.5f;
    }

    @Override
    public void initEntity() {
        this.setMaxHealth(20);

        super.initEntity();

        this.setDamage(new int[] { 0, 4, 6, 9 });
    }

    @Override
    public void attackEntity(Entity player) {
        if (this.swooping && this.attackDelay > 23 && this.canReach(player)) {
            this.hit(player);
            this.endSwoop();
        }
    }

    @Override
    protected int getMaxAltitude() {
        return 0;
    }

    @Override
    protected int getRestTime() {
        return 0;
    }

    /** 在目标上空盘旋，每隔一段时间俯冲一次。 Circles above the target and swoops down on it from time to time. */
    @Override
    protected Vector3 getFlightGoal() {
        if (this.followTarget == null) {
            this.swooping = false;
            return super.getFlightGoal();
        }
        if (this.age >= this.nextTurn) {
            if (this.swooping || !this.isInSight()) {
                this.endSwoop();
            } else {
                this.swooping = true;
                this.nextTurn = this.age + 100;
            }
        }
        if (this.swooping) {
            return this.levelWith(this.followTarget);
        }
        this.circle += 0.06;
        return new Vector3(this.followTarget.x + Math.cos(this.circle) * 10, this.followTarget.y + 12
                + Math.sin(this.circle * 0.7) * 3, this.followTarget.z + Math.sin(this.circle) * 10);
    }

    private void endSwoop() {
        this.swooping = false;
        this.nextTurn = this.age + Utils.rand(100, 200);
    }

    @Override
    protected double getPace() {
        return this.swooping ? 1.5 : 1;
    }

    @Override
    public Item[] getDrops() {
        return new Item[]{Item.get(Item.PHANTOM_MEMBRANE, 0, Utils.rand(0, 1))};
    }

    @Override
    public int getKillExperience() {
        return 5;
    }

    @Override
    public boolean entityBaseTick(int tickDiff) {
        boolean hasUpdate;

        if (getServer().getDifficulty() == 0) {
            this.close();
            return true;
        }

        hasUpdate = super.entityBaseTick(tickDiff);

        if (level.shouldMobBurn(this)) {
            this.setOnFire(100);
        }

        return hasUpdate;
    }

    @Override
    public boolean dropsOnNaturalDeath() {
        return false;
    }
}
