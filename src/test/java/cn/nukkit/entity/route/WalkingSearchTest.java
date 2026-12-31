package cn.nukkit.entity.route;

import cn.nukkit.block.Block;
import cn.nukkit.entity.EntityWalking;
import cn.nukkit.entity.MobArena;
import cn.nukkit.entity.mob.EntityRavager;
import cn.nukkit.entity.mob.EntityZombie;
import cn.nukkit.entity.passive.EntityCow;
import cn.nukkit.entity.passive.EntityStrider;
import cn.nukkit.entity.route.WalkingSearch.Mode;
import cn.nukkit.math.Vector3;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class WalkingSearchTest {

    private MobArena arena;

    @BeforeEach
    void setUp(@TempDir Path directory) throws IOException {
        this.arena = new MobArena(directory, 1);
    }

    @AfterEach
    void tearDown() {
        this.arena.close();
    }

    private WalkingSearch search(EntityWalking mob, Vector3 goal, Mode mode) {
        WalkingSearch search = new WalkingSearch((WalkerRouteFinder) mob.getRoute(), mob, goal, mode);
        search.run();
        return search;
    }

    private static Vector3 last(WalkingSearch search) {
        return search.result.get(search.result.size() - 1).getVector3();
    }

    /** 沿路线每隔 0.1 格取一个点。 Points along the route, 0.1 blocks apart. */
    private static List<Vector3> pointsOf(WalkingSearch search) {
        List<Vector3> points = new ArrayList<>();
        for (int i = 1; i < search.result.size(); i++) {
            Vector3 from = search.result.get(i - 1).getVector3(), to = search.result.get(i).getVector3();
            int steps = (int) (from.distance(to) * 10) + 1;
            for (int k = 0; k <= steps; k++) {
                points.add(from.add(to.subtract(from).multiply((double) k / steps)));
            }
        }
        return points;
    }

    @Test
    void openGroundIsCrossedInAStraightLine() {
        EntityZombie zombie = this.arena.spawn(EntityZombie.class, -10.2, 64, -7.3);
        Vector3 goal = new Vector3(9.6, 64, 4.9);
        WalkingSearch search = this.search(zombie, goal, Mode.EXACT);
        assertEquals(2, search.result.size());
        assertEquals(goal, last(search));
        assertFalse(search.partial);
    }

    @Test
    void theRouteLeadsAroundAWallWithoutTouchingIt() {
        this.arena.fill(0, 64, -6, 0, 66, 6, Block.STONE);
        EntityZombie zombie = this.arena.spawn(EntityZombie.class, -4.5, 64, 0.5);
        WalkingSearch search = this.search(zombie, new Vector3(5.5, 64, 0.5), Mode.EXACT);
        assertEquals(new Vector3(5.5, 64, 0.5), last(search));
        for (Vector3 point : pointsOf(search)) {
            assertFalse(point.x > -0.3 && point.x < 1.3 && point.z > -6.3 && point.z < 7.3, point::toString);
        }
        assertTrue(search.result.size() <= 5, "corners that can be cut are left out");
    }

    @Test
    void anEnclosedTargetIsApproachedAsFarAsPossible() {
        this.arena.fill(3, 64, -3, 9, 67, 3, Block.STONE);
        this.arena.fill(4, 64, -2, 8, 67, 2, Block.AIR);
        EntityZombie zombie = this.arena.spawn(EntityZombie.class, -8.5, 64, 0.5);
        Vector3 goal = new Vector3(6.5, 64, 0.5);
        assertTrue(this.search(zombie, goal, Mode.EXACT).result.isEmpty());

        zombie = this.arena.spawn(EntityZombie.class, -8.5, 64, 0.5);
        WalkingSearch search = this.search(zombie, goal, Mode.FOLLOW);
        assertTrue(search.partial);
        assertTrue(last(search).distance(goal) < 4.6, () -> last(search).toString());
    }

    @Test
    void wideBodiesNeedWideGaps() {
        this.arena.fill(0, 64, -16, 0, 67, 15, Block.STONE);
        this.arena.fill(0, 64, 5, 0, 66, 5, Block.AIR);
        Vector3 goal = new Vector3(6.5, 64, 0.5);
        EntityZombie zombie = this.arena.spawn(EntityZombie.class, -6.5, 64, 0.5);
        assertEquals(goal, last(this.search(zombie, goal, Mode.EXACT)));
        EntityRavager ravager = this.arena.spawn(EntityRavager.class, -6.5, 64, 0.5);
        assertTrue(this.search(ravager, goal, Mode.EXACT).result.isEmpty());

        this.arena.fill(0, 64, 4, 0, 66, 6, Block.AIR);
        ravager = this.arena.spawn(EntityRavager.class, -6.5, 64, 0.5);
        assertEquals(goal, last(this.search(ravager, goal, Mode.EXACT)));
    }

    @ParameterizedTest
    @ValueSource(ints = {Block.STILL_LAVA, Block.LAVA, Block.FIRE, Block.CACTUS, Block.SWEET_BERRY_BUSH})
    void harmfulBlocksAreAvoided(int id) {
        this.arena.fill(0, 64, -5, 1, 64, 5, id);
        EntityCow cow = this.arena.spawn(EntityCow.class, -4.5, 64, 0.5);
        WalkingSearch search = this.search(cow, new Vector3(5.5, 64, 0.5), Mode.EXACT);
        assertEquals(new Vector3(5.5, 64, 0.5), last(search));
        for (Vector3 point : pointsOf(search)) {
            assertFalse(point.x > -0.3 && point.x < 2.3 && point.z > -5.3 && point.z < 6.3, point::toString);
        }
    }

    @Test
    void striderWalksOnLava() {
        this.arena.fill(-16, 63, -16, 15, 63, 15, Block.STILL_LAVA);
        this.arena.fill(-8, 63, 0, -6, 63, 0, Block.STONE);
        this.arena.fill(6, 63, 0, 8, 63, 0, Block.STONE);
        Vector3 goal = new Vector3(7.5, 64, 0.5);
        EntityStrider strider = this.arena.spawn(EntityStrider.class, -6.5, 64, 0.5);
        assertEquals(goal, last(this.search(strider, goal, Mode.FOLLOW)));
        EntityZombie zombie = this.arena.spawn(EntityZombie.class, -6.5, 64, 0.5);
        WalkingSearch search = this.search(zombie, goal, Mode.FOLLOW);
        assertTrue(search.result.isEmpty() || last(search).x < -5);
    }

    @Test
    void strollsStayOutOfWaterButChasesDoNot() {
        this.arena.fill(0, 63, -16, 3, 63, 15, Block.STILL_WATER);
        Vector3 goal = new Vector3(8.5, 64, 0.5);
        EntityCow cow = this.arena.spawn(EntityCow.class, -4.5, 64, 0.5);
        WalkingSearch stroll = this.search(cow, goal, Mode.ROAM);
        assertTrue(stroll.partial);
        for (Vector3 point : pointsOf(stroll)) {
            assertTrue(point.x < 0, point::toString);
        }
        EntityZombie zombie = this.arena.spawn(EntityZombie.class, -4.5, 64, 0.5);
        assertEquals(goal, last(this.search(zombie, goal, Mode.FOLLOW)));
    }

    @Test
    void aStrollThatStartsInWaterLeadsToTheShore() {
        this.arena.fill(-6, 62, -6, 6, 63, 6, Block.STILL_WATER);
        EntityCow cow = this.arena.spawn(EntityCow.class, 0.5, 63, 0.5);
        Vector3 shore = last(this.search(cow, new Vector3(3.5, 63, 0.5), Mode.ROAM));
        assertTrue(shore.x > 7 || shore.x < -6 || shore.z > 7 || shore.z < -6, shore::toString);
    }

    @Test
    void stairsAreClimbedAndDropsAreLimited() {
        for (int i = 0; i < 5; i++) {
            this.arena.fill(i, 64, -16, 15, 64 + i, 15, Block.STONE);
        }
        EntityZombie zombie = this.arena.spawn(EntityZombie.class, -4.5, 64, 0.5);
        Vector3 top = new Vector3(8.5, 69, 0.5);
        assertEquals(top, last(this.search(zombie, top, Mode.EXACT)));

        this.arena.fill(-16, 64, -16, 15, 72, 15, Block.AIR);
        this.arena.fill(-16, 64, -16, 0, 66, 15, Block.STONE);
        zombie = this.arena.spawn(EntityZombie.class, -4.5, 67, 0.5);
        Vector3 below = new Vector3(6.5, 64, 0.5);
        assertEquals(below, last(this.search(zombie, below, Mode.EXACT)));
        this.arena.fill(-16, 67, -16, 0, 67, 15, Block.STONE);
        zombie = this.arena.spawn(EntityZombie.class, -4.5, 68, 0.5);
        assertTrue(this.search(zombie, below, Mode.EXACT).result.isEmpty(), "four blocks down are too far");
    }

    @Test
    void fencesAndClosedDoorsAreObstacles() {
        this.arena.fill(0, 64, -16, 0, 64, 15, Block.FENCE);
        EntityZombie zombie = this.arena.spawn(EntityZombie.class, -4.5, 64, 0.5);
        Vector3 goal = new Vector3(5.5, 64, 0.5);
        assertTrue(this.search(zombie, goal, Mode.EXACT).result.isEmpty());

        this.arena.fill(0, 64, -16, 0, 66, 15, Block.STONE);
        this.arena.level.getChunkIfLoaded(0, 0).setBlock(0, 64, 0, Block.WOODEN_DOOR_BLOCK, 0);
        this.arena.level.getChunkIfLoaded(0, 0).setBlock(0, 65, 0, Block.WOODEN_DOOR_BLOCK, 8);
        zombie = this.arena.spawn(EntityZombie.class, -4.5, 64, 0.5);
        assertTrue(this.search(zombie, goal, Mode.EXACT).result.isEmpty());
        this.arena.level.getChunkIfLoaded(0, 0).setBlock(0, 64, 0, Block.WOODEN_DOOR_BLOCK, 4);
        zombie = this.arena.spawn(EntityZombie.class, -4.5, 64, 0.5);
        assertEquals(goal, last(this.search(zombie, goal, Mode.EXACT)));
    }

    @ParameterizedTest
    @ValueSource(strings = {"EXACT", "FOLLOW", "ROAM"})
    void chunksAreNeverLoaded(String mode) {
        EntityZombie zombie = this.arena.spawn(EntityZombie.class, 13.5, 64, 0.5);
        WalkingSearch search = this.search(zombie, new Vector3(24.5, 64, 0.5), Mode.valueOf(mode));
        for (Vector3 point : pointsOf(search)) {
            assertTrue(point.x <= 15.7, point::toString);
        }
        assertNull(this.arena.level.getChunkIfLoaded(1, 0));
    }
}
