package cn.nukkit.entity.mob;

import cn.nukkit.Player;
import cn.nukkit.entity.Entity;
import cn.nukkit.entity.EntitySmite;
import cn.nukkit.entity.data.LongEntityData;
import cn.nukkit.entity.projectile.EntityArrow;
import cn.nukkit.event.entity.EntityDamageByChildEntityEvent;
import cn.nukkit.item.Item;
import cn.nukkit.item.ItemBow;
import cn.nukkit.level.format.FullChunk;
import cn.nukkit.math.Vector2;
import cn.nukkit.nbt.tag.CompoundTag;
import cn.nukkit.network.protocol.LevelSoundEventPacket;
import cn.nukkit.network.protocol.MobArmorEquipmentPacket;
import cn.nukkit.network.protocol.MobEquipmentPacket;
import cn.nukkit.utils.Utils;

import java.util.ArrayList;
import java.util.List;

public class EntitySkeleton extends EntityWalkingMob implements EntitySmite {

    public static final int NETWORK_ID = 34;

    protected static final double ARROW_SPEED = 1.3;
    protected static final double SHOOTING_RANGE_SQUARED = 225;

    private boolean hasPumpkin;

    public EntitySkeleton(FullChunk chunk, CompoundTag nbt) {
        super(chunk, nbt);
    }

    @Override
    public void initEntity() {
        this.setMaxHealth(20);

        super.initEntity();

        if (java.time.LocalDate.now().toString().contains("-10-31") && Utils.rand(0, 10) < 2) {
            this.hasPumpkin = true;
        }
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
        return 1.99f;
    }

    @Override
    public void attackEntity(Entity player) {
        if (this.attackDelay <= this.shootInterval() || this.distanceSquared(player) > SHOOTING_RANGE_SQUARED) {
            return;
        }
        this.attackDelay = 0;
        this.shootArrow(player, ARROW_SPEED, LevelSoundEventPacket.SOUND_BOW, this::tipArrow);
    }

    /** 两次射击之间的刻数。 Ticks between two shots. */
    protected int shootInterval() {
        return this.server.getDifficulty() > 2 ? 40 : 60;
    }

    /** 为箭附加效果。 Adds an effect to the arrow. */
    protected void tipArrow(EntityArrow arrow) {
    }

    @Override
    protected void onTargetChanged(Entity target) {
        this.setDataProperty(new LongEntityData(DATA_TARGET_EID, target == null ? 0 : target.getId()));
        // 先拉弓再射出第一箭。 Draws the bow before the first shot.
        this.attackDelay = Math.min(this.attackDelay, this.shootInterval() - 20);
    }

    @Override
    public void spawnTo(Player player) {
        super.spawnTo(player);

        MobEquipmentPacket pk = new MobEquipmentPacket();
        pk.eid = this.getId();
        pk.item = new ItemBow();
        pk.hotbarSlot = 0;
        player.dataPacket(pk);

        if (this.hasPumpkin) {
            MobArmorEquipmentPacket pk2 = new MobArmorEquipmentPacket();
            pk2.eid = this.getId();
            pk2.slots[0] = Item.get(Item.PUMPKIN);
            player.dataPacket(pk2);
        }
    }

    @Override
    public boolean entityBaseTick(int tickDiff) {
        boolean hasUpdate;

        if (getServer().getDifficulty() == 0) {
            this.close();
            return true;
        }

        hasUpdate = super.entityBaseTick(tickDiff);

        if (!this.closed && level.shouldMobBurn(this)) {
            this.setOnFire(100);
        }

        return hasUpdate;
    }

    @Override
    public Item[] getDrops() {
        List<Item> drops = new ArrayList<>();

        drops.add(Item.get(Item.BONE, 0, Utils.rand(0, 2)));
        drops.add(Item.get(Item.ARROW, 0, Utils.rand(0, 2)));

        return drops.toArray(Item.EMPTY_ARRAY);
    }

    @Override
    public int getKillExperience() {
        return 5;
    }

    @Override
    public int nearbyDistanceMultiplier() {
        return 10;
    }

    @Override
    public void kill() {
        if (!this.isAlive()) {
            return;
        }

        super.kill();

        if (this.lastDamageCause instanceof EntityDamageByChildEntityEvent) {
            Entity damager;
            if (((EntityDamageByChildEntityEvent) this.lastDamageCause).getChild() instanceof EntityArrow && (damager = ((EntityDamageByChildEntityEvent) this.lastDamageCause).getDamager()) instanceof Player) {
                if (new Vector2(this.x, this.z).distance(new Vector2(damager.x, damager.z)) >= 50) {
                    ((Player) damager).awardAchievement("snipeSkeleton");
                }
            }
        }
    }

    @Override
    public boolean canFreeze() {
        return false;
    }
}
