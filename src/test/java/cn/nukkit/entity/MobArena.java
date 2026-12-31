package cn.nukkit.entity;

import cn.nukkit.MockServer;
import cn.nukkit.Player;
import cn.nukkit.Server;
import cn.nukkit.block.Block;
import cn.nukkit.entity.projectile.EntityProjectile;
import cn.nukkit.entity.route.RouteFinder;
import cn.nukkit.inventory.PlayerInventory;
import cn.nukkit.item.Item;
import cn.nukkit.lang.BaseLang;
import cn.nukkit.level.Level;
import cn.nukkit.level.Location;
import cn.nukkit.level.Position;
import cn.nukkit.level.format.anvil.Anvil;
import cn.nukkit.level.format.anvil.Chunk;
import cn.nukkit.level.generator.Flat;
import cn.nukkit.level.generator.Generator;
import cn.nukkit.math.SimpleAxisAlignedBB;
import cn.nukkit.math.Vector3;
import cn.nukkit.potion.Effect;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.IntConsumer;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * 供生物测试使用的真实小世界：石头地面的顶部在 y = 64，四周没有加载的区块。
 * <p>
 * A small real level for tests of mobs. The top of its stone floor is at y = 64, chunks around it are not loaded.
 */
public final class MobArena implements AutoCloseable {

    public final Level level;
    private final List<BaseEntity> mobs = new ArrayList<>();
    private int tick = 1000;

    /** @param radius 从 (0, 0) 起每个方向的区块数 chunks in each direction from (0, 0) */
    public MobArena(Path directory, int radius) throws IOException {
        MockServer.reset();
        Server server = MockServer.get();
        when(server.getLanguage()).thenReturn(new BaseLang("eng"));
        when(server.getMobAiEnabled()).thenReturn(true);
        when(server.getDifficulty()).thenReturn(2);
        when(server.getTick()).thenAnswer(call -> this.tick);
        server.entityTargetSearchInterval = 1;
        server.mobDespawnTicks = Integer.MAX_VALUE;
        Effect.init();
        Generator.addGenerator(Flat.class, "flat", Generator.TYPE_FLAT);

        String path = directory.toAbsolutePath() + "/";
        Anvil.generate(path, "mobs", 0, Flat.class);
        this.level = new Level(server, "mobs", path, Anvil.class);
        this.level.isBeingConverted = true;
        this.level.initLevel();
        this.level.setTime(Level.TIME_MIDNIGHT);
        for (int x = -radius; x < radius; x++) {
            for (int z = -radius; z < radius; z++) {
                Chunk chunk = Chunk.getEmptyChunk(x, z);
                chunk.setGenerated();
                chunk.setPopulated();
                this.level.getProvider().setChunk(x, z, chunk);
            }
        }
        this.fill(-16 * radius, 60, -16 * radius, 16 * radius - 1, 63, 16 * radius - 1, Block.STONE);
    }

    public void set(int x, int y, int z, int id) {
        this.level.getChunkIfLoaded(x >> 4, z >> 4).setBlock(x & 15, y, z & 15, id);
    }

    public void fill(int x1, int y1, int z1, int x2, int y2, int z2, int id) {
        for (int x = x1; x <= x2; x++) {
            for (int y = y1; y <= y2; y++) {
                for (int z = z1; z <= z2; z++) {
                    this.set(x, y, z, id);
                }
            }
        }
    }

    /** 按类名注册实体，供按名称创建的弹射物使用。 Registers an entity by its class name, needed for projectiles created by name. */
    public String register(Class<? extends Entity> type) {
        String name = type.getSimpleName().substring("Entity".length());
        Entity.registerEntity(name, type);
        return name;
    }

    /** 生成一个会随 {@link #run} 更新的生物。 Spawns a mob that is updated by {@link #run}. */
    public <T extends BaseEntity> T spawn(Class<T> type, double x, double y, double z) {
        T mob = type.cast(Entity.createEntity(this.register(type), new Position(x, y, z, this.level)));
        mob.lastUpdate = this.tick;
        this.mobs.add(mob);
        return mob;
    }

