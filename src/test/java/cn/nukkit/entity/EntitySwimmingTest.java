package cn.nukkit.entity;

import cn.nukkit.Player;
import cn.nukkit.block.Block;
import cn.nukkit.entity.mob.EntityGuardian;
import cn.nukkit.entity.passive.*;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@Timeout(60)
class EntitySwimmingTest {

    private MobArena arena;

    @BeforeEach
    void setUp(@TempDir Path directory) throws IOException {
        this.arena = new MobArena(directory, 2);
        // 深 12 格的湖。 A lake 12 blocks deep.
        this.arena.fill(-20, 51, -20, 20, 51, 20, Block.STONE);
        this.arena.fill(-20, 52, -20, 20, 63, 20, Block.STONE);
        this.arena.fill(-19, 52, -19, 19, 63, 19, Block.STILL_WATER);
        this.arena.fill(-4, 52, -4, -2, 60, -2, Block.STONE);
    }

    @AfterEach
    void tearDown() {
        this.arena.close();
    }

    @Test
    void swimmersGlideThroughTheWaterWithoutLeavingIt() {
        this.arena.player(27.5, 64, 27.5);
        BaseEntity[] mobs = {this.arena.spawn(EntityCod.class, 5.5, 58, 5.5), this.arena.spawn(EntitySquid.class, -9.5, 58, 5.5),
                this.arena.spawn(EntityDolphin.class, 5.5, 58, -9.5), this.arena.spawn(EntityTurtle.class, 0.5, 58, 9.5)};
        double[][] last = new double[mobs.length][];
        int[] reversals = new int[mobs.length];
        double[] distance = new double[mobs.length];
        this.arena.run(1500, tick -> {
            for (int i = 0; i < mobs.length; i++) {
                BaseEntity mob = mobs[i];
                assertTrue(mob.y < 64 && Math.abs(mob.x) < 20 && Math.abs(mob.z) < 20, mob::toString);
                assertEquals(mob.getMaxHealth(), mob.getHealth(), mob::toString);
                if (last[i] != null) {
                    double dy = mob.y - last[i][1];
                    if (dy * last[i][3] < -1.0E-5) {
                        reversals[i]++;
                    }
                    distance[i] += Math.hypot(mob.x - last[i][0], mob.z - last[i][2]);
                    last[i][3] = dy;
                    last[i][0] = mob.x;
                    last[i][1] = mob.y;
                    last[i][2] = mob.z;
                } else {
                    last[i] = new double[]{mob.x, mob.y, mob.z, 0};
                }
            }
        });
        for (int i = 0; i < mobs.length; i++) {
            BaseEntity mob = mobs[i];
            assertTrue(reversals[i] < 60, mob + " bobs up and down");
            assertTrue(distance[i] > 20, mob + " hardly moves");
        }
    }

    @Test
    void fishKeepAwayFromPlayers() {
        Player player = this.arena.player(9.5, 58, 9.5);
        EntityCod cod = this.arena.spawn(EntityCod.class, 7.5, 58, 7.5);
        EntityTurtle turtle = this.arena.spawn(EntityTurtle.class, 7.5, 58, 9.5);
        turtle.stayTime = 1000;
        double[] farthest = {0};
        this.arena.run(120, i -> farthest[0] = Math.max(farthest[0], cod.distance(player)));
        assertTrue(farthest[0] > 5, () -> "farthest " + farthest[0]);
        assertTrue(turtle.distance(player) < 3, turtle::toString);
    }

    @Test
    void strandedFishFlopAndSuffocateButTurtlesDoNot() {
        this.arena.player(27.5, 64, 27.5);
        EntityCod cod = this.arena.spawn(EntityCod.class, 25.5, 64, 0.5);
        EntityTurtle turtle = this.arena.spawn(EntityTurtle.class, 25.5, 64, 8.5);
        double[] highest = {0};
        this.arena.run(100, i -> highest[0] = Math.max(highest[0], cod.y));
        assertTrue(highest[0] > 64.1, "flops");
        assertTrue(cod.getHealth() < cod.getMaxHealth());
        assertEquals(turtle.getMaxHealth(), turtle.getHealth());
    }

    @Test
    void guardiansChargeTheirBeamBeforeItHurts() {
        Player player = this.arena.player(6.5, 58, 0.5);
        when(player.isInsideOfWater()).thenReturn(true);
        List<Integer> hits = new ArrayList<>();
        int[] now = {0};
        when(player.attack(any())).thenAnswer(call -> hits.add(now[0]));
        EntityGuardian guardian = this.arena.spawn(EntityGuardian.class, -1.5, 58, 0.5);
        this.arena.run(600, i -> now[0] = i);
        assertSame(player, guardian.getTarget());
        assertTrue(hits.size() >= 3 && hits.size() <= 5, hits::toString);
        assertTrue(hits.get(0) >= 78, "80 ticks to charge: " + hits);
        for (int i = 1; i < hits.size(); i++) {
            assertTrue(hits.get(i) - hits.get(i - 1) >= 130, "charge and cooldown: " + hits);
        }
    }

    @Test
    void guardiansNeedAClearLineForTheirBeam() {
        Player player = this.arena.player(6.5, 58, 0.5);
        this.arena.spawn(EntityGuardian.class, -1.5, 58, 0.5);
        this.arena.fill(2, 52, -19, 2, 63, 19, Block.STONE);
        this.arena.run(300);
        verify(player, never()).attack(any());
    }
}
