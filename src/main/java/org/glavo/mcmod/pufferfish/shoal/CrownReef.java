// Copyright (c) 2026 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish.shoal;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.BubbleColumnBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import org.glavo.mcmod.pufferfish.PufferfishBlocks;
import org.jetbrains.annotations.NotNullByDefault;

import static java.lang.Math.abs;
import static java.lang.Math.max;
import static java.lang.Math.min;
import static net.minecraft.world.level.block.Blocks.*;

/// Chunk-clipped masonry. Horizontal coordinates are relative to the return well, heights are absolute.
@NotNullByDefault
final class CrownReef {
    /// The current feature pass.
    private final WorldGenLevel level;
    /// Offset of this reef from the navigation grid.
    private final ShoalTerrain.Site site;
    /// First local column of this chunk.
    private final int left;
    /// First local row of this chunk.
    private final int north;

    /// Binds the clipping rectangle to the closest well.
    private CrownReef(WorldGenLevel level, ChunkPos chunk) {
        this.level = level;
        site = ShoalTerrain.site(chunk.getMiddleBlockX(), chunk.getMiddleBlockZ());
        left = chunk.getMinBlockX() - site.x();
        north = chunk.getMinBlockZ() - site.z();
    }

    /// The monumental crown appears once. The smaller halls repeat in outlying valleys.
    static void decorate(WorldGenLevel level, ChunkPos chunk) {
        var reef = new CrownReef(level, chunk);
        if (reef.site.arrival()) {
            if (reef.overlaps(-104, -104, 88, 88)) reef.garden();
            if (reef.overlaps(-21, -66, 5, -37)) reef.quay();
            if (reef.overlaps(-45, 4, 45, 48)) reef.guardian();
        }
        if (reef.overlaps(-17, -17, 17, 17)) reef.hall();
    }

    /// Checks whether this slice includes any part of an inclusive rectangle.
    private boolean overlaps(int x1, int z1, int x2, int z2) {
        return left <= x2 && north <= z2 && left + 15 >= x1 && north + 15 >= z1;
    }

    /// Places a state only during its owning chunk's pass.
    private void put(int x, int y, int z, BlockState state) {
        if (!overlaps(x, z, x, z)) return;
        var pos = new BlockPos(site.x() + x, y, site.z() + z);
        level.setBlock(pos, state, Block.UPDATE_CLIENTS);
        if (state.is(TidalBlocks.TIDE_FAN_CORAL.get())) level.scheduleTick(pos, state.getBlock(), 1);
    }

    /// Places a default block state.
    private void put(int x, int y, int z, Block block) {
        put(x, y, z, block.defaultBlockState());
    }

    /// Fills the intersection of a cuboid with this chunk.
    private void fill(int x1, int y1, int z1, int x2, int y2, int z2, Block block) {
        for (int x = max(left, x1); x <= min(left + 15, x2); x++) {
            for (int z = max(north, z1); z <= min(north + 15, z2); z++) {
                for (int y = y1; y <= y2; y++) put(x, y, z, block);
            }
        }
    }

    /// A living fringe around the clear water between the dock and the crown.
    private void garden() {
        var random = level.getLevel().getChunkSource().randomState();
        for (int x = left; x < left + 16; x++) for (int z = north; z < north + 16; z++) {
            int bx = x + site.x(), bz = z + site.z();
            if (abs(bx) > 96 || abs(bz) > 96 || abs(x) < 21 && abs(z) < 23) continue;
            int bed = ShoalTerrain.floor(random, bx, bz);
            if (bed > 123 || bed < 70) continue;
            long sample = Mth.getSeed(bx, bed, bz);
            if (Math.floorMod(sample, 17) == 0) {
                put(x, bed + 1, z, TidalBlocks.coral());
            } else if (Math.floorMod(sample, 7) == 0) {
                put(x, bed + 1, z, SEAGRASS);
            } else if (Math.floorMod(sample, 37) == 0) {
                fill(x, bed + 1, z, x, bed + 2, z, (sample & 1) == 0 ? FIRE_CORAL_BLOCK : BUBBLE_CORAL_BLOCK);
                put(x, bed + 3, z, SEA_PICKLE);
            }
        }
    }

