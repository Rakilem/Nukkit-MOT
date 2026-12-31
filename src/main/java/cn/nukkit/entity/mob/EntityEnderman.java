package cn.nukkit.entity.mob;

import cn.nukkit.Player;
import cn.nukkit.block.Block;
import cn.nukkit.block.BlockID;
import cn.nukkit.entity.Entity;
import cn.nukkit.entity.EntityCreature;
import cn.nukkit.event.entity.EntityDamageEvent;
import cn.nukkit.event.player.PlayerTeleportEvent;
import cn.nukkit.item.Item;
import cn.nukkit.level.Level;
import cn.nukkit.level.Location;
import cn.nukkit.level.Sound;
import cn.nukkit.level.biome.Biome;
import cn.nukkit.level.format.FullChunk;
import cn.nukkit.math.AxisAlignedBB;
import cn.nukkit.math.NukkitMath;
import cn.nukkit.math.Vector3;
import cn.nukkit.nbt.tag.CompoundTag;
import cn.nukkit.network.protocol.LevelSoundEventPacket;
import cn.nukkit.utils.Utils;

public class EntityEnderman extends EntityWalkingMob {

    public static final int NETWORK_ID = 38;

    private static final double STARE_TOLERANCE = 0.025;

    private int angry = 0;

    private boolean teleported;

    public EntityEnderman(FullChunk chunk, CompoundTag nbt) {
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
        return 2.9f;
    }

    @Override
    public double getSpeed() {
        return this.isAngry() ? super.getSpeed() * 2.25 : super.getSpeed();
    }

    @Override
    protected void initEntity() {
        this.setMaxHealth(40);

        super.initEntity();

        this.setDamage(new int[]{0, 4, 7, 10});
    }

    @Override
    public void attackEntity(Entity player) {
        if (this.attackDelay > 23 && this.canReach(player)) {
            this.hit(player);
        }
    }

    @Override
    public boolean attack(EntityDamageEvent ev) {
        if (ev.getCause() == EntityDamageEvent.DamageCause.PROJECTILE) {
            if (!this.isAlive() || this.closed || this.noDamageTicks > 0) {
                return false;
            }
            this.server.getPluginManager().callEvent(ev);
            if (ev.isCancelled()) {
                return false;
            }
            if (!isAngry()) {
                setAngry(2400);
            }
            ev.setCancelled(true);
            this.teleport();
            return false;
        }

        super.attack(ev);

        if (!ev.isCancelled()) {
            if (ev.getCause() == EntityDamageEvent.DamageCause.ENTITY_ATTACK) {
                if (!isAngry()) {
                    setAngry(2400);
                }
            }

            if (!this.teleported && Utils.rand(1, 10) == 1) {
                this.teleport();
            }
        }
        return true;
    }

    @Override
    public Item[] getDrops() {
        return new Item[]{Item.get(Item.ENDER_PEARL, 0, Utils.rand(0, 1))};
    }

    @Override
    public int getKillExperience() {
        return 5;
    }

    @Override
    public boolean entityBaseTick(int tickDiff) {
        if (this.closed) {
            return false;
        }

        if (this.getServer().getDifficulty() == 0) {
            this.close();
            return true;
        }

        this.teleported = false;

        if (this.angry > 0) {
            if (this.angry == 1) {
                this.setAngry(0);
            } else {
                this.angry--;
            }
        }

        int b = level.getBlockIdAt(chunk, NukkitMath.floorDouble(this.x), (int) this.y, NukkitMath.floorDouble(this.z));
        if (b == BlockID.WATER || b == BlockID.STILL_WATER
                || (this.level.isRaining() && Utils.rand() && this.level.canBlockSeeSky(this)
                && isRainBiome(Biome.getBiomeDefinitions(this.level.getBiomeId(this))))
        ) {
            this.attack(new EntityDamageEvent(this, EntityDamageEvent.DamageCause.DROWNING, 1));
            this.setAngry(0);
            this.teleport();
        } else if (this.followTarget != null) {
            double distance = this.distanceSquared(this.followTarget);
            if (distance > (this.isInSight() ? 256 : 16) && Utils.rand(1, 40) == 1) {
                this.teleportTo(this.followTarget);
            }
        } else if (Utils.rand(0, 500) == 20) {
            this.teleport();
        } else if (!this.isAngry() && this.age % 5 == 0 && this.server.getMobAiEnabled()) {
            this.noticeStare();
        }

        return super.entityBaseTick(tickDiff);
    }

