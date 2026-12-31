package cn.nukkit.entity.route;

import cn.nukkit.entity.Entity;
import cn.nukkit.entity.EntityWalking;
import cn.nukkit.entity.route.WalkingSearch.Mode;
import cn.nukkit.math.Vector3;

import java.util.Objects;

/**
 * @author zzz1999 @ MobPlugin
 */
public class WalkerRouteFinder extends SimpleRouteFinder {
    private static final int CHECK_INTERVAL = 10;
    private static final int RETRY_DELAY = 40;
    private WalkingSearch pending;
    private Vector3 tracked;
    private WalkingSearch active;
    private int nextCheck;
    private int retryAfter;
    private int lastProgress;
    private double bestDistance;
    private boolean ended;

    public WalkerRouteFinder(EntityWalking entity) {
        this(entity, null);
    }

    public WalkerRouteFinder(EntityWalking entity, Vector3 start) {
        this(entity, start, null);
    }

    public WalkerRouteFinder(EntityWalking entity, Vector3 start, Vector3 destination) {
        super(entity);
        this.start = start;
        this.destination = destination;
    }

    @Override
    public void search() {
        WalkingSearch work;
        synchronized (this) {
            if (searching || pending != null && isSearching()) {
                return;
            }
            pending = null;
            Vector3 goal = destination != null ? destination : entity.getTarget();
            if (goal == null) {
                resetNodes();
                finished = true;
                return;
            }
            work = new WalkingSearch(this, start != null ? start : entity, goal,
                    goal instanceof Entity ? Mode.FOLLOW : Mode.EXACT);
            searching = true;
            finished = false;
            interrupt = false;
        }
        try {
            work.run();
            synchronized (this) {
                if (!interrupt) {
                    publish(work);
                }
            }
        } finally {
            finished = true;
            searching = false;
        }
    }

    @Override
    public synchronized void resetNodes() {
        super.resetNodes();
        pending = null;
        tracked = null;
        active = null;
        ended = false;
    }

    private void publish(WalkingSearch work) {
        nodes.clear();
        nodes.addAll(work.result);
        current = 0;
        reachable = !nodes.isEmpty();
        work.result = null;
        active = work;
        bestDistance = Double.POSITIVE_INFINITY;
    }

    /**
     * 已走到半路终点，或没有可走的路线。
     * <p>
     * Whether the end of an approximate route was reached, or there is no way to go.
     */
    public synchronized boolean hasEnded() {
        return ended;
    }

    @Override
    public synchronized boolean hasArrivedNode(Vector3 vec) {
        Node node = getCurrentNode();
        return node != null && hasNext() && isNear(vec, node.getVector3());
    }

    /** 窄的身体走得更靠近拐点，以免蹭到墙角。 Narrow bodies walk closer to a corner to keep clear of the wall. */
    private boolean isNear(Vector3 position, Vector3 point) {
        double width = entity.getWidth() * entity.getScale();
        double reach = width > 0.75 ? width / 2 : 0.75 - width / 2;
        return Math.abs(position.x - point.x) < reach && Math.abs(position.z - point.z) < reach;
    }

    /**
     * 只在实体更新时接收异步结果，换目标、传送或跨世界后丢弃旧路线。
     * <p>
     * Accept worker results on the entity tick only, discarding stale targets and teleports.
     */
    public synchronized Vector3 waypoint(Vector3 target) {
        return waypoint(target, target instanceof Entity ? Mode.FOLLOW : Mode.EXACT);
    }

    /**
     * 朝某处闲逛：走到能到达的最近处，不会主动下水。没有路线时返回 null。
     * <p>
     * Strolls towards a spot: goes as near as possible without entering water. Null while there is no route.
     */
    public synchronized Vector3 roam(Vector3 spot) {
        return waypoint(spot, Mode.ROAM);
    }

    private Vector3 waypoint(Vector3 target, Mode mode) {
        if (level != entity.getLevel()) {
            setLevel(entity.getLevel());
        }
        Vector3 goal = destination != null ? destination : target;
        if (goal instanceof Entity other && (other.closed || !other.isAlive() || other.getLevel() != level)) {
            goal = null;
        }
        boolean changed = goal instanceof Entity || tracked instanceof Entity
                ? goal != tracked : !Objects.equals(goal, tracked);
        if (changed) {
            if (isSearching()) {
                interrupt();
            }
            pending = null;
            nodes.clear();
            current = 0;
            active = null;
            reachable = true;
            finished = false;
            ended = false;
            tracked = goal;
            // 追踪、闲逛与逃跑立即寻路，否则会愣一下或直冲进坑里。
            // Following, strolling and fleeing need a route at once instead of hesitating or running into a pit.
            nextCheck = mode == Mode.EXACT ? entity.age + Math.floorMod(entity.getId(), CHECK_INTERVAL) : entity.age;
        }
        if (goal == null) {
            return null;
        }
        if (pending != null && !isSearching()) {
            acceptResult(goal);
        }
        if (hasArrivedNode(entity)) {
            current++;
            bestDistance = Double.POSITIVE_INFINITY;
        }
        boolean approximate = active != null && active.partial;
        Vector3 point = hasNext() || approximate && hasCurrentNode() ? nodes.get(current).getVector3() : goal;
        if (!hasNext() && (approximate || mode == Mode.ROAM) && active != null && isNear(entity, point)) {
            ended = true;
        }
        double distance = point.distanceSquared(entity);
        if (distance < bestDistance) {
            bestDistance = distance;
            lastProgress = entity.age;
        }
        if (!isSearching() && entity.age >= nextCheck && !(ended && mode == Mode.ROAM)
                && goal.distanceSquared(entity) > 1) {
            requestIfNeeded(goal, mode);
        }
        return !reachable || ended || mode == Mode.ROAM && active == null ? null : point;
    }

    private void acceptResult(Vector3 goal) {
        WalkingSearch work = pending;
        pending = null;
        finished = true;
        if (interrupt || work.result == null || work.level != level || work.goal.distanceSquared(goal) > 4
                || work.origin.distanceSquared(entity) >= 1
                // 闲逛与追踪的路线很短命，地形频繁变化时也要能走。
                // Routes to roam or follow are short-lived and have to work where the terrain keeps changing.
                || work.mode == Mode.EXACT && work.terrainChanged()) {
            return;
        }
        publish(work);
        ended = !reachable && work.mode == Mode.ROAM;
        if (!reachable || work.partial) {
            retryAfter = entity.age + RETRY_DELAY;
        }
    }

    private void requestIfNeeded(Vector3 goal, Mode mode) {
        nextCheck = entity.age + CHECK_INTERVAL;
        if (active != null && active.goal.distanceSquared(goal) < 1 && !active.terrainChanged()) {
            if ((!reachable || active.partial) && entity.age < retryAfter) {
                return;
            }
            if (reachable && !entity.isCollidedHorizontally && entity.age - lastProgress < 2 * CHECK_INTERVAL) {
                return;
            }
        }
        pending = new WalkingSearch(this, start != null ? start : entity, goal, mode);
        finished = false;
        RouteFinderThreadPool.executeRouteFinderThread(new RouteFinderSearchTask(this, pending));
    }
}
