package cn.nukkit.entity.route;

/**
 * 寻路所需的身体数据。
 * <p>
 * What the search for a walking route needs to know about a body.
 *
 * @param width       宽度 width in blocks
 * @param height      高度 height in blocks
 * @param floats      浮在水面而不是沿水底行走 floats in water instead of walking on the bottom
 * @param avoidsWater 尽量绕开水 prefers a detour over water
 * @param fireProof   不怕火 fire does not hurt it
 * @param walksOnLava 能在熔岩上行走 walks on the surface of lava
 */
public record WalkingProfile(double width, double height, boolean floats, boolean avoidsWater, boolean fireProof,
                             boolean walksOnLava) {
}
