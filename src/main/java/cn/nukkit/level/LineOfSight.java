package cn.nukkit.level;

import cn.nukkit.block.Block;
import cn.nukkit.level.format.FullChunk;
import cn.nukkit.math.Vector3;

/**
 * 两点之间的视线检查。
 * <p>
 * Checks whether one point can be seen from another.
 */
public final class LineOfSight {

    private static final double MAX_DISTANCE_SQUARED = 128 * 128;

    private LineOfSight() {
    }

    /**
     * 逐格穿过线段经过的方块，遇到有碰撞体积的方块即视为遮挡。不会加载区块。
     * <p>
     * Visits every block along the segment. A block whose collision box is hit obstructs the view, and so does an
     * unloaded chunk.
     */
    public static boolean isClear(Level level, Vector3 from, Vector3 to) {
        double dx = to.x - from.x, dy = to.y - from.y, dz = to.z - from.z;
        double lengthSquared = dx * dx + dy * dy + dz * dz;
        if (!(lengthSquared <= MAX_DISTANCE_SQUARED)) {
            return false;
        }
        int x = from.getFloorX(), y = from.getFloorY(), z = from.getFloorZ();
        int endX = to.getFloorX(), endY = to.getFloorY(), endZ = to.getFloorZ();
        int stepX = dx > 0 ? 1 : -1, stepY = dy > 0 ? 1 : -1, stepZ = dz > 0 ? 1 : -1;
        double deltaX = Math.abs(1 / dx), deltaY = Math.abs(1 / dy), deltaZ = Math.abs(1 / dz);
        double nextX = dx == 0 ? Double.POSITIVE_INFINITY : Math.abs((dx > 0 ? x + 1 : x) - from.x) * deltaX;
        double nextY = dy == 0 ? Double.POSITIVE_INFINITY : Math.abs((dy > 0 ? y + 1 : y) - from.y) * deltaY;
        double nextZ = dz == 0 ? Double.POSITIVE_INFINITY : Math.abs((dz > 0 ? z + 1 : z) - from.z) * deltaZ;
        int cells = Math.abs(endX - x) + Math.abs(endY - y) + Math.abs(endZ - z);
        FullChunk chunk = null;
        for (int i = 0; ; i++) {
            if (chunk == null || chunk.getX() != x >> 4 || chunk.getZ() != z >> 4) {
                chunk = level.getChunkIfLoaded(x >> 4, z >> 4);
                if (chunk == null) {
                    return false;
                }
            }
            if (level.isYInRange(y) && obstructs(level, chunk, x, y, z, from, to)) {
                return false;
            }
            if (i >= cells) {
                return true;
            }
            if (nextX <= nextY && nextX <= nextZ) {
                x += stepX;
                nextX += deltaX;
            } else if (nextY <= nextZ) {
                y += stepY;
                nextY += deltaY;
            } else {
                z += stepZ;
                nextZ += deltaZ;
            }
        }
    }

    private static boolean obstructs(Level level, FullChunk chunk, int x, int y, int z, Vector3 from, Vector3 to) {
        int id = chunk.getBlockId(x & 0xF, y, z & 0xF);
        if (id == Block.AIR || Block.passableState(id) == 1) {
            return false;
        }
        Block block = level.getBlock(chunk, x, y, z, false);
        return !block.canPassThrough() && block.calculateIntercept(from, to) != null;
    }
}
