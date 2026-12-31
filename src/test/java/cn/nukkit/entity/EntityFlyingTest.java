package cn.nukkit.entity;

import cn.nukkit.Player;
import cn.nukkit.block.Block;
import cn.nukkit.entity.mob.*;
import cn.nukkit.entity.passive.*;
import cn.nukkit.entity.projectile.*;
import cn.nukkit.math.Vector3;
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
import static org.mockito.Mockito.when;

@Timeout(60)
class EntityFlyingTest {

    private MobArena arena;

    @BeforeEach
    void setUp(@TempDir Path directory) throws IOException {
        this.arena = new MobArena(directory, 2);
    }

    @AfterEach
    void tearDown() {
        this.arena.close();
    }

    @Test
    void flyersMoveSmoothly() {
        this.arena.player(0.5, 64, 28.5);
        for (EntityFlyingAnimal mob : new EntityFlyingAnimal[]{this.arena.spawn(EntityParrot.class, 0.5, 70, 0.5),
                this.arena.spawn(EntityBat.class, 5.5, 70, 0.5), this.arena.spawn(EntityAllay.class, -5.5, 70, 0.5)}) {
            double[] last = {mob.x, mob.y, mob.z, 0};
            int[] reversals = {0};
            double[] flown = {0};
            this.arena.run(1000, i -> {
                double dx = mob.x - last[0], dy = mob.y - last[1], dz = mob.z - last[2];
                if (dy * last[3] < -1.0E-5) {
                    reversals[0]++;
                }
                if (dx * dx + dz * dz > 0.0025) {
                    double heading = Math.toDegrees(-Math.atan2(dx, dz));
                    assertTrue(Math.abs(Math.IEEEremainder(mob.yaw - heading, 360)) < 91, mob + " flies backwards");
                }
                flown[0] += Math.sqrt(dx * dx + dy * dy + dz * dz);
                last[0] = mob.x;
                last[1] = mob.y;
                last[2] = mob.z;
                last[3] = dy;
            });
            assertTrue(reversals[0] < 50, mob + " trembles: " + reversals[0]);
            assertTrue(flown[0] > 15, mob + " hardly flies");
        }
    }

    @Test
    void parrotsLandOnTheGroundButNotOnWater() {
        this.arena.player(0.5, 64, 28.5);
        this.arena.fill(-32, 62, -32, -1, 63, 31, Block.STILL_WATER);
        EntityParrot parrot = this.arena.spawn(EntityParrot.class, 0.5, 68, 0.5);
        int[] resting = {0};
        this.arena.run(3000, i -> {
            assertTrue(parrot.y > 63.9, parrot::toString);
            if (parrot.onGround) {
                resting[0]++;
            }
        });
        assertTrue(resting[0] > 100, () -> "ticks on the ground: " + resting[0]);
    }

    @Test
    void batsHangFromACeilingUntilSomebodyComesClose() {
        Player player = this.arena.player(0.5, 64, 28.5);
        this.arena.fill(-8, 68, -8, 8, 68, 8, Block.STONE);
        this.arena.fill(-8, 64, -8, 8, 67, -8, Block.STONE);
        this.arena.fill(-8, 64, 8, 8, 67, 8, Block.STONE);
        this.arena.fill(-8, 64, -8, -8, 67, 8, Block.STONE);
        this.arena.fill(8, 64, -8, 8, 67, 8, Block.STONE);
        EntityBat bat = this.arena.spawn(EntityBat.class, 0.5, 66, 0.5);
        for (int i = 0; i < 20 && !bat.getDataFlag(Entity.DATA_FLAGS, Entity.DATA_FLAG_RESTING); i++) {
            this.arena.run(100);
        }
        assertTrue(bat.getDataFlag(Entity.DATA_FLAGS, Entity.DATA_FLAG_RESTING));
        Vector3 place = bat.clone();
        this.arena.run(200);
        assertTrue(bat.distance(place) < 0.5, bat::toString);
        this.arena.move(player, bat.x + 1, 64, bat.z);
        this.arena.run(20);
        assertFalse(bat.getDataFlag(Entity.DATA_FLAGS, Entity.DATA_FLAG_RESTING));
    }

    @Test
    void happyGhastsHoldStillWhileSomebodyStandsOnThem() {
        Player player = this.arena.player(0.5, 64, 20.5);
        EntityHappyGhast ghast = this.arena.spawn(EntityHappyGhast.class, 0.5, 70, 0.5);
        double[] farthest = {0};
        this.arena.run(300, i -> farthest[0] = Math.max(farthest[0], ghast.distance(new Vector3(0.5, 70, 0.5))));
        assertTrue(farthest[0] > 1, ghast::toString);
        this.arena.move(player, ghast.x, ghast.y + 4, ghast.z);
        this.arena.run(40);
        Vector3 place = ghast.clone();
        this.arena.run(200);
        assertTrue(ghast.distance(place) < 0.05, ghast::toString);
    }

