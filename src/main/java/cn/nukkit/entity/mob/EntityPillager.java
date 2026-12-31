package cn.nukkit.entity.mob;

import cn.nukkit.Player;
import cn.nukkit.entity.Entity;
import cn.nukkit.item.Item;
import cn.nukkit.level.format.FullChunk;
import cn.nukkit.nbt.tag.CompoundTag;
import cn.nukkit.network.protocol.LevelSoundEventPacket;
import cn.nukkit.network.protocol.MobEquipmentPacket;
import cn.nukkit.utils.Utils;

import java.util.ArrayList;
import java.util.List;

public class EntityPillager extends EntityWalkingMob {

    public static final int NETWORK_ID = 114;

    public EntityPillager(FullChunk chunk, CompoundTag nbt) {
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
        return 1.95f;
    }

    @Override
    public void initEntity() {
        this.setMaxHealth(24);

        super.initEntity();

        //this.setDamage(new int[] { 0, 4, 4, 5 });
    }

    @Override
    public void attackEntity(Entity player) {
        if (this.attackDelay <= 60 || this.distanceSquared(player) > 100) {
            return;
        }
        this.attackDelay = 0;
        this.shootArrow(player, 1.5, LevelSoundEventPacket.SOUND_CROSSBOW_SHOOT, arrow -> arrow.namedTag.putDouble("damage", 4));
    }

    @Override
    public Item[] getDrops() {
        List<Item> drops = new ArrayList<>();

        drops.add(Item.get(Item.ARROW, 0, Utils.rand(0, 2)));

        if (Utils.rand(1, 12) == 1) {
            drops.add(Item.get(Item.CROSSBOW, Utils.rand(300, 380), Utils.rand(0, 1)));
        }

        return drops.toArray(Item.EMPTY_ARRAY);
    }

    @Override
    public int getKillExperience() {
        return 5;
    }

    @Override
    public void spawnTo(Player player) {
        super.spawnTo(player);

        MobEquipmentPacket pk = new MobEquipmentPacket();
        pk.eid = this.getId();
        pk.item = Item.get(Item.CROSSBOW, 0, 1);
        pk.hotbarSlot = 0;
        player.dataPacket(pk);
    }

    @Override
    public int nearbyDistanceMultiplier() {
        return 20;
    }

    @Override
    protected void onTargetChanged(Entity target) {
        this.setDataFlag(DATA_FLAGS, DATA_FLAG_CHARGED, target != null);
        // 先装填弩。 Loads the crossbow first.
        this.attackDelay = Math.min(this.attackDelay, 35);
    }
}