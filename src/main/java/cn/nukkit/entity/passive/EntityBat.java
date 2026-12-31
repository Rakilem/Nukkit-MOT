package cn.nukkit.entity.passive;

import cn.nukkit.Player;
import cn.nukkit.block.Block;
import cn.nukkit.event.entity.EntityDamageEvent;
import cn.nukkit.level.format.FullChunk;
import cn.nukkit.math.NukkitMath;
import cn.nukkit.math.Vector3;
import cn.nukkit.nbt.tag.CompoundTag;
import cn.nukkit.utils.Utils;

public class EntityBat extends EntityFlyingAnimal {

    public static final int NETWORK_ID = 19;

    private boolean hanging;

    public EntityBat(FullChunk chunk, CompoundTag nbt) {
        super(chunk, nbt);
    }

    @Override
    public int getNetworkId() {
        return NETWORK_ID;
    }

    @Override
    public float getWidth() {
        return 0.5f;
    }

    @Override
    public float getHeight() {
        return 0.9f;
    }

    @Override
    protected int getRestTime() {
        return 0;
    }

    @Override
    protected int getMaxAltitude() {
        return 6;
    }

    /** 倒挂在天花板下，有人靠近才飞走。 Hangs from a ceiling until somebody comes close. */
    @Override
    protected Vector3 getFlightGoal() {
        if (this.hanging) {
            if (this.age % 10 == 0 && (!this.hasCeiling() || this.isDisturbed())) {
                this.setHanging(false);
            }
            return null;
        }
        if (Utils.rand(1, 20) == 1 && this.hasCeiling() && !this.isDisturbed()) {
            this.setHanging(true);
            this.motionX = this.motionY = this.motionZ = 0;
            return null;
        }
        return super.getFlightGoal();
    }

    /** 时常飞到天花板下找地方倒挂。 Often heads for a place to hang from a ceiling. */
    @Override
    protected Vector3 chooseSpot() {
        Vector3 spot = super.chooseSpot();
        if (spot == null || Utils.rand(1, 3) != 1) {
            return spot;
        }
        FullChunk chunk = this.level.getChunkIfLoaded(spot.getChunkX(), spot.getChunkZ());
        for (int y = spot.getFloorY() + 1; y <= spot.getFloorY() + 6; y++) {
            if (Block.isBlockSolidById(this.level.getBlockIdAt(chunk, spot.getFloorX(), y, spot.getFloorZ()))) {
                spot.y = y - this.getHeight() - 0.05;
                break;
            }
        }
        return spot;
    }

    private boolean hasCeiling() {
        return Block.isBlockSolidById(this.level.getBlockIdAt(this.chunk, this.getFloorX(),
                NukkitMath.floorDouble(this.y + this.getHeight() + 0.3), this.getFloorZ()));
    }

    private boolean isDisturbed() {
        for (Player player : playersOf(this.level)) {
            if (this.distanceSquared(player) < 16 && !player.isSpectator()) {
                return true;
            }
        }
        return false;
    }

    private void setHanging(boolean hanging) {
        this.hanging = hanging;
        this.setDataFlag(DATA_FLAGS, DATA_FLAG_RESTING, hanging);
    }

    @Override
    public boolean attack(EntityDamageEvent source) {
        this.setHanging(false);
        return super.attack(source);
    }

    @Override
    public void initEntity() {
        this.setMaxHealth(6);

        super.initEntity();
    }

    @Override
    public int getKillExperience() {
        return 0;
    }
}
