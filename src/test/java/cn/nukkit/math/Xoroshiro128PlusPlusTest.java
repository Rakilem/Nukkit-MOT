package cn.nukkit.math;

import org.junit.jupiter.api.Test;

import java.util.random.RandomGenerator;
import java.util.random.RandomGeneratorFactory;

import static org.junit.jupiter.api.Assertions.assertEquals;

class Xoroshiro128PlusPlusTest {

    /** 开发用的 JDK 带有 jdk.random 模块，可作对照。 A JDK for development has the module jdk.random to compare with. */
    @Test
    void yieldsTheSameNumbersAsJava() {
        RandomGeneratorFactory<RandomGenerator> java = RandomGeneratorFactory.of("Xoroshiro128PlusPlus");
        long[] seeds = {0, 1, -1, 42, 3129871, Integer.MIN_VALUE, Integer.MAX_VALUE, Long.MIN_VALUE, Long.MAX_VALUE};
        for (long seed : seeds) {
            this.compare(java, seed);
        }
        Xoroshiro128PlusPlus more = new Xoroshiro128PlusPlus(5);
        for (int i = 0; i < 1000; i++) {
            this.compare(java, more.nextLong());
        }
    }

    private void compare(RandomGeneratorFactory<RandomGenerator> java, long seed) {
        RandomGenerator expected = java.create(seed);
        Xoroshiro128PlusPlus actual = new Xoroshiro128PlusPlus(seed);
        for (int i = 0; i < 20; i++) {
            assertEquals(expected.nextLong(), actual.nextLong(), "seed " + seed);
        }
    }
}
