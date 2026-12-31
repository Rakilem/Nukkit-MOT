package cn.nukkit.entity.mob;

import cn.nukkit.Player;
import cn.nukkit.entity.Entity;
import cn.nukkit.item.ItemSwordIron;
import cn.nukkit.level.format.FullChunk;
import cn.nukkit.math.Vector3;
import cn.nukkit.nbt.tag.CompoundTag;
import cn.nukkit.network.protocol.MobEquipmentPacket;
import cn.nukkit.utils.Utils;

public class EntityVex extends EntityFlyingMob {

    public static final int NETWORK_ID = 105;

    private Vector3 retreat;
    private int retreatUntil;

    public EntityVex(FullChunk chunk, CompoundTag nbt) {
        super(chunk, nbt);
    }

    @Override
    public int getNetworkId() {
        return NETWORK_ID;
    }

    @Override
    public float getWidth() {
        return 0.8f;
    }

    @Override
    public float getHeight() {
        return 0.4f;
    }

    @Override
    public void initEntity() {
        this.setMaxHealth(14);

        super.initEntity();

        this.setDamage(new int[] { 0, 5, 9, 13 });
    }

    @Override
    public int getKillExperience() {
        return 3;
    }

    @Override
    public void attackEntity(Entity player) {
        if (this.attackDelay > 23 && this.canReach(player)) {
            this.hit(player);
            // 攻击后先飞开再冲过来。 Backs off before the next charge.
            this.retreat = new Vector3(this.x + Utils.rand(-4.0, 4.0), this.y + Utils.rand(2.0, 4.0), this.z + Utils.rand(-4.0, 4.0));
            this.retreatUntil = this.age + 20;
        }
    }

    @Override
    protected Vector3 getFlightGoal() {
        return this.followTarget != null && this.age < this.retreatUntil ? this.retreat : super.getFlightGoal();
    }

    @Override
    public void spawnTo(Player player) {
        super.spawnTo(player);

        MobEquipmentPacket pk = new MobEquipmentPacket();
        pk.eid = this.getId();
        pk.item = new ItemSwordIron();
        pk.hotbarSlot = 10;
        player.dataPacket(pk);
    }
}
