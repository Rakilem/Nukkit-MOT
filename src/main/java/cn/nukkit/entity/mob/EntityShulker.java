package cn.nukkit.entity.mob;

import cn.nukkit.entity.Entity;
import cn.nukkit.entity.projectile.EntityProjectile;
import cn.nukkit.event.entity.EntityDamageEvent;
import cn.nukkit.item.Item;
import cn.nukkit.level.Sound;
import cn.nukkit.level.format.FullChunk;
import cn.nukkit.level.sound.EndermanTeleportSound;
import cn.nukkit.nbt.tag.CompoundTag;
import cn.nukkit.utils.Utils;

public class EntityShulker extends EntityWalkingMob {

    public static final int NETWORK_ID = 54;

    public EntityShulker(FullChunk chunk, CompoundTag nbt) {
        super(chunk, nbt);
    }

    @Override
    public int getNetworkId() {
        return NETWORK_ID;
    }

    @Override
    public float getWidth() {
        return 1f;
    }

    @Override
    public float getHeight() {
        return 1f;
    }
    
    @Override
    protected void initEntity() {
        this.setMaxHealth(15);

        super.initEntity();

        this.fireProof = true;
        this.noFallDamage = true;
        this.setDamage(Utils.getEmptyDamageArray());

        if (this.namedTag.contains("Color")) {
            this.dataProperties.putInt(DATA_VARIANT, this.namedTag.getByte("Color"));
        } else {
            this.dataProperties.putInt(DATA_VARIANT, 16);
        }
    }

    @Override
    public void attackEntity(Entity player) {
        if (this.attackDelay > 40 && Utils.rand(1, 20) == 1 && this.distanceSquared(player) <= 225) {
            this.attackDelay = 0;
            EntityProjectile bullet = this.aimProjectile("ShulkerBullet", player, 0.25, 0.02);
            if (bullet != null && this.launch(bullet)) {
                this.level.addSoundToViewers(this, Sound.MOB_SHULKER_SHOOT);
            }
        }
    }

    @Override
    public boolean attack(EntityDamageEvent ev) {
        super.attack(ev);

        if (!ev.isCancelled()) {
            if (Utils.rand(1, 10) == 1) {
                this.level.addSound(new EndermanTeleportSound(this));
                this.move(Utils.rand(-10, 10), 0, Utils.rand(-10, 10));
            }
        }

        return true;
    }

    @Override
    public Item[] getDrops() {
        return new Item[]{Item.get(Item.SHULKER_SHELL, 0, Utils.rand(0, 1))};
    }

    @Override
    public int getKillExperience() {
        return 5;
    }

    @Override
    public void knockBack(Entity attacker, double damage, double x, double z, double base) {
    }
}
