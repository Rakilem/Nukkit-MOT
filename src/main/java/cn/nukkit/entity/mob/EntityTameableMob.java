package cn.nukkit.entity.mob;

import cn.nukkit.Player;
import cn.nukkit.entity.Entity;
import cn.nukkit.entity.EntityCreature;
import cn.nukkit.entity.EntityTameable;
import cn.nukkit.entity.data.LongEntityData;
import cn.nukkit.level.format.FullChunk;
import cn.nukkit.math.Vector3;
import cn.nukkit.nbt.tag.CompoundTag;

public abstract class EntityTameableMob extends EntityWalkingMob implements EntityTameable {

    private static final double PET_RANGE = 16;

    private Player owner = null;

    private String ownerUUID = "";

    private boolean sitting;

    public EntityTameableMob(FullChunk chunk, CompoundTag nbt) {
        super(chunk, nbt);
    }

    @Override
    protected void initEntity() {
        super.initEntity();

        if (this.namedTag != null) {
            String ownerName = namedTag.getString(NAMED_TAG_OWNER);
            if (ownerName != null && !ownerName.isEmpty()) {
                Player player = this.getServer().getPlayerExact(ownerName);
                if (player != null) {
                    this.setOwner(player);
                }
                this.setSitting(namedTag.getBoolean(NAMED_TAG_SITTING));
                this.pitch = 0.0;
            }
        }
    }

    @Override
    public void saveNBT() {
        super.saveNBT();
        namedTag.putBoolean(NAMED_TAG_SITTING, this.sitting);
        if (this.owner != null) {
            namedTag.putString(NAMED_TAG_OWNER, this.owner.getName());
            namedTag.putString(NAMED_TAG_OWNER_UUID, owner.getUniqueId().toString());
        }
    }

    @Override
    public Player getOwner() {
        this.checkOwner();
        return this.owner;
    }

    @Override
    public boolean hasOwner() {
        return hasOwner(true);
    }

    public boolean hasOwner(boolean checkOnline) {
        if (checkOnline) {
            this.checkOwner();
            return this.owner != null;
        }

        if (this.namedTag != null) {
            String ownerName = namedTag.getString(NAMED_TAG_OWNER);
            return ownerName != null && !ownerName.isEmpty();
        }

        return false;
    }

    @Override
    public void setOwner(Player player) {
        this.owner = player;
        this.setDataProperty(new LongEntityData(DATA_OWNER_EID, player.getId()));
        this.setTamed(true);
    }

    @Override
    public boolean isSitting() {
        return this.sitting;
    }

    @Override
    public void setSitting(boolean sit) {
        this.sitting = sit;
        this.setDataFlag(DATA_FLAGS, DATA_FLAG_SITTING, sit);
    }

    public void setTamed(boolean tamed) {
        this.setDataFlag(DATA_FLAGS, DATA_FLAG_TAMED, tamed);
    }

    @Override
    public String getOwnerUUID() {
        return this.ownerUUID;
    }

    @Override
    public void setOwnerUUID(String ownerUUID) {
        this.ownerUUID = ownerUUID;
    }

    @Override
    public Vector3 updateMove(int tickDiff) {
        if (this.sitting) {
            return this.target;
        }

        return super.updateMove(tickDiff);
    }

    /**
     * 主人受伤或出手打人时，附近的宠物会来帮忙。
     * <p>
     * Pets nearby help when their owner is hurt or attacks something.
     */
    public static void rallyPets(Entity victim, Entity attacker) {
        if (victim.level != attacker.level) {
            return;
        }
        if (victim instanceof Player owner) {
            helpOwner(owner, attacker);
        }
        if (attacker instanceof Player owner) {
            helpOwner(owner, victim);
        }
    }

    private static void helpOwner(Player owner, Entity enemy) {
        if (enemy == owner || !(enemy instanceof EntityCreature creature) || owner.level == null || owner.boundingBox == null) {
            return;
        }
        for (Entity entity : owner.level.getNearbyEntities(owner.boundingBox.grow(PET_RANGE, PET_RANGE, PET_RANGE), owner, false)) {
            if (entity instanceof EntityTameableMob pet && pet != enemy && !pet.isSitting() && pet.getOwner() == owner) {
                pet.defendOwner(creature);
            }
        }
    }

    /** 攻击主人的敌人。 Turns against an enemy of the owner. */
    protected void defendOwner(EntityCreature enemy) {
    }

    /**
     * If the owner is online, set owner properly
     */
    public void checkOwner() {
        if (this.namedTag == null) return;

        if (this.owner == null || !owner.isOnline()) {
            String ownerName = namedTag.getString(NAMED_TAG_OWNER);
            if (ownerName != null && !ownerName.isEmpty()) {
                Player player = this.getServer().getPlayerExact(ownerName);
                if (player != null) {
                    this.setOwner(player);
                }
            }
        }
    }
}
