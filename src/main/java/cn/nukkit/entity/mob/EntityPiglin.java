package cn.nukkit.entity.mob;

import cn.nukkit.Player;
import cn.nukkit.entity.Entity;
import cn.nukkit.entity.EntityCreature;
import cn.nukkit.event.entity.EntityDamageByEntityEvent;
import cn.nukkit.event.entity.EntityDamageEvent;
import cn.nukkit.inventory.PlayerInventory;
import cn.nukkit.item.Item;
import cn.nukkit.level.format.FullChunk;
import cn.nukkit.nbt.tag.CompoundTag;
import cn.nukkit.network.protocol.LevelSoundEventPacket;
import cn.nukkit.network.protocol.MobEquipmentPacket;

/**
 * @author Erik Miller | EinBexiii
 */
public class EntityPiglin extends EntityWalkingMob {

    public final static int NETWORK_ID = 123;

    private int angry;

    @Override
    public int getNetworkId() {
        return NETWORK_ID;
    }

    public EntityPiglin(FullChunk chunk, CompoundTag nbt) {
        super(chunk, nbt);
    }

    @Override
    public int getKillExperience() {
        return 5;
    }

    @Override
    protected void initEntity() {
        this.setMaxHealth(16);

        super.initEntity();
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
    public void attackEntity(Entity player) {
        if (this.attackDelay <= 60 || this.distanceSquared(player) > 100) {
            return;
        }
        this.attackDelay = 0;
        this.shootArrow(player, 1.5, LevelSoundEventPacket.SOUND_CROSSBOW_SHOOT, arrow -> arrow.namedTag.putDouble("damage", 4));
    }

    public boolean isAngry() {
        return this.angry > 0;
    }

    public void setAngry(int val) {
        this.angry = val;
        this.setDataFlag(DATA_FLAGS, DATA_FLAG_CHARGED, val > 0 || this.followTarget != null);
    }

    private static boolean isWearingGold(Player p) {
        PlayerInventory i = p.getInventory();
        if (i == null) {
            return false;
        }
        return i.getHelmetFast().getId() == Item.GOLD_HELMET || i.getChestplateFast().getId() == Item.GOLD_CHESTPLATE || i.getLeggingsFast().getId() == Item.GOLD_LEGGINGS || i.getBootsFast().getId() == Item.GOLD_BOOTS;
    }

    @Override
    public boolean attack(EntityDamageEvent ev) {
        super.attack(ev);

        if (!ev.isCancelled() && ev instanceof EntityDamageByEntityEvent event && event.getDamager() instanceof Player player
                && this.canRetaliate(player)) {
            this.setAngry(600);
            this.forEachNearby(EntityPiglin.class, 16, piglin -> {
                piglin.setAngry(600);
                piglin.setTarget(player);
            });
        }

        return true;
    }

    @Override
    public boolean targetOption(EntityCreature creature, double distance) {
        return (!(creature instanceof Player player) || this.isAngry() || !isWearingGold(player))
                && super.targetOption(creature, distance);
    }

    @Override
    protected void onTargetChanged(Entity target) {
        this.setDataFlag(DATA_FLAGS, DATA_FLAG_CHARGED, target != null);
        // 先装填弩。 Loads the crossbow first.
        this.attackDelay = Math.min(this.attackDelay, 35);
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
    public boolean entityBaseTick(int tickDiff) {
        if (this.angry > 0) {
            if (this.angry == 1) {
                this.setAngry(0); // Reset flag
            } else {
                this.angry--;
            }
        }

        return super.entityBaseTick(tickDiff);
    }
}