    /// Dry crescent stone landing with a copper moon gate at world (0, 133, -52).
    private void quay() {
        for (int x = -12; x <= 12; x++) {
            int edge = -48 + abs(x) / 2;
            int width = 14 - abs(x) / 2;
            fill(x - 8, 126, edge - width, x - 8, 129, edge, SANDSTONE);
            fill(x - 8, 130, edge - width, x - 8, 130, edge, abs(x) == 3 ? WAXED_CUT_COPPER : CALCITE);
            if (abs(x) <= 7) put(x - 8, 130, -56, x % 3 == 0 ? SEA_LANTERN : PRISMARINE_BRICKS);
        }
        for (int x = -7; x <= 7; x++) for (int y = -2; y <= 7; y++) {
            int d = x * x + y * y;
            if (d < 23 || d > 52) continue;
            fill(x - 8, y + 133, -61, x - 8, y + 133, -59, DARK_PRISMARINE);
            put(x - 8, y + 133, -59, x == 0 || y == 0 || abs(x) == y ? SEA_LANTERN
                    : d < 36 ? WAXED_CUT_COPPER : PufferfishBlocks.ANCIENT_PRISMARINE.get());
        }
        for (int z = -48; z <= -37; z++) {
            int y = 130 - (z + 48) / 4;
            fill(-10, y, z, -6, y, z, PRISMARINE_BRICKS);
            for (int side = -1; side <= 1; side += 2) {
                int x = -8 + side * 3;
                put(x, y, z, WAXED_WEATHERED_CUT_COPPER);
                if ((z + 48) % 5 == 0) {
                    fill(x, 95, z, x, y, z, DARK_PRISMARINE);
                    put(x, y + 1, z, SEA_LANTERN);
                }
            }
        }
    }

    /// A copper circuit encircling three vanes. The well opens when the flow reaches the reward fan.
    private void hall() {
        for (int x = max(-16, left); x <= min(16, left + 15); x++) {
            for (int z = max(-16, north); z <= min(16, north + 15); z++) {
                int d = x * x + z * z;
                if (d > 256) continue;
                fill(x, 60, z, x, 63, z, DARK_PRISMARINE);
                boolean band = d >= 210 || d >= 48 && d <= 65;
                put(x, 64, z, band ? WAXED_CUT_COPPER : PRISMARINE_BRICKS);
                if (band && (x == 0 || z == 0 || abs(x) == abs(z))) put(x, 64, z, SEA_LANTERN);
                if (d >= 206 && d <= 244 && (abs(x) >= 5 || z > 0)) {
                    put(x, 74, z, WAXED_WEATHERED_CUT_COPPER);
                    put(x, 75, z, WAXED_CUT_COPPER);
                    if (abs(x) == abs(z) || x == 0 || z == 0) {
                        fill(x, 65, z, x, 73, z, DARK_PRISMARINE);
                        put(x, 72, z, SEA_LANTERN);
                    }
                }
            }
        }
        put(0, 64, 0, DARK_PRISMARINE);
        fill(-4, 64, -4, 2, 64, -4, WAXED_CUT_COPPER);
        fill(2, 64, -4, 2, 64, 0, WAXED_CUT_COPPER);
        put(-4, 65, -4, TidalBlocks.vane(Direction.EAST).setValue(BlockStateProperties.LIT, true));
        put(2, 65, -4, TidalBlocks.vane(Direction.EAST));
        put(2, 65, 0, TidalBlocks.vane(Direction.NORTH));
        for (int side = -1; side <= 1; side += 2) {
            fill(-1, 65, -4 + side, -1, 66, -4 + side, WAXED_WEATHERED_CUT_COPPER);
            fill(2 + side, 65, -2, 2 + side, 66, -2, WAXED_WEATHERED_CUT_COPPER);
            put(2 + side, 67, 0, WAXED_WEATHERED_CUT_COPPER);
            put(2, 67, side, WAXED_WEATHERED_CUT_COPPER);
        }
        put(-1, 66, -4, SEA_LANTERN);
        put(2, 66, -2, SEA_LANTERN);
        put(2, 68, 0, SEA_LANTERN);
        put(2, 69, 0, TidalBlocks.rewardCoral());
        shafts();
    }

