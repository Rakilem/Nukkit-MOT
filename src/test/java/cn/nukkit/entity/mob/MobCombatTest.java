package cn.nukkit.entity.mob;

import cn.nukkit.MockServer;
import cn.nukkit.Player;
import cn.nukkit.block.Block;
import cn.nukkit.entity.Entity;
import cn.nukkit.entity.MobArena;
import cn.nukkit.entity.passive.EntityCow;
import cn.nukkit.entity.passive.EntityIronGolem;
import cn.nukkit.entity.projectile.EntityArrow;
import cn.nukkit.event.entity.EntityDamageByEntityEvent;
import cn.nukkit.event.entity.EntityDamageEvent;
import cn.nukkit.level.format.FullChunk;
import cn.nukkit.nbt.tag.CompoundTag;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.*;

/** 真实小世界中的战斗行为。 Behavior in combat, in a small real level. */
@Timeout(60)
class MobCombatTest {

    private MobArena arena;

    @BeforeEach
    void setUp(@TempDir Path directory) throws IOException {
        this.arena = new MobArena(directory, 2);
    }

    @AfterEach
    void tearDown() {
        this.arena.close();
    }

    private static boolean isIgnited(EntityCreeper creeper) {
        return creeper.getDataFlag(Entity.DATA_FLAGS, Entity.DATA_FLAG_IGNITED);
    }

    @ParameterizedTest
    @ValueSource(ints = {64, 69, 59})
    void skeletonsAimAtPlayersAboveAndBelow(int y) {
        when(MockServer.get().getDifficulty()).thenReturn(3); // 最准 at their best
        this.arena.register(EntityArrow.class);
        this.arena.fill(3, 55, -8, 31, 63, 8, Block.AIR);
        this.arena.set(9, y - 1, 0, Block.STONE);
        Player player = this.arena.player(9.5, y, 0.5);
        EntitySkeleton skeleton = this.arena.spawn(EntitySkeleton.class, 2.5, 64, 0.5);
        skeleton.setTarget(player);
        this.arena.run(500);
        verify(player, atLeast(5)).attack(argThat(event -> event.getCause() == EntityDamageEvent.DamageCause.PROJECTILE));
    }

    @Test
    void spidersClimbTheWallBetweenThemAndTheirTarget() {
        Player player = this.arena.player(6.5, 64, 0.5);
        this.arena.fill(3, 64, -32, 3, 67, 31, Block.STONE);
        EntitySpider spider = this.arena.spawn(EntitySpider.class, 0.5, 64, 0.5);
        spider.setTarget(player);
        this.arena.run(50);
        assertTrue(spider.y > 65.5, spider::toString);
        this.arena.run(100);
        assertTrue(spider.x > 4, spider::toString);
    }

    @Test
    void creepersCalmDownWhenTheirTargetHides() {
        Player player = this.arena.player(2.5, 64, 0.5);
        EntityCreeper creeper = this.arena.spawn(EntityCreeper.class, 0.5, 64, 0.5);
        this.arena.run(12);
        assertTrue(isIgnited(creeper));
        assertEquals(0.5, creeper.x, 0.3, "stands still while it hisses");
        this.arena.fill(-1, 64, -1, 1, 67, 1, Block.STONE);
        this.arena.fill(0, 64, 0, 0, 66, 0, Block.AIR);
        this.arena.run(15);
        assertFalse(isIgnited(creeper));
        assertSame(player, creeper.getTarget(), "but it remembers the player for a while");
    }

    @Test
    void creakingsWakeUpWhenSeenAndFreezeWhileWatched() {
        Player player = this.arena.player(0.5, 64, 0.5);
        player.yaw = 180;
        EntityCreaking creaking = this.arena.spawn(EntityCreaking.class, 0.5, 64, 9.5);
        creaking.stayTime = 1000;
        this.arena.run(60);
        assertNull(creaking.getTarget(), "harmless until somebody looks at it");

        player.yaw = 0;
        this.arena.run(60);
        assertEquals(9.5, creaking.z, 1.0E-6);
        verify(player, never()).attack(any());

        player.yaw = 180;
        this.arena.run(60);
        assertTrue(creaking.z < 3, creaking::toString);
        this.arena.run(60);
        verify(player, atLeastOnce()).attack(any());

        player.yaw = 0;
        clearInvocations(player);
        this.arena.run(100);
        verify(player, never()).attack(any());
    }

