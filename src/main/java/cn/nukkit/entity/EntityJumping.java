package cn.nukkit.entity;

import cn.nukkit.level.format.FullChunk;
import cn.nukkit.nbt.tag.CompoundTag;

/**
 * 跳跃前进的实体，只在空中移动。
 * <p>
 * Entities that move in hops. They stand still between two hops and only travel through the air.
 */
public abstract class EntityJumping extends EntityWalking {

    private int hopDelay;
    /** 空中的速度倍率，弥补停在地上的时间。 Pace in the air that makes up for the time on the ground. */
    private double airPace = 1;

    public EntityJumping(FullChunk chunk, CompoundTag nbt) {
        super(chunk, nbt);
    }

    /** 两次跳跃之间的刻数。 Ticks on the ground between two hops. */
    protected int getHopDelay() {
        return 8;
    }

    /** 跳跃力度，以重力为单位。 Strength of a hop in multiples of the gravity. */
    protected double getHopStrength() {
        return 3;
    }

    @Override
    protected boolean checkJump(double dx, double dz) {
        return this.checkJump();
    }

    /**
     * 决定本刻是否起跳。
     * <p>
     * Decides whether to hop in this tick.
     *
     * @return 本刻的竖直速度已经确定 whether the vertical motion of this tick is settled
     */
    protected boolean checkJump() {
        double dx = this.motionX, dz = this.motionZ;
        if (super.checkJump(dx, dz)) {
            return true;
        }
        if (!this.onGround || dx == 0 && dz == 0) {
            return false;
        }
        if (this.hopDelay > 0) {
            this.hopDelay--;
            return false;
        }
        this.hopDelay = this.getHopDelay();
        double airTime = 2 * this.getHopStrength() + 1;
        this.airPace = Math.min(3, (airTime + this.hopDelay) / airTime);
        this.motionY = this.getGravity() * this.getHopStrength();
        return true;
    }

    @Override
    protected double getStride(boolean jumping) {
        if (this.canSwimIn(this.level.getBlockIdAt(this.chunk, this.getFloorX(), this.getFloorY(), this.getFloorZ()))) {
            return 1;
        }
        return this.onGround && !jumping ? 0 : this.airPace;
    }
}
