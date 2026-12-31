package cn.nukkit.entity.route;

import cn.nukkit.block.Block;
import cn.nukkit.block.BlockDoor;
import cn.nukkit.block.BlockID;
import cn.nukkit.block.BlockTypes;
import cn.nukkit.entity.route.GridSearch.Step;
import cn.nukkit.level.Level;
import cn.nukkit.level.format.generic.BaseFullChunk;
import cn.nukkit.math.BlockVector3;
import cn.nukkit.math.SimpleAxisAlignedBB;
import cn.nukkit.math.Vector3;
import cn.nukkit.utils.Hash;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2LongOpenHashMap;

import java.util.ArrayList;
import java.util.Collections;

/**
 * 在工作线程上为行走的实体搜索一次路线。不加载区块，也不读取实体。
 * <p>
 * One search for a walking route on a worker thread. It neither loads chunks nor reads the entity.
 */
final class WalkingSearch {

    enum Mode {
        /** 必须到达给定的点。 The given point has to be reached. */
        EXACT,
        /** 追踪实体，到不了时走到最近处。 Follows an entity and gets as close as possible. */
        FOLLOW,
        /** 随意走向某处，不会主动下水。 Heads for some spot without entering water on purpose. */
        ROAM
    }

    private static final int STRAIGHT = 10;
    private static final int DIAGONAL = 14;
    /** 绕路代价：水，或紧邻危险方块的格子。 Detour worth taking around water and cells next to harmful blocks. */
    private static final int DETOUR = 80;
    private static final int MAX_DROP = 3;

    // 柱面结果：脚底高度 << 8 | 额外代价。 Column results: level of the feet << 8 | additional cost.
    private static final int COST_MASK = 0xFF;
    private static final int BLOCKED = Integer.MIN_VALUE;
    private static final int NO_GROUND = Integer.MIN_VALUE + 1;
    private static final int UNKNOWN = Integer.MAX_VALUE;

    final Level level;
    final Vector3 origin;
    final Vector3 goal;
    final Mode mode;
    private final WalkerRouteFinder route;
    private final WalkingProfile body;
    private final double radius;
    /** 覆盖的方块列数。 Block columns covered along one axis. */
    private final int size;
    private boolean startsInWater;
    private boolean leavesWater;
    private final Long2LongOpenHashMap versions = new Long2LongOpenHashMap(2);
    private final Long2IntOpenHashMap columns = new Long2IntOpenHashMap();
    private final Long2IntOpenHashMap floors = new Long2IntOpenHashMap();
    /** 搜索结果；仅部分到达时终点不是目标。 The result. A partial route ends somewhere else than at the goal. */
    ArrayList<Node> result;
    boolean partial;

    WalkingSearch(WalkerRouteFinder route, Vector3 start, Vector3 end, Mode mode) {
        this.route = route;
        this.level = route.getLevel();
        this.origin = new Vector3(start.x, start.y, start.z);
        this.goal = new Vector3(end.x, end.y, end.z);
        this.mode = mode;
        this.body = route.getEntity().getWalkingProfile();
        this.radius = this.body.width() * 0.5;
        this.size = (int) (this.radius * 2) + 1;
        this.columns.defaultReturnValue(UNKNOWN);
        this.floors.defaultReturnValue(UNKNOWN);
    }

    void run() {
        BlockVector3 start = cellOf(origin), end = cellOf(goal);
        if (start.equals(end) && mode == Mode.EXACT) {
            result = nodes(new Step(start, null, 0), true);
            return;
        }
        result = new ArrayList<>();
        if (level.getProvider() == null) {
            return;
        }
        startsInWater = Block.isWater(idAt(start));
        leavesWater = startsInWater && mode == Mode.ROAM && body.floats();
        if (!leavesWater && isGoal(new BlockVector3(end.x, walkStraight(origin, start.y, goal), end.z), end)) {
            result.add(new Node(origin));
            result.add(new Node(goal));
            return;
        }
        GridSearch search = new GridSearch(cell -> estimate(cell, end));
        search.offer(start, null, 0);
        int limit = mode == Mode.ROAM ? 150 : Math.min(600, 100 + 2 * estimate(start, end));
        Step nearest = null;
        int nearestEstimate = Integer.MAX_VALUE;
        for (int i = 0; i <= limit && !route.isInterrupted(); i++) {
            Step step = search.poll();
            if (step == null) {
                break;
            }
            if (leavesWater ? step.parent() != null && isDry(step.cell()) : isGoal(step.cell(), end)) {
                partial = leavesWater;
                result = nodes(step, !partial);
                return;
            }
            int estimate = estimate(step.cell(), end);
            if (estimate < nearestEstimate) {
                nearest = step;
                nearestEstimate = estimate;
            }
            expand(step, search);
        }
        if (mode != Mode.EXACT && nearest != null && nearest.parent() != null && !route.isInterrupted()) {
            partial = true;
            result = nodes(nearest, false);
        }
    }