    @Test
    void endermenGetAngryAtPlayersWhoStareAtThem() {
        Player player = this.arena.player(0.5, 64, 0.5);
        EntityEnderman enderman = this.arena.spawn(EntityEnderman.class, 0.5, 64, 12.5);
        this.arena.look(player, enderman, true);
        this.arena.run(40, i -> this.arena.look(player, enderman, true));
        assertFalse(enderman.isAngry());
        this.arena.run(20, i -> this.arena.look(player, enderman, false));
        assertTrue(enderman.isAngry());
        this.arena.run(100);
        verify(player, atLeastOnce()).attack(any());
    }

    @Test
    void wolvesHuntAsAPack() {
        Player player = this.arena.player(9.5, 64, 9.5);
        EntityWolf hurt = this.arena.spawn(EntityWolf.class, 0.5, 64, 0.5);
        EntityWolf mate = this.arena.spawn(EntityWolf.class, 3.5, 64, 0.5);
        this.arena.run(20);
        assertNull(mate.getTarget());
        hurt.attack(new EntityDamageByEntityEvent(player, hurt, EntityDamageEvent.DamageCause.ENTITY_ATTACK, 1));
        this.arena.run(5);
        assertSame(player, hurt.getTarget());
        assertSame(player, mate.getTarget());
        this.arena.run(150);
        verify(player, atLeast(3)).attack(any());
    }

    @Test
    void petsHelpTheirOwner() {
        Player owner = this.arena.player(0.5, 64, 0.5);
        EntityWolf pet = this.arena.spawn(EntityWolf.class, 3.5, 64, 0.5);
        pet.setOwner(owner);
        EntityWolf sitting = this.arena.spawn(EntityWolf.class, 3.5, 64, 3.5);
        sitting.setOwner(owner);
        sitting.setSitting(true);
        EntityWolf stray = this.arena.spawn(EntityWolf.class, 3.5, 64, 6.5);
        EntityCow cow = this.arena.spawn(EntityCow.class, 6.5, 64, 0.5);
        cow.attack(new EntityDamageByEntityEvent(owner, cow, EntityDamageEvent.DamageCause.ENTITY_ATTACK, 1));
        assertSame(cow, pet.getTarget());
        assertNull(sitting.getTarget());
        assertNull(stray.getTarget());
        this.arena.run(400);
        assertTrue(cow.getHealth() < 9, () -> "health " + cow.getHealth());
    }

    @Test
    void ironGolemsThrowTheirVictimsUp() {
        this.arena.player(0.5, 90, 20.5);
        EntityIronGolem golem = this.arena.spawn(EntityIronGolem.class, 0.5, 64, 0.5);
        EntityZombie zombie = this.arena.spawn(EntityZombie.class, 6.5, 64, 0.5);
        zombie.setMaxHealth(200);
        zombie.setHealth(200);
        double[] highest = {0};
        this.arena.run(200, i -> highest[0] = Math.max(highest[0], zombie.closed ? 0 : zombie.y));
        assertTrue(highest[0] > 65.5, () -> "highest point " + highest[0]);
        assertTrue(zombie.getHealth() < zombie.getMaxHealth());
        assertTrue(golem.isAlive());
    }

    /** 仓库外的子类可能重写了没有参数的 checkJump。 Subclasses outside this repository may override checkJump without arguments. */
    public static class CustomSlime extends EntitySlime {
        private int decisions;

        public CustomSlime(FullChunk chunk, CompoundTag nbt) {
            super(chunk, nbt);
        }

        @Override
        protected boolean checkJump() {
            this.decisions++;
            return super.checkJump();
        }
    }

    @Test
    void customHopsKeepWorking() {
        this.arena.player(12.5, 64, 0.5);
        CustomSlime slime = this.arena.spawn(CustomSlime.class, 0.5, 64, 0.5);
        this.arena.run(100);
        assertTrue(slime.decisions > 50, () -> "decisions: " + slime.decisions);
        assertTrue(slime.x > 2, slime::toString);
    }

    @Test
    void slimesHop() {
        Player player = this.arena.player(12.5, 64, 0.5);
        EntitySlime slime = this.arena.spawn(EntitySlime.class, 0.5, 64, 0.5);
        int[] airborne = {0};
        this.arena.run(300, i -> airborne[0] += slime.onGround ? 0 : 1);
        assertTrue(airborne[0] > 40, () -> "ticks in the air: " + airborne[0]);
        assertTrue(MobArena.distance(slime, player) < 6, slime::toString);
    }
}