    /// A tide lane, permanent escape bubbles, and five open-bottom diving bells.
    private void shafts() {
        put(-8, 64, 0, SOUL_SAND);
        for (int y = 65; y <= 127; y++) {
            put(-8, y, 0, BUBBLE_COLUMN.defaultBlockState().setValue(BubbleColumnBlock.DRAG_DOWN, false));
        }
        for (int y = 68; y < 128; y += 12) {
            for (int x = -2; x <= 2; x++) for (int z = -2; z <= 2; z++) {
                if (max(abs(x), abs(z)) != 2) continue;
                put(x, y, z - 10, x == 0 || z == 0 ? SEA_LANTERN : WAXED_CUT_COPPER);
            }
            fill(-8, y + 1, -12, -4, y + 5, -8, PRISMARINE_BRICKS);
            fill(-7, y + 1, -11, -5, y + 4, -9, AIR);
            fill(-4, y + 2, -11, -4, y + 3, -9, CYAN_STAINED_GLASS);
            put(-6, y + 5, -10, SEA_LANTERN);
            put(-3, y, -10, CALCITE);
        }
        for (int side = -1; side <= 1; side += 2) {
            fill(2 * side, 65, -12, 2 * side, 116, -12, WAXED_WEATHERED_CUT_COPPER);
        }
    }

    /// A submerged version of the temple idol. Only the five peaks and the halo breach the surface.
    private void guardian() {
        Block carved = PufferfishBlocks.ANCIENT_PRISMARINE.get();
        for (int x = max(-36, left); x <= min(36, left + 15); x++) {
            int ax = abs(x);
            for (int y = -34; y <= 34; y++) {
                int d = x * x + y * y;
                if (d < 31 * 31 || d > 34 * 34) continue;
                fill(x, 108 + y, 38, x, 108 + y, 40, DARK_PRISMARINE);
                put(x, 108 + y, 37, x == 0 || y == 0 || ax == abs(y) ? SEA_LANTERN
                        : d < 33 * 33 ? WAXED_CUT_COPPER : WAXED_WEATHERED_CUT_COPPER);
            }
            if (ax > 21) continue;
            for (int z = max(11, north); z <= min(37, north + 15); z++) {
                int az = abs(z - 24);
                if (ax + az > 29) continue;
                int height = min(17, min(31 - ax, 24 - az));
                int crown = 107 + height;
                fill(x, 107 - height, z, x, 103, z, ax % 5 == 0 ? WAXED_WEATHERED_CUT_COPPER : PRISMARINE_BRICKS);
                fill(x, 104, z, x, crown, z, (ax + az) % 6 == 0 ? DARK_PRISMARINE : carved);
                if (ax <= 15 && az <= 8) arcade(x, z, 107 - height);
            }
        }
        for (int i = -2; i <= 2; i++) {
            int peak = 143 - abs(i) * 5;
            int cx = i * 8;
            for (int y = 118; y <= peak; y++) {
                int r = min(5, (peak - y + 2) / 4);
                for (int x = -r; x <= r; x++) for (int z = -r; z <= r; z++) {
                    if (abs(x) + abs(z) > r * 3 / 2) continue;
                    Block rock = (x + z + y) % 4 == 0 ? PRISMARINE : DARK_PRISMARINE;
                    if (x == 0 && z == -r) rock = y == peak ? CALCITE : WAXED_WEATHERED_CUT_COPPER;
                    put(cx + x, y, 21 + z, rock);
                }
            }
        }
        for (int side = -1; side <= 1; side += 2) {
            wing(side, carved);
            eye(side, carved);
        }
        // The lips shelter a dry gallery entered from below the lower jaw.
        fill(-6, 98, 7, 6, 104, 13, DARK_PRISMARINE);
        fill(-5, 99, 6, 5, 103, 6, WAXED_OXIDIZED_CUT_COPPER);
        fill(-4, 101, 6, 4, 101, 6, POLISHED_BLACKSTONE);
        fill(-4, 98, 8, 4, 100, 12, WATER);
        fill(-4, 101, 8, 4, 103, 12, AIR);
        fill(-4, 101, 7, 4, 103, 7, CYAN_STAINED_GLASS);
        put(0, 104, 10, SEA_LANTERN);
        fill(-1, 114, 8, 1, 120, 12, WAXED_CUT_COPPER);
        put(0, 118, 8, SEA_LANTERN);
    }