    private boolean isGoal(BlockVector3 cell, BlockVector3 end) {
        return cell.x == end.x && cell.z == end.z && switch (mode) {
            case EXACT -> cell.y == end.y;
            // 目标可能正在跳跃。 The target may be jumping.
            case FOLLOW -> Math.abs(cell.y - end.y) <= 1;
            case ROAM -> cell.y >= level.getMinBlockY();
        };
    }

    private int estimate(BlockVector3 cell, BlockVector3 end) {
        int dx = Math.abs(end.x - cell.x);
        int dz = Math.abs(end.z - cell.z);
        int distance = STRAIGHT * Math.max(dx, dz) + (DIAGONAL - STRAIGHT) * Math.min(dx, dz);
        // 每上升一格至少要走一格。 Climbing one block takes at least one step.
        return mode == Mode.FOLLOW ? Math.max(distance, STRAIGHT * (Math.abs(end.y - cell.y) - 1)) : distance;
    }

    private void expand(Step step, GridSearch search) {
        BlockVector3 cell = step.cell();
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                if (dx == 0 && dz == 0) {
                    continue;
                }
                boolean diagonal = dx != 0 && dz != 0;
                if (diagonal && (!isLevel(floor(cell.x + dx, cell.y, cell.z), cell.y)
                        || !isLevel(floor(cell.x, cell.y, cell.z + dz), cell.y))) {
                    continue;
                }
                int floor = floor(cell.x + dx, cell.y, cell.z + dz);
                if (floor == BLOCKED || diagonal && !isLevel(floor, cell.y)) {
                    continue;
                }
                int y = floor >> 8;
                if (y > cell.y && !fits(cell.x + size * 0.5, y, y, cell.z + size * 0.5)) {
                    continue;
                }
                search.offer(new BlockVector3(cell.x + dx, y, cell.z + dz), step,
                        step.cost() + (diagonal ? DIAGONAL : STRAIGHT) + (floor & COST_MASK));
            }
        }
    }

    private static boolean isLevel(int floor, int y) {
        return floor != BLOCKED && floor >> 8 == y;
    }

    private boolean isDry(BlockVector3 cell) {
        return !Block.isWater(idAt(cell));
    }

    private int idAt(BlockVector3 cell) {
        BaseFullChunk chunk = loadedChunk(cell.getChunkX(), cell.getChunkZ());
        return chunk == null || !level.isYInRange(cell.y) ? Block.AIR : chunk.getBlockId(cell.x & 15, cell.y, cell.z & 15);
    }

    /** 从高度 y 走进该格后的脚底高度与代价。 Level of the feet and cost after stepping into a cell from height y. */
    private int floor(int x, int y, int z) {
        long key = Hash.hashBlock(x, y, z);
        int floor = floors.get(key);
        if (floor == UNKNOWN) {
            floor = findFloor(x, y, z);
            floors.put(key, floor);
        }
        return floor;
    }

    private int findFloor(int x, int y, int z) {
        int floor = NO_GROUND;
        for (int cx = x; cx < x + size; cx++) {
            for (int cz = z; cz < z + size; cz++) {
                int column = column(cx, y, cz);
                if (column == BLOCKED) {
                    return BLOCKED;
                }
                floor = Math.max(floor, column);
            }
        }
        // 下落时整段都必须有净空。 The whole drop needs clearance.
        return floor != NO_GROUND && fits(x + size * 0.5, floor >> 8, Math.max(y, floor >> 8), z + size * 0.5)
                ? floor : BLOCKED;
    }

    private int column(int x, int y, int z) {
        long key = Hash.hashBlock(x, y, z);
        int column = columns.get(key);
        if (column == UNKNOWN) {
            column = findGround(x, y, z);
            columns.put(key, column);
        }
        return column;
    }

    private int findGround(int x, int y, int z) {
        BaseFullChunk chunk = loadedChunk(x >> 4, z >> 4);
        if (chunk == null) {
            return BLOCKED;
        }
        int min = Math.max(level.getMinBlockY(), y - MAX_DROP - 1);
        for (int groundY = Math.min(level.getMaxBlockY(), y); groundY >= min; groundY--) {
            int id = chunk.getBlockId(x & 15, groundY, z & 15);
            if (id == Block.AIR) {
                continue;
            }
            if (Block.isWater(id) && mode == Mode.ROAM && !startsInWater) {
                return BLOCKED;
            }
            if (isSurface(id)) {
                int surface = groundY;
                while (surface < level.getMaxBlockY() && isSurface(chunk.getBlockId(x & 15, surface + 1, z & 15))) {
                    surface++;
                }
                return surface << 8 | (Block.isWater(id) && body.avoidsWater() ? DETOUR : 0);
            }
            if (Block.isWater(id)) {
                continue; // 沿水底行走 walks on the bottom
            }
            if (isHarmful(id) || Block.isFence(id) || BlockTypes.isWall(id)) {
                return BLOCKED;
            }
            if (BlockTypes.isDoor(id)) {
                if (level.getBlock(chunk, x, groundY, z, false) instanceof BlockDoor door && door.isOpen()) {
                    continue;
                }
                return BLOCKED;
            }
            int passable = Block.passableState(id);
            if (passable == 1 || passable < 0 && level.getBlock(chunk, x, groundY, z, false).canPassThrough()) {
                continue;
            }
            if (Block.isFenceGate(id)) {
                return BLOCKED;
            }
            int cost = id == BlockID.MAGMA && !body.fireProof() || isBesideHarm(x, groundY, z) ? DETOUR : 0;
            return groundY + 1 << 8 | cost;
        }
        return NO_GROUND;
    }

    /** 能浮在上面的液体。 Liquid whose surface carries the body. */
    private boolean isSurface(int id) {
        return Block.isWater(id) && body.floats() || Block.isLava(id) && body.walksOnLava();
    }

    private boolean isHarmful(int id) {
        if (Block.isLava(id)) {
            return true;
        }
        return switch (id) {
            case BlockID.FIRE, BlockID.SOUL_FIRE, BlockID.CAMPFIRE_BLOCK, BlockID.SOUL_CAMPFIRE_BLOCK -> !body.fireProof();
            case BlockID.CACTUS, BlockID.SWEET_BERRY_BUSH, BlockID.WITHER_ROSE, BlockID.POWDER_SNOW -> true;
            default -> false;
        };
    }

    private boolean isBesideHarm(int x, int groundY, int z) {
        for (int i = 0; i < 4; i++) {
            int nx = x + (i == 0 ? 1 : i == 1 ? -1 : 0), nz = z + (i == 2 ? 1 : i == 3 ? -1 : 0);
            BaseFullChunk chunk = loadedChunk(nx >> 4, nz >> 4);
            if (chunk == null) {
                continue;
            }
            for (int y = groundY; y <= groundY + 1 && y <= level.getMaxBlockY(); y++) {
                int id = chunk.getBlockId(nx & 15, y, nz & 15);
                if (id != Block.AIR && isHarmful(id) && !isSurface(id)) {
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * 沿直线行走，返回到达时的脚底高度；遇到障碍、危险、水或陡坡时返回低于世界底部的值。
     * <p>
     * Walks along a line and returns the level of the feet at its end. Obstacles, harm, water and steep ground give a
     * value below the world.
     */
    private int walkStraight(Vector3 from, int y, Vector3 to) {
        double dx = to.x - from.x, dz = to.z - from.z;
        int steps = (int) Math.ceil(Math.sqrt(dx * dx + dz * dz) / Math.max(0.25, Math.min(0.5, radius * 2)));
        double x = from.x, z = from.z;
        for (int i = 1; i <= steps; i++) {
            double nx = from.x + dx * i / steps, nz = from.z + dz * i / steps;
            int ground = NO_GROUND;
            for (int cx = (int) Math.floor(nx - radius); cx <= (int) Math.floor(nx + radius); cx++) {
                for (int cz = (int) Math.floor(nz - radius); cz <= (int) Math.floor(nz + radius); cz++) {
                    int column = column(cx, y, cz);
                    if (column == BLOCKED || column == NO_GROUND || (column & COST_MASK) != 0
                            || column >> 8 < y - 1 || Block.isWater(idAt(new BlockVector3(cx, column >> 8, cz)))) {
                        return BLOCKED;
                    }
                    ground = Math.max(ground, column >> 8);
                }
            }
            if (ground > y && !fits(x, ground, ground, z) || !fits(nx, ground, Math.max(y, ground), nz)) {
                return BLOCKED;
            }
            x = nx;
            z = nz;
            y = ground;
        }
        return y;
    }

    private boolean fits(double x, int feet, int highest, double z) {
        for (int cx = (int) Math.floor(x - radius) >> 4; cx <= (int) Math.floor(x + radius) >> 4; cx++) {
            for (int cz = (int) Math.floor(z - radius) >> 4; cz <= (int) Math.floor(z + radius) >> 4; cz++) {
                if (loadedChunk(cx, cz) == null) {
                    return false;
                }
            }
        }
        double top = highest + body.height();
        if (top > level.getMaxBlockY() + 1) {
            return false;
        }
        // 空实体参数避免工作线程读取实体当前区块。 Omit the entity hint to avoid reading a moving chunk pointer.
        return !level.hasCollision(null, new SimpleAxisAlignedBB(x - radius, feet, z - radius,
                x + radius, top, z + radius), false);
    }

    boolean terrainChanged() {
        for (var it = versions.long2LongEntrySet().fastIterator(); it.hasNext();) {
            var entry = it.next();
            long key = entry.getLongKey();
            BaseFullChunk chunk = level.getChunkIfLoaded(Level.getHashX(key), Level.getHashZ(key));
            if (chunk == null || !chunk.isGenerated() || chunk.getModificationVersion() != entry.getLongValue()) {
                return true;
            }
        }
        return false;
    }

    private BaseFullChunk loadedChunk(int x, int z) {
        BaseFullChunk chunk = level.getChunkIfLoaded(x, z);
        if (chunk == null || !chunk.isGenerated()) {
            return null;
        }
        versions.putIfAbsent(Level.chunkHash(x, z), chunk.getModificationVersion());
        return chunk;
    }

    /** 宽体以多列的中心为准。 Wide bodies stand on the centre of several columns. */
    private BlockVector3 cellOf(Vector3 point) {
        double shift = size * 0.5 - 0.5;
        return new BlockVector3((int) Math.floor(point.x - shift), (int) Math.floor(point.y),
                (int) Math.floor(point.z - shift));
    }

    private Vector3 centre(BlockVector3 cell) {
        return new Vector3(cell.x + size * 0.5, cell.y, cell.z + size * 0.5);
    }

    private ArrayList<Node> nodes(Step last, boolean arrived) {
        ArrayList<Vector3> corners = new ArrayList<>();
        if (last.parent() != null) {
            corners.add(arrived ? goal : centre(last.cell()));
        } else if (!goal.equals(origin)) {
            corners.add(goal);
        }
        Step child = last;
        for (Step step = last.parent(); step != null && step.parent() != null; step = step.parent()) {
            BlockVector3 a = step.parent().cell(), b = step.cell(), c = child.cell();
            if (a.y != b.y || b.y != c.y || b.x - a.x != c.x - b.x || b.z - a.z != c.z - b.z) {
                corners.add(centre(b));
            }
            child = step;
        }
        corners.add(origin);
        Collections.reverse(corners);
        ArrayList<Node> nodes = new ArrayList<>();
        nodes.add(new Node(origin));
        for (int i = 0; i + 1 < corners.size();) {
            // 能直走就跳过中间的拐点。 Skip corners that can be cut by walking straight.
            int next = i + 1;
            while (next + 1 < corners.size() && walkStraight(corners.get(i), corners.get(i).getFloorY(),
                    corners.get(next + 1)) == corners.get(next + 1).getFloorY()) {
                next++;
            }
            nodes.add(new Node(corners.get(next)));
            i = next;
        }
        for (int i = 1; i < nodes.size(); i++) {
            nodes.get(i).setParent(nodes.get(i - 1));
        }
        return nodes;
    }
}
