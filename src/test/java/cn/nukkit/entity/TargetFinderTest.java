package cn.nukkit.entity;

import cn.nukkit.Player;
import cn.nukkit.block.Block;
import cn.nukkit.entity.mob.*;
import cn.nukkit.entity.passive.EntityCow;
import cn.nukkit.entity.passive.EntityIronGolem;
import cn.nukkit.entity.passive.EntityVillager;
import cn.nukkit.event.entity.EntityDamageByEntityEvent;
import cn.nukkit.event.entity.EntityDamageEvent;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class TargetFinderTest {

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
    void hostileMobsHaveToSeeTheirTarget() {
        EntityZombie zombie = this.arena.spawn(EntityZombie.class, -8.5, 64, 0.5);
        Player player = this.arena.player(8.5, 64, 0.5);
        assertSame(player, TargetFinder.find(zombie));
        this.arena.fill(0, 64, -32, 0, 67, 31, Block.STONE);
        assertNull(TargetFinder.find(zombie));
        this.arena.fill(0, 65, 0, 0, 65, 0, Block.AIR);
        assertSame(player, TargetFinder.find(zombie), "through a window");
    }

    @Test
    void theNearestVisiblePlayerIsChosen() {
        EntityZombie zombie = this.arena.spawn(EntityZombie.class, 0.5, 64, 0.5);
        Player far = this.arena.player(12.5, 64, 0.5);
        Player hidden = this.arena.player(-4.5, 64, 0.5);
        Player near = this.arena.player(0.5, 64, 7.5);
        this.arena.fill(-3, 64, -3, -3, 67, 3, Block.STONE);
        assertSame(near, TargetFinder.find(zombie));
        near.closed = true;
        assertSame(far, TargetFinder.find(zombie));
        assertNotSame(hidden, TargetFinder.find(zombie));
    }

    @Test
    void creativePlayersAreLeftAlone() {
        EntityZombie zombie = this.arena.spawn(EntityZombie.class, 0.5, 64, 0.5);
        Player player = this.arena.player(5.5, 64, 0.5);
        when(player.isSurvival()).thenReturn(false);
        assertNull(TargetFinder.find(zombie));
        when(player.isAdventure()).thenReturn(true);
        assertSame(player, TargetFinder.find(zombie));
    }

    @Test
    void sneakingShortensTheNoticingDistance() {
        EntityZombie zombie = this.arena.spawn(EntityZombie.class, -15.5, 64, 0.5);
        Player player = this.arena.player(15.5, 64, 0.5);
        assertSame(player, TargetFinder.find(zombie), "31 of 35 blocks");
        when(player.isSneaking()).thenReturn(true);
        assertNull(TargetFinder.find(zombie), "28 blocks while sneaking");
        zombie.setTarget(player);
        assertTrue(zombie.targetOption(player, zombie.distanceSquared(player)), "sneaking does not shake off a pursuer");
    }

    @Test
    void mobsHuntTheirNaturalPrey() {
        EntityCow cow = this.arena.spawn(EntityCow.class, 2.5, 64, 0.5);
        EntityVillager villager = this.arena.spawn(EntityVillager.class, 9.5, 64, 0.5);
        EntityZombie zombie = this.arena.spawn(EntityZombie.class, 0.5, 64, 0.5);
        assertSame(villager, TargetFinder.find(zombie), "not the cow, although it is closer");
        Player player = this.arena.player(14.5, 64, 3.5);
        assertSame(player, TargetFinder.find(zombie), "players come first");
        assertNull(TargetFinder.find(this.arena.spawn(EntitySkeleton.class, 2.5, 64, 25.5)));
        assertTrue(cow.isAlive());
    }

    @Test
    void golemsSparePlayersAndCreepers() {
        this.arena.player(2.5, 64, 0.5);
        this.arena.spawn(EntityCreeper.class, 4.5, 64, 0.5);
        EntityZombie zombie = this.arena.spawn(EntityZombie.class, 8.5, 64, 0.5);
        assertSame(zombie, TargetFinder.find(this.arena.spawn(EntityIronGolem.class, 0.5, 64, 0.5)));
        assertNull(TargetFinder.find(this.arena.spawn(EntityIronGolem.class, -12.5, 64, 0.5)), "out of range");
    }

    @Test
    void aTargetOutOfSightIsForgotten() {
        EntitySkeleton skeleton = this.arena.spawn(EntitySkeleton.class, 0.5, 64, 0.5);
        this.arena.player(8.5, 64, 0.5);
        this.arena.run(20);
        assertNotNull(skeleton.getTarget());
        this.arena.fill(6, 64, -2, 10, 68, 2, Block.STONE);
        this.arena.fill(7, 64, -1, 9, 67, 1, Block.AIR);
        this.arena.run(40);
        assertNotNull(skeleton.getTarget(), "remembered for three seconds");
        this.arena.run(60);
        assertNull(skeleton.getTarget());
    }

    @Test
    void aTargetThatWentToAnotherLevelIsForgotten() {
        EntityZombie zombie = this.arena.spawn(EntityZombie.class, 0.5, 64, 0.5);
        Player player = this.arena.player(2.5, 64, 0.5);
        Player builder = this.arena.player(0.5, 64, 20.5);
        when(builder.isSurvival()).thenReturn(false);
        this.arena.run(20);
        assertSame(player, zombie.getTarget());
        this.arena.leave(player);
        clearInvocations(player);
        this.arena.run(40);
        assertNotSame(player, zombie.getTarget());
        verify(player, never()).attack(any());
    }

    @Test
    void attackedMobsTurnAgainstTheirAttacker() {
        EntityZombie zombie = this.arena.spawn(EntityZombie.class, 0.5, 64, 0.5);
        EntitySkeleton skeleton = this.arena.spawn(EntitySkeleton.class, 6.5, 64, 0.5);
        assertNull(TargetFinder.find(zombie));
        zombie.attack(new EntityDamageByEntityEvent(skeleton, zombie,
                EntityDamageEvent.DamageCause.PROJECTILE, 1));
        assertSame(skeleton, zombie.getTarget());
    }

    @Test
    void groupsDefendTheirMembers() {
        Player player = this.arena.player(3.5, 90, 0.5);
        EntityHoglin first = this.arena.spawn(EntityHoglin.class, 0.5, 64, 0.5);
        EntityHoglin second = this.arena.spawn(EntityHoglin.class, 8.5, 64, 0.5);
        EntityHoglin remote = this.arena.spawn(EntityHoglin.class, 25.5, 64, 0.5);
        first.attack(new EntityDamageByEntityEvent(player, first,
                EntityDamageEvent.DamageCause.PROJECTILE, 1));
        assertSame(player, first.getTarget());
        assertSame(player, second.getTarget());
        assertNull(remote.getTarget());
    }
}
