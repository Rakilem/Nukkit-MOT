package cn.nukkit.entity.mob;

import cn.nukkit.Player;
import cn.nukkit.block.Block;
import cn.nukkit.entity.Entity;
import cn.nukkit.entity.EntityCreature;
import cn.nukkit.entity.passive.EntityIronGolem;
import cn.nukkit.entity.projectile.EntityProjectile;
import cn.nukkit.item.Item;
import cn.nukkit.level.LineOfSight;
import cn.nukkit.level.format.FullChunk;
import cn.nukkit.math.NukkitMath;
import cn.nukkit.math.Vector3;
import cn.nukkit.nbt.tag.CompoundTag;
import cn.nukkit.utils.Utils;

import java.util.ArrayList;
import java.util.List;

public class EntityBreeze extends EntityFlyingMob {

    public static final int NETWORK_ID = 140;

    /** 每刻行走的距离。 Blocks per tick while walking. */
    private static final double WALK_STEP = 0.0882;

    private int jumpAt;

    public EntityBreeze(FullChunk chunk, CompoundTag nbt) {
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
        return 1.77f;
    }

    @Override
    public void initEntity() {
        this.setMaxHealth(30);

        super.initEntity();
    }

    @Override
    public boolean targetOption(EntityCreature creature, double distance) {
        return (creature instanceof Player || creature instanceof EntityIronGolem) && super.targetOption(creature, distance);
    }

    @Override
    public void attackEntity(Entity target) {
        if (this.attackDelay > 40 && this.distanceSquared(target) <= 256) {
            this.attackDelay = 0;
            EntityProjectile windCharge = this.aimProjectile("BreezeWindCharge", target, 1.2, 0.03);
            if (windCharge != null) {
                this.launch(windCharge);
            }
        }
    }

    @Override
    public Vector3 updateMove(int tickDiff) {
        if (this.isKnockback()) {
            this.motionY -= this.getGravity();
        }
        return super.updateMove(tickDiff);
    }

    /** 目标周围可以落脚的位置，没有时为目标本身。 A place to land around the target, or the target itself. */
    private Vector3 chooseLanding() {
        Vector3 above = new Vector3(this.x, this.y + this.getHeight() + 1, this.z);
        for (int i = 0; i < 10; i++) {
            double angle = Utils.rand(-Math.PI, Math.PI), distance = Utils.rand(4.0, 8.0);
            double x = this.followTarget.x + Math.cos(angle) * distance, z = this.followTarget.z + Math.sin(angle) * distance;
            FullChunk chunk = this.level.getChunkIfLoaded(NukkitMath.floorDouble(x) >> 4, NukkitMath.floorDouble(z) >> 4);
            for (int y = this.followTarget.getFloorY() + 2; chunk != null && y > this.followTarget.getFloorY() - 4; y--) {
                if (this.isSolid(chunk, x, y, z) || !this.isSolid(chunk, x, y - 1, z)) {
                    continue;
                }
                if (!this.isSolid(chunk, x, y + 1, z)
                        && LineOfSight.isClear(this.level, above, new Vector3(x, y + this.getHeight() + 1, z))) {
                    return new Vector3(x, y, z);
                }
                break;
            }
        }
        return this.followTarget;
    }

    private boolean isSolid(FullChunk chunk, double x, int y, double z) {
        return this.level.isYInRange(y)
                && Block.isBlockSolidById(chunk.getBlockId(NukkitMath.floorDouble(x) & 15, y, NukkitMath.floorDouble(z) & 15));
    }

    /** 在地面上行走，战斗时绕着目标大跳。 Walks on the ground and makes high jumps around its target in combat. */
    @Override
    protected void fly(Vector3 goal) {
        if (!this.onGround) {
            this.motionY -= this.getGravity();
            return;
        }
        if (this.followTarget == null) {
            this.walk(goal);
            return;
        }
        this.motionX = 0;
        this.motionY = -this.getGravity();
        this.motionZ = 0;
        if (this.jumpAt == 0) {
            this.jumpAt = this.age + Utils.rand(20, 40);
        } else if (this.age >= this.jumpAt || this.age < this.jumpAt - 40) {
            this.jumpAt = 0;
            this.jumpTo(this.chooseLanding());
        }
    }

    private void walk(Vector3 goal) {
        double dx = goal == null ? 0 : goal.x - this.x, dz = goal == null ? 0 : goal.z - this.z;
        double distance = Math.sqrt(dx * dx + dz * dz);
        double speed = distance < 0.5 ? 0 : Math.min(this.getSpeed() * WALK_STEP, distance) / distance;
        this.motionX = dx * speed;
        this.motionY = this.isCollidedHorizontally ? this.getGravity() * 5 : -this.getGravity();
        this.motionZ = dz * speed;
        if (speed > 0) {
            this.turnTowards(Math.toDegrees(-Math.atan2(dx, dz)));
        }
    }

    /** 按抛物线跳到指定位置。 Jumps to a place in a parabola. */
    private void jumpTo(Vector3 place) {
        double dx = place.x - this.x, dz = place.z - this.z;
        double ticks = Math.max(16, Math.min(28, 12 + Math.sqrt(dx * dx + dz * dz)));
        this.motionX = dx / ticks;
        this.motionY = (place.y - this.y) / ticks + this.getGravity() * (ticks - 1) / 2;
        this.motionZ = dz / ticks;
        this.onGround = false;
    }

    @Override
    public Item[] getDrops() {
        List<Item> drops = new ArrayList<>();
        Item breezeRod = Item.fromString(Item.BREEZE_ROD);
        breezeRod.setCount(Utils.rand(1, 2));
        drops.add(breezeRod);
        return drops.toArray(Item.EMPTY_ARRAY);
    }

    @Override
    public int getKillExperience() {
        return 10;
    }

}
