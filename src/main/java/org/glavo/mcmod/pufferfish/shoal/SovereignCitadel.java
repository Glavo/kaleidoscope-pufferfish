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

/// A flooded court with a ribbed dome, a bell on its north side and an open western descent.
@NotNullByDefault
final class SovereignCitadel {
    /// The first court lies east of the arrival reef, between two return wells.
    private static final BlockPos FIRST = new BlockPos(328, 45, 56);
    /// Each repeat has the same clearance from the wells and the elevated basins.
    private static final int SPACING = 1024;
    /// The seabed below the stepped foundation.
    private static final int BED = 39;
    /// Horizontal distance west from the court to its descent shaft.
    private static final int SHAFT = 32;
    /// Local generation region.
    private final WorldGenLevel level;
    /// First flooded block above the mosaic at the center of the court.
    private final BlockPos origin;
    /// Western edge of the owning chunk relative to the court.
    private final int left;
    /// Northern edge of the owning chunk relative to the court.
    private final int north;

    /// Binds all writes to the chunk currently being decorated.
    private SovereignCitadel(WorldGenLevel level, ChunkPos chunk) {
        this.level = level;
        origin = center(chunk.getMiddleBlockX(), chunk.getMiddleBlockZ());
        left = chunk.getMinBlockX() - origin.getX();
        north = chunk.getMinBlockZ() - origin.getZ();
    }

    /// Signed distance to the nearest repeat along one axis, including negative world coordinates.
    private static int offset(int coordinate, int first) {
        return Math.floorMod(coordinate - first + SPACING / 2, SPACING) - SPACING / 2;
    }

    /// Returns the common reference point for the boss, the bell and all four controls.
    static BlockPos center(int x, int z) {
        return new BlockPos(x - offset(x, FIRST.getX()), FIRST.getY(), z - offset(z, FIRST.getZ()));
    }

    /// Keeps the entire basin and a margin around the entrance clear of unrelated features.
    static boolean reserved(int x, int z) {
        int dx = offset(x, FIRST.getX()), dz = offset(z, FIRST.getZ());
        return dx * dx + dz * dz <= 64 * 64;
    }

    /// Only the first sky pool has a long navigational trail to its neighboring court.
    static boolean trail(int x, int z) {
        return x >= 96 && x <= FIRST.getX() - SHAFT && abs(z - FIRST.getZ()) <= 20;
    }

    /// Preserves a swim lane beneath the surface markers and eases the shelf down into the basin.
    static int floor(int x, int z, int baseFloor) {
        if (trail(x, z)) {
            int edge = max(104 - x, abs(z - FIRST.getZ()) - 12);
            baseFloor = min(baseFloor, 110 + max(0, edge) * 2);
        }
        if (!reserved(x, z)) return baseFloor;
        int dx = offset(x, FIRST.getX()), dz = offset(z, FIRST.getZ());
        double t = Mth.clamp((Math.sqrt(dx * dx + dz * dz) - 43) / 21, 0, 1);
        return (int) Math.round(Mth.lerp(t * t * (3 - 2 * t), BED, baseFloor));
    }

    /// Uses only the owning chunk's columns, regardless of neighbor generation order.
    static void decorate(WorldGenLevel level, ChunkPos chunk) {
        var court = new SovereignCitadel(level, chunk);
        if (court.origin.equals(FIRST) && court.intersects(-224, -12, -SHAFT, 12)) court.procession();
        if (court.intersects(-39, -9, -28, 9)) court.descent();
        if (!court.intersects(-32, -32, 32, 32)) return;
        court.rotunda();
        court.controls();
    }

    /// Tests an inclusive rectangle in local coordinates.
    private boolean intersects(int x1, int z1, int x2, int z2) {
        return left <= x2 && left + 15 >= x1 && north <= z2 && north + 15 >= z1;
    }

    /// Places a block at absolute elevation, clipped horizontally to this chunk.
    private void put(int x, int y, int z, BlockState state) {
        if (intersects(x, z, x, z)) {
            level.setBlock(new BlockPos(origin.getX() + x, y, origin.getZ() + z), state, Block.UPDATE_CLIENTS);
        }
    }

    /// Places an unmodified masonry block.
    private void put(int x, int y, int z, Block block) {
        put(x, y, z, block.defaultBlockState());
    }

    /// Fills an inclusive vertical span.
    private void column(int x, int bottom, int top, int z, Block block) {
        for (int y = bottom; y <= top; y++) put(x, y, z, block);
    }

