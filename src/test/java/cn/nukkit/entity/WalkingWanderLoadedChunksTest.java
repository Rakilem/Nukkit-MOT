package cn.nukkit.entity;

import cn.nukkit.MockServer;
import cn.nukkit.entity.passive.EntityCow;
import cn.nukkit.level.GameRules;
import cn.nukkit.level.Level;
import cn.nukkit.level.format.FullChunk;
import cn.nukkit.level.format.LevelProvider;
import cn.nukkit.level.vibration.VibrationManager;
import cn.nukkit.math.Vector3;
import cn.nukkit.nbt.tag.*;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.lang.reflect.Field;
import java.util.Collections;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class WalkingWanderLoadedChunksTest {
    @BeforeAll
    static void init() { MockServer.init(); }

    /** 闲逛目标附近的地形由寻路读取，那里只看已加载的区块。 The terrain is read by the route search, which only looks at loaded chunks. */
    @ParameterizedTest
    @ValueSource(doubles = {15.5, -5.5})
    void wanderTargetsAreChosenWithoutTouchingChunks(double position) throws Exception {
        for (int i = 0; i < 100; i++) {
            Fixture f = new Fixture(position, position);
            f.cow.scan();
            Vector3 target = f.cow.wanderTarget();
            assertNotNull(target);
            assertTrue(Math.abs(target.x - position) <= 10 && Math.abs(target.z - position) <= 10, target::toString);
            verify(f.level, never()).getChunkIfLoaded(anyInt(), anyInt());
            verify(f.level, never()).getChunk(anyInt(), anyInt());
            verify(f.level, never()).getChunk(anyInt(), anyInt(), anyBoolean());
            verify(f.level, never()).getHighestBlockAt(anyInt(), anyInt());
        }
    }

    private static final class Cow extends EntityCow {
        Cow(FullChunk chunk, CompoundTag nbt) { super(chunk, nbt); }
        void scan() { checkTarget(); }
        Vector3 wanderTarget() { return target; }
    }

    private static final class Fixture {
        final Level level = mock(Level.class);
        final Cow cow;
        Fixture(double x, double z) throws Exception {
            when(level.getServer()).thenReturn(MockServer.get());
            when(level.getMinBlockY()).thenReturn(-64);
            when(level.getMaxBlockY()).thenReturn(319);
            when(level.getGameRules()).thenReturn(GameRules.getDefault());
            when(level.getChunkPlayers(anyInt(), anyInt())).thenReturn(Collections.emptyMap());
            when(level.getNearbyEntities(any(), any(), anyBoolean(), anyBoolean())).thenReturn(new Entity[0]);
            when(level.getVibrationManager()).thenReturn(mock(VibrationManager.class));
            Field field = Level.class.getDeclaredField("isBeingConverted");
            field.setAccessible(true);
            field.setBoolean(level, true);
            FullChunk chunk = mock(FullChunk.class);
            when(chunk.getX()).thenReturn(((int) Math.floor(x)) >> 4);
            when(chunk.getZ()).thenReturn(((int) Math.floor(z)) >> 4);
            LevelProvider provider = mock(LevelProvider.class);
            when(chunk.getProvider()).thenReturn(provider);
            when(provider.getLevel()).thenReturn(level);
            CompoundTag nbt = new CompoundTag()
                    .putList(new ListTag<DoubleTag>("Pos").add(new DoubleTag("", x)).add(new DoubleTag("", 64)).add(new DoubleTag("", z)))
                    .putList(new ListTag<DoubleTag>("Motion").add(new DoubleTag("", 0)).add(new DoubleTag("", 0)).add(new DoubleTag("", 0)))
                    .putList(new ListTag<FloatTag>("Rotation").add(new FloatTag("", 0)).add(new FloatTag("", 0)));
            cow = new Cow(chunk, nbt);
            clearInvocations(level);
        }
    }
}