    /// A barrel vault links the hall to the open sea through the base of the statue.
    private void arcade(int x, int z, int ceiling) {
        int ax = abs(x), az = abs(z - 24);
        int spring = ax >= 9 ? 65 : 84 - ax * ax / 8;
        boolean rib = az == 8 || az == 0;
        if (ax >= 9) {
            fill(x, 55, z, x, 64, z, DARK_PRISMARINE);
            // The side doorways let swimmers leave the gallery before the far end.
            if (az >= 2 && az <= 6) spring = 74 - abs(az - 4);
        } else {
            fill(x, 62, z, x, 64, z, ax == 7 ? WAXED_CUT_COPPER : PRISMARINE_BRICKS);
        }
        fill(x, 65, z, x, spring - 1, z, WATER);
        fill(x, spring, z, x, ceiling, z, rib ? DARK_PRISMARINE : PRISMARINE_BRICKS);
        if (rib) {
            put(x, spring, z, ax % 4 == 0 ? SEA_LANTERN : WAXED_CUT_COPPER);
            fill(x, 87, z, x, 88, z, WAXED_WEATHERED_CUT_COPPER);
            if (ax == 9 || ax == 14) {
                fill(x, 65, z, x, 85, z, PufferfishBlocks.ANCIENT_PRISMARINE.get());
                for (int y = 68; y <= 84; y += 8) put(x, y, z, SEA_LANTERN);
            }
        }
    }

    /// A daylight slit above a sheltered air pocket in each cheek.
    private void eye(int side, Block carved) {
        for (int i = 2; i <= 18; i++) {
            int x = i * side;
            int brow = 113 + i / 6;
            fill(x, 106, 10, x, brow, 14, DARK_PRISMARINE);
            if (i >= 4 && i <= 15) {
                fill(x, 107, 10, x, brow, 10, POLISHED_BLACKSTONE);
                if (i >= 6 && i <= 13) fill(x, 110, 10, x, 111, 10, LIGHT_BLUE_STAINED_GLASS);
            }
            fill(x, brow, 8, x, brow + 1, 13, carved);
            put(x, brow + 2, 8, WAXED_CUT_COPPER);
            put(x, brow + 2, 9, WAXED_WEATHERED_CUT_COPPER);
        }
        int x = 10 * side;
        fill(x - (side < 0 ? 3 : 4), 110, 11, x + (side < 0 ? 4 : 3), 111, 11, SEA_LANTERN);
        fill(x - 3, 102, 11, x + 3, 105, 15, WATER);
        fill(x - 3, 106, 12, x + 3, 108, 15, WATER);
        fill(x - 3, 109, 12, x + 3, 112, 15, AIR);
        fill(x - 3, 109, 11, x + 3, 109, 11, SEA_LANTERN);
        put(x, 101, 11, SEA_LANTERN);
    }

    /// Spreading fins and angled spines recall the guardian above the temple gate.
    private void wing(int side, Block carved) {
        for (int i = 0; i <= 25; i++) {
            int x = side * (19 + i), z = 21 + i / 4;
            int upper = 112 + i / 2, lower = 100 - i / 3;
            if (i < 22) fill(x, lower, z, x, upper, z + 1, DARK_PRISMARINE);
            for (int rib = -2; rib <= 2; rib++) {
                int y = 106 + rib * (6 + i / 2) / 2;
                fill(x, y, z - 1, x, y + 1, z + 1, carved);
                put(x, y, z - 2, i % 9 == 4 ? SEA_LANTERN : WAXED_CUT_COPPER);
            }
        }
        for (int rank = -1; rank <= 1; rank++) for (int i = 0; i <= 10; i++) {
            int x = (16 + i) * side, y = 106 + rank * (9 + i / 2);
            int r = 2 - i / 4;
            if (side < 0 && rank < 0 && i > 6) break;
            fill(x - r, y - r, 14 - i, x + r, y + r, 16 - i, i > 7 ? CALCITE
                    : i > 5 ? WAXED_CUT_COPPER : DARK_PRISMARINE);
        }
    }
}