    /// The copper spine passes under each hoop. Paired sweeping ribs form a fish skeleton from above.
    private void procession() {
        for (int x = max(-224, left); x <= min(-SHAFT - 4, left + 15); x++) {
            put(x, 115, 0, x % 8 == 0 ? SEA_LANTERN : WAXED_WEATHERED_CUT_COPPER);
        }
        for (int x = -224; x <= -48; x += 16) {
            if (!intersects(x, -12, x + 6, 12)) continue;
            for (int z = -6; z <= 6; z++) for (int h = -6; h <= 6; h++) {
                int d = z * z + h * h;
                if (d >= 25 && d <= 38) {
                    put(x, 121 + h, z, z == 0 || h == 0 ? SEA_LANTERN : WAXED_CUT_COPPER);
                }
            }
            for (int side = -1; side <= 1; side += 2) {
                for (int i = 1; i <= 12; i++) {
                    int bend = i * i / 24;
                    int rise = i / 2;
                    // Overlap adjacent steps so that the fins remain connected at the tips.
                    column(x + bend, 115 + rise, 116 + rise, side * i, i == 12 ? SEA_LANTERN : CALCITE);
                    put(x + bend, 116 + rise, side * (i - 1), WAXED_WEATHERED_CUT_COPPER);
                }
            }
        }
    }

    /// Seven lit horizontal hoops lead down to the west gate, with air every eleven blocks.
    private void descent() {
        for (int y = 54; y <= 120; y += 11) {
            for (int dx = -4; dx <= 4; dx++) for (int dz = -4; dz <= 4; dz++) {
                int d = dx * dx + dz * dz;
                if (d >= 12 && d <= 21) {
                    put(dx - SHAFT, y, dz, dx == 0 || dz == 0 ? SEA_LANTERN : WAXED_CUT_COPPER);
                }
            }
            for (int dx = -2; dx <= 2; dx++) for (int dz = -2; dz <= 2; dz++) {
                shelter(dx - SHAFT, y + 1, dz - 6, -dz, dx);
            }
        }
        for (int side = -1; side <= 1; side += 2) {
            column(-SHAFT - 3, BED + 1, 120, side * 3, DARK_PRISMARINE);
            for (int y = 54; y <= 120; y += 11) put(-SHAFT - 3, y, side * 3, SEA_LANTERN);
        }
        put(-SHAFT - 6, BED, 0, SOUL_SAND);
        var lift = BUBBLE_COLUMN.defaultBlockState().setValue(BubbleColumnBlock.DRAG_DOWN, false);
        for (int y = BED + 1; y < 128; y++) put(-SHAFT - 6, y, 0, lift);
    }

    /// An open bottom lets swimmers surface in a dry pocket behind a narrow glass window.
    private void shelter(int x, int bottom, int z, int depth, int side) {
        boolean wall = max(abs(depth), abs(side)) == 2;
        column(x, bottom, bottom + 2, z, wall ? PRISMARINE_BRICKS : AIR);
        if (depth == -2 && abs(side) < 2) put(x, bottom + 1, z, CYAN_STAINED_GLASS);
        put(x, bottom + 3, z, depth == 0 && side == 0 ? SEA_LANTERN : WAXED_OXIDIZED_CUT_COPPER);
        if (wall && side == 0) put(x, bottom, z, SEA_LANTERN);
    }

    /// Builds the same eighth of the court on either side of every cardinal passage.
    private void rotunda() {
        for (int x = left; x < left + 16; x++) for (int z = north; z < north + 16; z++) {
            int d = max(abs(x), abs(z)), t = min(abs(x), abs(z));
            double radius = Math.sqrt(x * x + z * z);
            if (radius > 33) continue;
            int top = 44 - max(0, (int) radius - 28);
            column(x, BED + 1, top - 1, z, DARK_PRISMARINE);
            put(x, top, z, mosaic(d, t, (int) radius));
            if (radius < 8 || radius > 30) continue;
            dome(x, z, d, t, (int) radius);
            if (d >= 23 && d <= 26 && t <= 7) gateway(x, z, d, t);
            if (d >= 14 && d <= 22 && t >= 14) pinnacle(x, z, d - 18, t - 18);
            if (t >= 5 && t <= 11 && d >= 11 && d <= 22) rib(x, z, d, t);
            if (d >= 17 && d <= 21 && t >= 5 && t <= 9) shelter(x, 49, z, d - 19, t - 7);
        }
    }

    /// Four copper tracks meet at a compass rose with a second ring linking the bell to the gates.
    private static Block mosaic(int d, int t, int ring) {
        if (ring > 28) return ring % 2 == 0 ? DARK_PRISMARINE : PRISMARINE_BRICKS;
        if (t == 0 || d == t) {
            if (ring == 0 || ring == 9 || ring == 18 || ring == 26) return SEA_LANTERN;
            return t == 0 ? WAXED_CUT_COPPER : WAXED_WEATHERED_CUT_COPPER;
        }
        if (ring == 9 || ring == 18 || ring == 26) return WAXED_CUT_COPPER;
        if (ring == 10 || ring == 19 || ring == 27 || d + t == 5) return DARK_PRISMARINE;
        if (ring == 13 && t <= 2) return WAXED_WEATHERED_CUT_COPPER;
        return (d / 4 + t / 4) % 2 == 0 ? PRISMARINE_BRICKS : PRISMARINE;
    }

