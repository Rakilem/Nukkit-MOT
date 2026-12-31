package cn.nukkit.entity.mob;

import cn.nukkit.Player;
import cn.nukkit.block.BlockID;
import cn.nukkit.blockentity.BlockEntity;
import cn.nukkit.blockentity.BlockEntityCreakingHeart;
import cn.nukkit.entity.Entity;
import cn.nukkit.entity.EntityCreature;
import cn.nukkit.event.entity.EntityDamageEvent;
import cn.nukkit.event.entity.EntityDamageEvent.DamageCause;
import cn.nukkit.level.format.FullChunk;
import cn.nukkit.math.Vector3;
import cn.nukkit.nbt.tag.CompoundTag;

public class EntityCreaking extends EntityWalkingMob {

    public static final int NETWORK_ID = 146;

    private static final String TAG_HEART_X = "CreakingHeartX";
    private static final String TAG_HEART_Y = "CreakingHeartY";
    private static final String TAG_HEART_Z = "CreakingHeartZ";

    private static final int WAKE_RANGE = 12;
    private static final int SIGHT_RANGE = 24;

    /** 被看到之后才会追杀玩家。 Hunts players only after somebody looked at it. */
    private boolean awake;
    private boolean frozen;

    private BlockEntityCreakingHeart creakingHeart;
    private int heartX, heartY, heartZ;

    public EntityCreaking(FullChunk chunk, CompoundTag nbt) {
        super(chunk, nbt);
    }

    @Override
    public void initEntity() {
        this.setMaxHealth(1);
        super.initEntity();
        this.setDamage(new int[] { 0, 2, 3, 4 });

        if (this.namedTag.contains(TAG_HEART_X)) {
            this.heartX = this.namedTag.getInt(TAG_HEART_X);
            this.heartY = this.namedTag.getInt(TAG_HEART_Y);
            this.heartZ = this.namedTag.getInt(TAG_HEART_Z);
        }
    }

    @Override
    public void saveNBT() {
        super.saveNBT();

        if (this.creakingHeart != null && !this.creakingHeart.closed) {
            this.namedTag.putInt(TAG_HEART_X, this.creakingHeart.getFloorX());
            this.namedTag.putInt(TAG_HEART_Y, this.creakingHeart.getFloorY());
            this.namedTag.putInt(TAG_HEART_Z, this.creakingHeart.getFloorZ());
        } else {
            this.namedTag.remove(TAG_HEART_X);
            this.namedTag.remove(TAG_HEART_Y);
            this.namedTag.remove(TAG_HEART_Z);
        }
    }

    @Override
    public int getNetworkId() {
        return NETWORK_ID;
    }

    @Override
    public float getWidth() {
        return 0.9f;
    }

    @Override
    public float getHeight() {
        return 2.7f;
    }

    @Override
    public int getKillExperience() {
        return 0;
    }

    @Override
    public boolean targetOption(EntityCreature creature, double distance) {
        return this.awake && creature instanceof Player && super.targetOption(creature, distance);
    }

    @Override
    public void attackEntity(Entity player) {
        if (this.attackDelay > 40 && !this.frozen && this.canReach(player)) {
            this.hit(player);
            this.playAttack();
        }
    }

    @Override
    protected void checkTarget() {
        this.frozen = this.isStaredAt();
        if (this.frozen) {
            this.stayTime = 2;
        } else {
            super.checkTarget();
        }
    }

    /**
     * 玩家在近处看它一眼就会唤醒它，之后只要有人盯着就一动不动。
     * <p>
     * A look from nearby wakes it up. From then on it does not move while somebody stares at it.
     */
    private boolean isStaredAt() {
        boolean alone = true;
        for (Player player : playersOf(this.level)) {
            double distance = this.distanceSquared(player);
            if (distance > SIGHT_RANGE * SIGHT_RANGE || !this.canBeStaredAtBy(player)) {
                continue;
            }
            alone = false;
            if (this.awake || distance < WAKE_RANGE * WAKE_RANGE) {
                // 视野 120 度内都算看着它。 Anywhere within a field of view of 120 degrees.
                if (this.isWatchedBy(player, 0.5 * Math.max(1, Math.sqrt(distance)))) {
                    this.awake = true;
                    return true;
                }
            }
        }
        this.awake &= !alone;
        return false;
    }

    private boolean canBeStaredAtBy(Player player) {
        return player.isAlive() && !player.closed && this.fears(player)
                && player.getInventory().getHelmetFast().getBlockId() != BlockID.CARVED_PUMPKIN;
    }

    @Override
    protected void updateGaze(boolean moving) {
        if (!this.frozen) {
            super.updateGaze(moving);
        }
    }

    @Override
    public boolean onUpdate(int currentTick) {
        // Orphan check every 40 ticks for Heart-linked Creakings
        if (currentTick % 40 == 0 && this.hasHeartPosition()) {
            BlockEntityCreakingHeart heart = this.getCreakingHeart();
            if (heart == null || heart.closed || !heart.isBlockEntityValid()) {
                this.kill();
            }
        }

        return super.onUpdate(currentTick);
    }

    @Override
    public boolean attack(EntityDamageEvent source) {
        // Heart-linked Creakings are immune to all damage except VOID and SUICIDE
        if (this.hasHeartPosition()) {
            DamageCause cause = source.getCause();
            if (cause != DamageCause.VOID && cause != DamageCause.SUICIDE) {
                return false;
            }
        }
        return super.attack(source);
    }

    @Override
    public boolean canDespawn() {
        return !this.hasHeartPosition() && !this.hasCustomName();
    }

    public void setCreakingHeart(BlockEntityCreakingHeart heart) {
        this.creakingHeart = heart;
        if (heart != null) {
            this.heartX = heart.getFloorX();
            this.heartY = heart.getFloorY();
            this.heartZ = heart.getFloorZ();
        }
    }

    public BlockEntityCreakingHeart getCreakingHeart() {
        if (this.creakingHeart != null && !this.creakingHeart.closed) {
            return this.creakingHeart;
        }

        // Lazy-resolve from persisted coordinates
        if (this.hasHeartPosition() && this.level.isChunkLoaded(this.heartX >> 4, this.heartZ >> 4)) {
            BlockEntity be = this.level.getBlockEntity(new Vector3(this.heartX, this.heartY, this.heartZ));
            if (be instanceof BlockEntityCreakingHeart heart && heart.isBlockEntityValid()) {
                this.creakingHeart = heart;
                return heart;
            }
        }

        return null;
    }

    private boolean hasHeartPosition() {
        return this.creakingHeart != null || this.namedTag.contains(TAG_HEART_X);
    }

    @Override
    public boolean canFreeze() {
        return false;
    }
}