    /** 站着不动的生存模式玩家。 A player in survival mode who stands still. */
    public Player player(double x, double y, double z) {
        Player player = mock(Player.class);
        long id = 9000 + this.level.getPlayers().size();
        PlayerInventory inventory = mock(PlayerInventory.class);
        Item air = Item.get(Item.AIR);
        when(inventory.getItemInHandFast()).thenReturn(air);
        when(inventory.getHelmetFast()).thenReturn(air);
        when(inventory.getArmorContents()).thenReturn(Item.EMPTY_ARRAY);
        when(player.getInventory()).thenReturn(inventory);
        when(player.getId()).thenReturn(id);
        when(player.getUniqueId()).thenReturn(new UUID(0, id));
        when(player.getName()).thenReturn("Player" + id);
        when(player.getLevel()).thenReturn(this.level);
        when(player.getWidth()).thenReturn(0.6f);
        when(player.getHeight()).thenReturn(1.8f);
        when(player.getEyeHeight()).thenReturn(1.62f);
        when(player.isAlive()).thenReturn(true);
        when(player.isSurvival()).thenReturn(true);
        when(player.canBeFollowed()).thenReturn(true);
        when(player.getBoundingBox()).thenAnswer(call -> player.boundingBox);
        when(player.distance(any(Vector3.class))).thenCallRealMethod();
        when(player.distanceSquared(any(Vector3.class))).thenCallRealMethod();
        when(player.getPosition()).thenAnswer(call -> new Position(player.x, player.y, player.z, this.level));
        when(player.subtract(any())).thenAnswer(call -> {
            Vector3 other = call.getArgument(0);
            return new Location(player.x - other.x, player.y - other.y, player.z - other.z, 0, 0, this.level);
        });
        when(player.attack(any())).thenReturn(true);
        player.level = this.level;
        player.spawned = true;
        this.move(player, x, y, z);
        this.level.getPlayers().put(id, player);
        return player;
    }

    public void move(Player player, double x, double y, double z) {
        if (player.chunk != null) {
            player.chunk.getEntities().remove(player.getId());
        }
        player.x = x;
        player.y = y;
        player.z = z;
        player.boundingBox = new SimpleAxisAlignedBB(x - 0.3, y, z - 0.3, x + 0.3, y + 1.8, z + 0.3);
        player.chunk = this.level.getChunkIfLoaded(player.getChunkX(), player.getChunkZ());
        player.chunk.addEntity(player);
    }

    /** 玩家离开这个世界。 The player leaves this level. */
    public void leave(Player player) {
        this.level.getPlayers().remove(player.getId());
        player.chunk.getEntities().remove(player.getId());
        when(player.getLevel()).thenReturn(null);
        player.level = null;
    }

    /** 让玩家看着生物的头部，或背对它。 Makes the player look at the head of a mob, or away from it. */
    public void look(Player player, BaseEntity mob, boolean away) {
        double dx = mob.x - player.x, dz = mob.z - player.z;
        double dy = mob.y + mob.getHeadHeight() - player.y - player.getEyeHeight();
        player.yaw = Math.toDegrees(-Math.atan2(dx, dz)) + (away ? 180 : 0);
        player.pitch = away ? 0 : -Math.toDegrees(Math.atan2(dy, Math.hypot(dx, dz)));
    }

    public void run(int ticks) {
        this.run(ticks, i -> {
        });
    }

    /**
     * 更新所有生物与弹射物；每刻之后等待寻路结束，使结果与线程无关。
     * <p>
     * Updates all mobs and projectiles and waits for the route searches after every tick.
     */
    public void run(int ticks, IntConsumer afterTick) {
        for (int i = 0; i < ticks; i++) {
            this.tick++;
            for (BaseEntity mob : this.mobs) {
                if (!mob.closed) {
                    mob.onUpdate(this.tick);
                }
            }
            for (Entity entity : this.level.getEntities()) {
                if (entity instanceof EntityProjectile && !entity.closed) {
                    entity.onUpdate(this.tick);
                }
            }
            for (BaseEntity mob : this.mobs) {
                if (mob instanceof EntityWalking walking) {
                    await(walking.getRoute());
                }
            }
            afterTick.accept(i);
        }
    }

    private static void await(RouteFinder route) {
        try {
            while (route != null && route.isSearching()) {
                Thread.sleep(1);
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }

    /** 水平距离。 Horizontal distance. */
    public static double distance(Vector3 a, Vector3 b) {
        return Math.hypot(a.x - b.x, a.z - b.z);
    }

    @Override
    public void close() {
        for (Entity entity : this.level.getEntities()) {
            if (!(entity instanceof Player)) {
                entity.close();
            }
        }
        this.level.getProvider().close();
        MockServer.reset();
    }
}
