package cn.nukkit.entity.mob;

import cn.nukkit.entity.Entity;
import cn.nukkit.entity.EntityArthropod;
import cn.nukkit.level.format.FullChunk;
import cn.nukkit.nbt.tag.CompoundTag;
import cn.nukkit.potion.Effect;

public class EntitySilverfish extends EntityWalkingMob implements EntityArthropod {

    public static final int NETWORK_ID = 39;

    public EntitySilverfish(FullChunk chunk, CompoundTag nbt) {
        super(chunk, nbt);
    }

    @Override
    public int getNetworkId() {
        return NETWORK_ID;
    }

    @Override
    public float getWidth() {
        return 0.4f;
    }

    @Override
    public float getHeight() {
        return 0.3f;
    }

    @Override
    public void initEntity() {
        this.setMaxHealth(8);

        super.initEntity();

        this.setDamage(new int[] { 0, 1, 1, 1 });
    }

    @Override
    public void attackEntity(Entity player) {
        if (this.attackDelay > 23 && this.canReach(player)) {
            this.hit(player);
        }
    }

    @Override
    public int getKillExperience() {
        return 5;
    }

    @Override
    public boolean canBeAffected(int effectId) {
        return effectId != Effect.INFESTED && super.canBeAffected(effectId);
    }
}
