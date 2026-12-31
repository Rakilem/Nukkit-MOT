package cn.nukkit.level;

import cn.nukkit.block.Block;
import cn.nukkit.entity.MobArena;
import cn.nukkit.math.Vector3;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class LineOfSightTest {

    private MobArena arena;

    @BeforeEach
    void setUp(@TempDir Path directory) throws IOException {
        this.arena = new MobArena(directory, 1);
    }

    @AfterEach
    void tearDown() {
        this.arena.close();
    }

    private boolean isClear(double x1, double y1, double z1, double x2, double y2, double z2) {
        boolean clear = LineOfSight.isClear(this.arena.level, new Vector3(x1, y1, z1), new Vector3(x2, y2, z2));
        assertEquals(clear, LineOfSight.isClear(this.arena.level, new Vector3(x2, y2, z2), new Vector3(x1, y1, z1)),
                "the view has to be the same in both directions");
        return clear;
    }

    @Test
    void solidBlocksObstructAndTheOpenAirDoesNot() {
        assertTrue(this.isClear(-8.5, 65.6, 0.5, 8.5, 65.6, 0.5));
        this.arena.set(3, 65, 0, Block.STONE);
        assertFalse(this.isClear(-8.5, 65.6, 0.5, 8.5, 65.6, 0.5));
        assertTrue(this.isClear(-8.5, 66.1, 0.5, 8.5, 66.1, 0.5), "just above the block");
        assertTrue(this.isClear(-8.5, 65.6, 1.1, 8.5, 65.6, 1.1), "just beside the block");
        assertFalse(this.isClear(-8.5, 65.6, -7.5, 8.5, 62.5, 7.5), "through the floor");
    }

    @Test
    void theShapeOfABlockCountsInsteadOfItsWholeCell() {
        this.arena.set(3, 65, 0, Block.SLAB);
        assertFalse(this.isClear(0.5, 65.3, 0.5, 6.5, 65.3, 0.5));
        assertTrue(this.isClear(0.5, 65.7, 0.5, 6.5, 65.7, 0.5));
        this.arena.set(3, 65, 0, Block.TALL_GRASS);
        assertTrue(this.isClear(0.5, 65.3, 0.5, 6.5, 65.3, 0.5));
        this.arena.set(3, 65, 0, Block.STILL_WATER);
        assertTrue(this.isClear(0.5, 65.3, 0.5, 6.5, 65.3, 0.5));
    }

    @Test
    void thinDiagonalWallsDoNotLeak() {
        for (int i = -8; i < 8; i++) {
            this.arena.set(i, 65, i, Block.STONE);
            if (i < 7) {
                this.arena.set(i + 1, 65, i, Block.STONE);
            }
        }
        for (int i = -4; i < 4; i++) {
            assertFalse(this.isClear(i + 3.37, 65.5, i - 2.21, i - 2.63, 65.5, i + 3.41));
        }
    }

    @Test
    void unloadedChunksAreOpaqueAndStayUnloaded() {
        assertFalse(this.isClear(0.5, 65.6, 0.5, 40.5, 65.6, 0.5));
        assertNull(this.arena.level.getChunkIfLoaded(1, 0));
    }

    @Test
    void theViewIsLimited() {
        assertFalse(this.isClear(0.5, 65, 0.5, 0.5, 65 + 129, 0.5));
        assertFalse(this.isClear(0.5, 65, 0.5, Double.NaN, 65, 0.5));
    }
}