    @Test
    void blazesShootThreeTimesInARow() {
        this.arena.register(EntitySmallFireBall.class);
        this.arena.player(10.5, 64, 0.5);
        EntityBlaze blaze = this.arena.spawn(EntityBlaze.class, 0.5, 65, 0.5);
        List<Integer> shots = this.recordShots(blaze, EntitySmallFireBall.class, 400);
        assertTrue(shots.size() >= 6, shots::toString);
        for (int i = 0; i + 2 < shots.size(); i += 3) {
            assertTrue(shots.get(i + 2) - shots.get(i) <= 20, () -> "a burst: " + shots);
            if (i > 0) {
                assertTrue(shots.get(i) - shots.get(i - 1) > 60, () -> "a pause: " + shots);
            }
        }
    }

    @Test
    void ghastsKeepDriftingWhileTheyAttack() {
        this.arena.register(EntityGhastFireBall.class);
        this.arena.player(15.5, 64, 0.5);
        EntityGhast ghast = this.arena.spawn(EntityGhast.class, 0.5, 75, 0.5);
        Vector3 start = ghast.clone();
        double[] farthest = {0};
        List<Integer> shots = new ArrayList<>();
        for (int i = 0; i < 6; i++) {
            shots.addAll(this.recordShots(ghast, EntityGhastFireBall.class, 100));
            farthest[0] = Math.max(farthest[0], ghast.distance(start));
        }
        assertTrue(shots.size() >= 5, shots::toString);
        assertTrue(farthest[0] > 3, ghast::toString);
    }

    @Test
    void phantomsSwoopDownButAvoidCats() {
        Player player = this.arena.player(0.5, 64, 0.5);
        int[] hits = {0};
        when(player.attack(any())).thenAnswer(call -> ++hits[0] > 0);
        EntityPhantom phantom = this.arena.spawn(EntityPhantom.class, 0.5, 78, 0.5);
        double[] range = {Double.POSITIVE_INFINITY, 0};
        this.arena.run(800, i -> {
            range[0] = Math.min(range[0], phantom.y);
            range[1] = Math.max(range[1], phantom.y);
        });
        assertTrue(hits[0] >= 1 && hits[0] <= 6, () -> "hits: " + hits[0]);
        assertTrue(range[0] < 67 && range[1] > 74, () -> "from " + range[0] + " to " + range[1]);

        EntityCat cat = this.arena.spawn(EntityCat.class, 1.5, 64, 0.5);
        cat.setImmobile();
        this.arena.run(60);
        hits[0] = 0;
        this.arena.run(600);
        assertEquals(0, hits[0]);
    }

    @Test
    void breezesJumpInsteadOfHovering() {
        this.arena.register(EntityBreezeWindCharge.class);
        this.arena.player(0.5, 64, 0.5);
        EntityBreeze breeze = this.arena.spawn(EntityBreeze.class, 6.5, 64, 0.5);
        int[] grounded = {0};
        double[] highest = {0};
        this.arena.run(600, i -> {
            grounded[0] += breeze.onGround ? 1 : 0;
            highest[0] = Math.max(highest[0], breeze.y);
        });
        assertTrue(grounded[0] > 200, () -> "ticks on the ground: " + grounded[0]);
        assertTrue(highest[0] > 66, () -> "highest jump: " + highest[0]);
    }

    @Test
    void witherStaysInPlaceWhileItCharges() {
        this.arena.register(EntityWitherSkull.class);
        this.arena.register(EntityBlueWitherSkull.class);
        this.arena.fill(-32, 60, -32, 31, 63, 31, Block.BEDROCK);
        this.arena.player(12.5, 64, 0.5);
        EntityWither wither = this.arena.spawn(EntityWither.class, 0.5, 66, 0.5);
        this.arena.run(195);
        assertEquals(0, wither.distance(new Vector3(0.5, 66, 0.5)), 0.01);
        this.arena.run(300);
        assertTrue(wither.distance(new Vector3(0.5, 66, 0.5)) > 1, wither::toString);
    }

    /** 记录每次发射的时刻。 The ticks in which the mob shot. */
    private List<Integer> recordShots(BaseEntity mob, Class<? extends EntityProjectile> type, int ticks) {
        List<Integer> shots = new ArrayList<>();
        List<Entity> known = new ArrayList<>();
        this.arena.run(ticks, i -> {
            for (Entity entity : this.arena.level.getEntities()) {
                if (type.isInstance(entity) && ((EntityProjectile) entity).shootingEntity == mob && !known.contains(entity)) {
                    known.add(entity);
                    shots.add(i);
                }
            }
        });
        return shots;
    }
}