    /**
     * 群系定义缺失或为空时不下雨伤害，仅显式 rain=true 时生效。
     * <p>
     * Missing or empty biome definitions never count as rain; only an explicit rain=true does.
     */
    static boolean isRainBiome(CompoundTag definitions) {
        return definitions != null && definitions.getBoolean("rain");
    }

    public void teleport() {
        Location to = this.getSafeTpLocation();
        if (to != null) {
            this.teleportWithSound(to);
        }
    }

    private void teleportWithSound(Location to) {
        this.level.addSound(this, Sound.MOB_ENDERMEN_PORTAL);
        if (this.teleport(to, PlayerTeleportEvent.TeleportCause.UNKNOWN)) {
            this.level.addSound(this, Sound.MOB_ENDERMEN_PORTAL);
            this.teleported = true;
        }
    }

    private Location getSafeTpLocation() {
        double dx = this.x + Utils.rand(-16, 16);
        double dz = this.z + Utils.rand(-16, 16);
        Vector3 pos = new Vector3(Math.floor(dx), (int) Math.floor(this.y + 0.1) + 16, Math.floor(dz));
        return findSafeTpLocation(this.level, pos);
    }

    static Location findSafeTpLocation(Level level, Vector3 pos) {
        if (level == null || pos == null) {
            return null;
        }
        int bx = pos.getFloorX();
        int bz = pos.getFloorZ();
        FullChunk chunk = level.getChunkIfLoaded(bx >> 4, bz >> 4);
        if (chunk == null || !chunk.isGenerated()) {
            return null;
        }
        int x = bx & 0x0f;
        int z = bz & 0x0f;
        int minY = level.getMinBlockY();
        int maxY = level.getMaxBlockY();
        int clearBlocks = 0;
        for (int y = Math.min(maxY, pos.getFloorY() + 1); y >= minY; y--) {
            int blockId = chunk.getBlockId(x, y, z);
            if (blockId == BlockID.AIR) {
                clearBlocks++;
                continue;
            }
            if (clearBlocks >= 3 && Block.isBlockSolidById(blockId)) {
                // 只取局部高度，避免栅栏计算连接时加载相邻区块。
                AxisAlignedBB floor = Block.get(blockId, chunk.getBlockData(x, y, z)).getCollisionBoundingBox();
                if (floor != null && floor.getMaxY() <= 1) {
                    return new Location(bx + 0.5, y + 1, bz + 0.5, level);
                }
            }
            clearBlocks = 0;
        }
        return null;
    }

    @Override
    public boolean canDespawn() {
        if (this.getLevel().getDimension() == Level.DIMENSION_THE_END) {
            return false;
        }

        return super.canDespawn();
    }

    public boolean isAngry() {
        return this.angry > 0;
    }

    public void setAngry(int val) {
        if (this.angry != val) {
            this.angry = val;
            this.setDataFlag(DATA_FLAGS, DATA_FLAG_ANGRY, val > 0);
        }
    }

    @Override
    public boolean targetOption(EntityCreature creature, double distance) {
        return (this.isAngry() || creature instanceof EntityEndermite) && super.targetOption(creature, distance);
    }

    public void stareToAngry() {
        if (!isAngry()) {
            setAngry(2400);
        }
    }

    /** 被玩家盯着看会激怒它，戴着南瓜头则不会。 A stare makes it angry, unless the player wears a pumpkin. */
    private void noticeStare() {
        for (Player player : playersOf(this.level)) {
            if (super.targetOption(player, this.distanceSquared(player)) && player.getInventory() != null
                    && player.getInventory().getHelmetFast().getBlockId() != BlockID.CARVED_PUMPKIN
                    && this.isWatchedBy(player, STARE_TOLERANCE)) {
                this.stareToAngry();
                this.setTarget(player);
                this.level.addLevelSoundEvent(this, LevelSoundEventPacket.SOUND_STARE);
                return;
            }
        }
    }

    /** 目标太远或够不着时瞬移到它身边。 Teleports next to a target that is far away or out of reach. */
    private void teleportTo(Entity target) {
        double angle = Utils.rand(-Math.PI, Math.PI);
        Location to = findSafeTpLocation(this.level, new Vector3(target.x + Math.cos(angle) * 3, target.y + 4,
                target.z + Math.sin(angle) * 3));
        if (to != null && Math.abs(to.y - target.y) <= 4) {
            this.teleportWithSound(to);
        }
    }
}
