package cn.nukkit.entity;

import cn.nukkit.Player;
import cn.nukkit.block.Block;
import cn.nukkit.entity.item.EntityPotion;
import cn.nukkit.entity.mob.EntityWitch;
import cn.nukkit.math.Vector3;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.when;

@Timeout(60)
class EntityWitchRouteDistanceTest {

    private MobArena arena;
    private EntityWitch witch;

    @BeforeEach
    void setUp(@TempDir Path directory) throws IOException {
        this.arena = new MobArena(directory, 2);
        this.arena.register(EntityPotion.class);
        this.witch = this.arena.spawn(EntityWitch.class, 0.5, 64, 0.5);
    }

    @AfterEach
    void tearDown() {
        this.arena.close();
    }

    @Test
    void approachesADistantEnemyAndKeepsCombatDistance() {
        Player enemy = this.arena.player(20.5, 64, 0.5);
        // 路线的拐点就在近处，不能按战斗距离停下。 A corner of the route is close by and must not count as combat distance.
        this.arena.fill(3, 60, -3, 3, 63, 3, Block.AIR);
        this.witch.setTarget(enemy);
        this.arena.run(500);
        double distance = MobArena.distance(this.witch, enemy);
        assertTrue(distance > 4 && distance < 8, () -> "distance " + distance);
    }

    @Test
    void doesNotMoveWithinCombatDistance() {
        this.witch.setTarget(this.arena.player(4.5, 64, 0.5));
        this.arena.run(40);
        assertEquals(0.5, this.witch.x, 1.0E-9);
        assertEquals(0.5, this.witch.z, 1.0E-9);
    }

    @Test
    void approachesNearbyWanderPointWithoutEnemy() {
        this.arena.player(0.5, 90, 20.5);
        this.witch.target = new Vector3(2.5, 64, 0.5);
        this.witch.moveTime = 200;
        double[] farthest = {0};
        this.arena.run(80, i -> farthest[0] = Math.max(farthest[0], this.witch.x));
        assertTrue(farthest[0] > 1.9, () -> "farthest " + farthest[0]);
    }

    @Test
    void deadFollowTargetDoesNotStopWandering() {
        Player enemy = this.arena.player(4.5, 64, 0.5);
        this.witch.setTarget(enemy);
        this.arena.run(20);
        when(enemy.isAlive()).thenReturn(false);
        this.witch.target = new Vector3(0.5, 64, 8.5);
        this.witch.moveTime = 200;
        double[] farthest = {0};
        this.arena.run(120, i -> farthest[0] = Math.max(farthest[0], this.witch.z));
        assertNull(this.witch.getTarget());
        assertTrue(farthest[0] > 6, () -> "farthest " + farthest[0]);
    }

    @Test
    void stoppedWitchDoesNotJumpAtAdjacentObstacle() {
        this.arena.fill(1, 64, -2, 1, 64, 2, Block.STONE);
        assertFalse(this.witch.checkJump(0, 0));
        assertEquals(0, this.witch.motionY);
    }

    @Test
    void movingWitchStillJumpsOverObstacle() {
        this.arena.player(0.5, 90, 20.5);
        this.arena.fill(2, 64, -20, 2, 64, 20, Block.STONE);
        this.witch.target = new Vector3(6.5, 64, 0.5);
        this.witch.moveTime = 200;
        double[] farthest = {0};
        this.arena.run(120, i -> farthest[0] = Math.max(farthest[0], this.witch.x));
        assertTrue(farthest[0] > 5.5, () -> "farthest " + farthest[0]);
    }

    @Test
    void stationaryWitchStillFloatsInWater() {
        this.arena.player(0.5, 90, 20.5);
        this.arena.fill(-12, 61, -12, 12, 63, 12, Block.STILL_WATER);
        this.witch.setPosition(new Vector3(0.5, 61, 0.5));
        this.arena.run(60);
        assertEquals(63.5, this.witch.y, 0.2);
    }
}
