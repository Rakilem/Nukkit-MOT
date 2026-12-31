package cn.nukkit.entity;

import cn.nukkit.Player;
import cn.nukkit.block.Block;
import cn.nukkit.entity.mob.*;
import cn.nukkit.entity.passive.*;
import cn.nukkit.event.entity.EntityDamageByEntityEvent;
import cn.nukkit.event.entity.EntityDamageEvent;
import cn.nukkit.math.Vector3;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import java.io.IOException;
import java.nio.file.Path;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.when;

@Timeout(60)
class EntityWalkingTest {

    private MobArena arena;

    @BeforeEach
    void setUp(@TempDir Path directory) throws IOException {
        this.arena = new MobArena(directory, 2);
    }

    @AfterEach
    void tearDown() {
        this.arena.close();
    }

    private static void hurt(EntityLiving victim, Entity attacker) {
        victim.attack(new EntityDamageByEntityEvent(attacker, victim, EntityDamageEvent.DamageCause.ENTITY_ATTACK, 1));
    }

    static Stream<Arguments> officialPaces() {
        // minecraft:movement 与 random_stroll 或近战的 speed_multiplier。
        // minecraft:movement and the speed_multiplier of random_stroll or of the melee attack.
        return Stream.of(Arguments.of(EntityCow.class, 0.25, 0.8), Arguments.of(EntityPig.class, 0.25, 1),
                Arguments.of(EntityZombie.class, 0.23, 1), Arguments.of(EntitySpider.class, 0.3, 0.8),
                Arguments.of(EntityVillager.class, 0.5, 0.6));
    }

    @ParameterizedTest
    @MethodSource("officialPaces")
    void strollsAtTheOfficialPace(Class<? extends EntityWalking> type, double movement, double multiplier) {
        this.arena.player(0.5, 90, 28.5);
        EntityWalking mob = this.arena.spawn(type, 0.5, 64, 0.5);
        this.arena.run(20);
        mob.target = new Vector3(mob.x + 12, 64, mob.z);
        mob.stayTime = 0;
        mob.moveTime = 200;
        this.arena.run(25);
        double x = mob.x;
        this.arena.run(20);
        double wanted = 43.17 * movement * movement * multiplier * multiplier;
        assertEquals(wanted, mob.x - x, wanted * 0.05, "blocks per second");
    }

    @Test
    void theBodyTurnsBeforeItWalks() {
        this.arena.player(0.5, 90, 28.5);
        EntityCow cow = this.arena.spawn(EntityCow.class, 0.5, 64, 0.5);
        double[] last = {cow.x, cow.z, cow.yaw};
        this.arena.run(1200, i -> {
            double dx = cow.x - last[0], dz = cow.z - last[1];
            assertTrue(Math.abs(Math.IEEEremainder(cow.yaw - last[2], 360)) <= 30.001, "turns without jerks");
            if (dx * dx + dz * dz > 0.0025) {
                double heading = Math.toDegrees(-Math.atan2(dx, dz));
                assertTrue(Math.abs(Math.IEEEremainder(cow.yaw - heading, 360)) < 91, "neither sideways nor backwards");
            }
            last[0] = cow.x;
            last[1] = cow.z;
            last[2] = cow.yaw;
        });
    }

    @Test
    void oneBlockIsJumpedAndTwoAreNot() {
        this.arena.fill(3, 64, -32, 3, 64, 31, Block.STONE);
        this.arena.fill(8, 64, -32, 8, 65, 31, Block.STONE);
        Player player = this.arena.player(12.5, 64, 0.5);
        EntityZombie zombie = this.arena.spawn(EntityZombie.class, 0.5, 64, 0.5);
        zombie.setTarget(player);
        double[] highest = {0};
        this.arena.run(300, i -> highest[0] = Math.max(highest[0], zombie.y));
        assertTrue(zombie.x > 4 && zombie.x < 8, zombie::toString);
        assertTrue(highest[0] > 65 && highest[0] < 65.5, () -> "highest jump " + highest[0]);
    }

