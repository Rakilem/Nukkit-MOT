package cn.nukkit.math;

/**
 * Xoroshiro128++ 随机数生成器，与 Java 中同名的算法得到相同的数。
 * Java 的实现在 jdk.random 模块里，精简的 JRE 没有这个模块，所以不能依赖它。
 * <p>
 * The random number generator Xoroshiro128++. It yields the same numbers as the algorithm of this name in Java, whose
 * implementation lives in the module jdk.random. Trimmed Java runtimes lack that module, so nothing may depend on it.
 */
public final class Xoroshiro128PlusPlus {

    private static final long SILVER_RATIO = 0x6A09E667F3BCC909L;
    private static final long GOLDEN_RATIO = 0x9E3779B97F4A7C15L;

    private long state0;
    private long state1;

    public Xoroshiro128PlusPlus(long seed) {
        long base = seed ^ SILVER_RATIO;
        this.state0 = mix(base);
        this.state1 = mix(base + GOLDEN_RATIO);
    }

    public long nextLong() {
        long s0 = this.state0;
        long s1 = this.state1;
        long result = Long.rotateLeft(s0 + s1, 17) + s0;
        s1 ^= s0;
        this.state0 = Long.rotateLeft(s0, 49) ^ s1 ^ (s1 << 21);
        this.state1 = Long.rotateLeft(s1, 28);
        return result;
    }

    private static long mix(long value) {
        value = (value ^ (value >>> 30)) * 0xBF58476D1CE4E5B9L;
        value = (value ^ (value >>> 27)) * 0x94D049BB133111EBL;
        return value ^ (value >>> 31);
    }
}