    /// Copper-trimmed stone lintels with a tall pointed opening on each side.
    private void gateway(int x, int z, int d, int t) {
        int lintel = t > 5 ? 45 : 60 - t - t * t / 6;
        boolean trim = d == 23 || d == 26;
        column(x, lintel, 63, z, trim ? DARK_PRISMARINE : PRISMARINE_BRICKS);
        if (trim) {
            column(x, lintel, lintel + 1, z, t == 0 ? SEA_LANTERN : WAXED_CUT_COPPER);
            if (t == 6) {
                column(x, 46, 60, z, PufferfishBlocks.ANCIENT_PRISMARINE.get());
                for (int y = 47; y <= 59; y += 6) put(x, y, z, SEA_LANTERN);
            }
        }
    }

    /// Broad stone fins shield swimmers at floor level and sweep outward into the upper gallery.
    private void rib(int x, int z, int d, int t) {
        for (int h = 0; h < 19; h++) {
            int bend = max(0, h - 8);
            int face = 12 + bend * bend / 12;
            int edge = 6 + bend / 3;
            if (abs(t - edge) > 1 || d < face - 1 || d > face + 1) continue;
            Block stone = t == edge ? PufferfishBlocks.ANCIENT_PRISMARINE.get() : DARK_PRISMARINE;
            if (d == face - 1) stone = t == edge && h % 5 == 2 ? SEA_LANTERN : WAXED_WEATHERED_CUT_COPPER;
            put(x, 45 + h, z, stone);
        }
    }

    /// Sixteen lit rafters run from a double outer cornice to a hollow copper oculus.
    private void dome(int x, int z, int d, int t, int ring) {
        boolean spoke = t <= 1 || d - t <= 1 || abs(d - t * 2) <= 2;
        if (ring >= 21 && ring <= 27) {
            column(x, 64, 65, z, DARK_PRISMARINE);
            put(x, 66, z, WAXED_WEATHERED_CUT_COPPER);
            if (ring == 21 || ring == 27) {
                put(x, 63, z, spoke ? SEA_LANTERN : WAXED_CUT_COPPER);
                put(x, 67, z, WAXED_CUT_COPPER);
            }
        }
        if (spoke && ring >= 9 && ring <= 24) {
            int y = 89 - ring;
            column(x, y, y + 2, z, PufferfishBlocks.ANCIENT_PRISMARINE.get());
            put(x, y + 3, z, ring % 5 == 0 ? SEA_LANTERN : WAXED_CUT_COPPER);
        }
        if (ring >= 8 && ring <= 10) {
            column(x, 79, 83, z, DARK_PRISMARINE);
            put(x, 78, z, spoke ? SEA_LANTERN : WAXED_CUT_COPPER);
            put(x, 84, z, WAXED_CUT_COPPER);
        }
    }

    /// Four fluted watchtowers rise above the open dome, each tapering to a white finial.
    private void pinnacle(int x, int z, int dx, int dz) {
        int radius = max(abs(dx), abs(dz));
        if (abs(dx) + abs(dz) > 6) return;
        int peak = 94 - radius * 5;
        boolean flute = dx == 0 || dz == 0;
        column(x, 45, peak, z, flute ? PufferfishBlocks.ANCIENT_PRISMARINE.get() : DARK_PRISMARINE);
        for (int y = 49; y <= peak; y += 10) {
            put(x, y, z, flute ? SEA_LANTERN : WAXED_OXIDIZED_CUT_COPPER);
        }
        put(x, peak, z, WAXED_CUT_COPPER);
        put(x, peak + 1, z, radius == 0 ? SEA_LANTERN : CALCITE);
    }

    /// The vane lanes run straight to the center. A smaller halo singles out the northern bell.
    private void controls() {
        for (var side : Direction.Plane.HORIZONTAL) {
            int x = side.getStepX() * 13, z = side.getStepZ() * 13;
            put(x, 45, z, WAXED_CUT_COPPER);
            put(x, 46, z, SovereignBlocks.VANE.get().defaultBlockState()
                    .setValue(BlockStateProperties.HORIZONTAL_FACING, side.getClockWise()));
        }
        for (int x = -4; x <= 4; x++) for (int h = -4; h <= 4; h++) {
            int d = x * x + h * h;
            if (d >= 10 && d <= 18) {
                put(x, 48 + h, -19, x == 0 || h == 0 ? SEA_LANTERN : WAXED_CUT_COPPER);
            }
        }
        put(0, 45, -18, WAXED_CUT_COPPER);
        put(0, 46, -18, SovereignBlocks.BELL.get().defaultBlockState());
    }
}