    @Test
    void strollingAnimalsNeverEnterLavaOrFallFromACliff() {
        this.arena.player(0.5, 90, 8.5);
        this.arena.fill(-32, 60, -32, 31, 63, 31, Block.AIR);
        this.arena.fill(-6, 60, -6, 6, 63, 6, Block.STONE);
        this.arena.fill(-6, 63, -6, 6, 63, -4, Block.STILL_LAVA);
        this.arena.fill(-6, 63, 4, 6, 63, 6, Block.STILL_LAVA);
        EntitySheep[] sheep = new EntitySheep[4];
        for (int i = 0; i < sheep.length; i++) {
            sheep[i] = this.arena.spawn(EntitySheep.class, i % 2 * 4 - 1.5, 64, i / 2 * 2 - 0.5);
        }
        this.arena.run(3000, i -> {
            for (EntitySheep one : sheep) {
                assertTrue(one.y > 63.9 && one.getHealth() == one.getMaxHealth(), one::toString);
            }
        });
    }

    @Test
    void mostMobsFloatAndZombiesSink() {
        this.arena.player(0.5, 90, 8.5);
        this.arena.fill(-7, 61, -7, 7, 63, 7, Block.STILL_WATER);
        EntityCow cow = this.arena.spawn(EntityCow.class, 3.5, 62, 0.5);
        EntityZombie zombie = this.arena.spawn(EntityZombie.class, -3.5, 63, 0.5);
        this.arena.run(60);
        assertTrue(cow.y > 63.2 && cow.y < 64.6, cow::toString);
        assertEquals(61, zombie.y, 0.01);
    }

    @Test
    void hurtAnimalsRunAwayFromTheirAttacker() {
        Player player = this.arena.player(2.5, 64, 0.5);
        EntityCow cow = this.arena.spawn(EntityCow.class, 0.5, 64, 0.5);
        this.arena.run(5);
        hurt(cow, player);
        this.arena.run(100);
        assertTrue(MobArena.distance(cow, player) > 8, cow::toString);
    }

    @Test
    void naturalEnemiesAreAvoided() {
        this.arena.player(0.5, 90, 8.5);
        EntityCreeper creeper = this.arena.spawn(EntityCreeper.class, 0.5, 64, 0.5);
        EntityOcelot ocelot = this.arena.spawn(EntityOcelot.class, 4.5, 64, 0.5);
        ocelot.setImmobile(true);
        this.arena.run(120);
        assertTrue(MobArena.distance(creeper, ocelot) > 6, creeper::toString);
    }

    @Test
    void sneakingPlayersCanGetCloseToAFox() {
        Player player = this.arena.player(4.5, 64, 0.5);
        when(player.isSneaking()).thenReturn(true);
        EntityFox fox = this.arena.spawn(EntityFox.class, 0.5, 64, 0.5);
        fox.stayTime = 1000;
        this.arena.run(60);
        assertEquals(4, MobArena.distance(fox, player), 0.01);
        when(player.isSneaking()).thenReturn(false);
        this.arena.run(60);
        assertTrue(MobArena.distance(fox, player) > 8, fox::toString);
    }

    @Test
    void babiesStayCloseToTheirParent() {
        this.arena.player(0.5, 90, 8.5);
        EntityCow parent = this.arena.spawn(EntityCow.class, 0.5, 64, 0.5);
        parent.setImmobile(true);
        EntityCow calf = this.arena.spawn(EntityCow.class, 6.5, 64, 0.5);
        calf.setBaby(true);
        this.arena.run(120);
        this.arena.run(400, i -> assertTrue(MobArena.distance(calf, parent) < 8, calf::toString));
    }

    @Test
    void wanderingNeverLoadsChunks() {
        this.arena.player(20.5, 90, 20.5);
        for (int i = 0; i < 6; i++) {
            this.arena.spawn(EntityCow.class, 30.5, 64, 22.5 + i);
        }
        this.arena.run(1500);
        for (int z = -3; z < 3; z++) {
            assertNull(this.arena.level.getChunkIfLoaded(2, z));
        }
    }

    @Test
    void idleMobsLookAtAPlayerNearby() {
        Player player = this.arena.player(3.5, 64, 0.5);
        EntityVillager villager = this.arena.spawn(EntityVillager.class, 0.5, 64, 0.5);
        villager.stayTime = 2000;
        int[] looking = {0};
        this.arena.run(2000, i -> {
            assertEquals(0.5, villager.x, 1.0E-9);
            if (Math.abs(Math.IEEEremainder(villager.headYaw + 90, 360)) < 2) {
                looking[0]++;
            }
            assertTrue(Math.abs(Math.IEEEremainder(villager.headYaw - villager.yaw, 360)) <= 45.001, "neck");
        });
        assertTrue(looking[0] > 200, () -> "ticks looking at the player: " + looking[0]);
        assertNotNull(player);
    }
}
