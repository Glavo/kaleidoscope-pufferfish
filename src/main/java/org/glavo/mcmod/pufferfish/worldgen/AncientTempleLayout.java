// Copyright (c) 2026 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish.worldgen;

import java.util.Arrays;
import net.minecraft.world.level.block.Block;
import org.glavo.mcmod.pufferfish.PufferfishBlocks;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Unmodifiable;

import static java.lang.Math.abs;
import static java.lang.Math.max;
import static java.lang.Math.min;
import static net.minecraft.world.level.block.Blocks.*;
import static org.glavo.mcmod.pufferfish.worldgen.AncientPufferfishTemplePiece.HEIGHT;
import static org.glavo.mcmod.pufferfish.worldgen.AncientPufferfishTemplePiece.RADIUS;

/// The submerged palace, viewed from the north. Coordinates are relative to the center of its seabed.
@NotNullByDefault
final class AncientTempleLayout {
    /// Width of the square enclosing the four corner towers.
    private static final int WIDTH = RADIUS * 2 + 1;
    /// Carved stone used for the oldest parts of the shrine.
    private static final Block ANCIENT = PufferfishBlocks.ANCIENT_PRISMARINE.get();
    /// Excavation sites are seeded separately by the piece.
    private static final Block RELIC = PufferfishBlocks.SUSPICIOUS_ANCIENT_PRISMARINE.get();
    /// Shared plan, so adjoining chunks see the same final masonry without repeating construction.
    private static final Block @Unmodifiable [] PLAN = new AncientTempleLayout().blocks;
    /// Temporary construction surface. Only the finished plan escapes the builder.
    private final Block[] blocks = new Block[WIDTH * WIDTH * (HEIGHT + 1)];

    /// Builds the two wings around the central processional axis.
    private AncientTempleLayout() {
        Arrays.fill(blocks, STRUCTURE_VOID);
        terraces();
        for (int side = -1; side <= 1; side += 2) {
            tower(side * 24, -21, 21);
            tower(side * 24, 24, 25);
            gallery(side);
        }
        sanctuary();
        moonGate();
        gateway();
        idol();
    }

    /// Returns the final block, or structure void where the seabed and water should be left alone.
    static Block at(int x, int y, int z) {
        return PLAN[index(x, y, z)];
    }

    /// Keeps the blocks of each vertical column contiguous.
    private static int index(int x, int y, int z) {
        return ((z + RADIUS) * WIDTH + x + RADIUS) * (HEIGHT + 1) + y;
    }

    /// Places one block in the plan.
    private void put(int x, int y, int z, Block block) {
        blocks[index(x, y, z)] = block;
    }

    /// Fills an inclusive cuboid.
    private void fill(int x1, int y1, int z1, int x2, int y2, int z2, Block block) {
        for (int x = x1; x <= x2; x++) for (int z = z1; z <= z2; z++) {
            Arrays.fill(blocks, index(x, y1, z), index(x, y2, z) + 1, block);
        }
    }

    /// Measures distance along the edges of a square with chamfered corners.
    private static int octagon(int x, int z) {
        return max(max(abs(x), abs(z)), (2 * (abs(x) + abs(z)) + 2) / 3);
    }

    /// Sets the stepped plinth, twin reflecting pools, broad stair and sunburst pavement.
    private void terraces() {
        for (int x = -RADIUS; x <= RADIUS; x++) for (int z = -RADIUS; z <= RADIUS; z++) {
            int ax = abs(x);
            int edge = max(ax, abs(z - 1));
            boolean stair = z < -20 && ax <= 10;
            if (!stair && (edge > 31 || ax + abs(z - 1) > 56 || z < -20 && ax < 16)) continue;
            int top = stair ? (z + 32) / 3 : min(4, 1 + 2 * (31 - edge));
            boolean pool = ax >= 11 && ax <= 16 && z >= -22 && z <= -11;
            if (pool) top = 1;
            fill(x, 0, z, x, top, z, PRISMARINE);
            // Cut through shallow banks and keep the swimming lanes and the conduit submerged.
            fill(x, top + 1, z, x, 12, z, WATER);
            Block surface = PRISMARINE_BRICKS;
            if (edge >= 30 || pool || ax == 10 || ax == 14 || ax == 29) surface = DARK_PRISMARINE;
            if (ax <= 8 && z < 0) {
                surface = ax == 5 || ax == 8 || (ax + z + 32) % 8 == 0 ? DARK_PRISMARINE : PRISMARINE_BRICKS;
                if (stair && (z + 32) % 3 == 0) surface = PRISMARINE_BRICK_STAIRS;
            }
            if (ax == 6 && z < 0 && z % 4 == 0 || pool && ax == 13 && z % 5 == 0) surface = SEA_LANTERN;
            put(x, top, z, surface);
            if (stair && ax >= 9) {
                put(x, top + 1, z, DARK_PRISMARINE);
                if (ax == 9 && (z + 32) % 3 == 0) put(x, top + 2, z, SEA_LANTERN);
            }
        }
        for (int side = -1; side <= 1; side += 2) {
            for (int z = -18; z <= -10; z += 4) beacon(9 * side, 5, z, 3);
            for (int z = -12; z <= 16; z += 7) beacon(29 * side, 5, z, 3);
            for (int x = 4; x <= 16; x += 6) beacon(x * side, 5, 28, 3);
        }
    }

    /// Builds a freestanding lantern on a fluted stone footing.
    private void beacon(int x, int y, int z, int height) {
        fill(x, y, z, x, y + height - 1, z, DARK_PRISMARINE);
        put(x, y, z, CHISELED_DEEPSLATE);
        put(x, y + height - 1, z, SEA_LANTERN);
        put(x, y + height, z, DARK_PRISMARINE_SLAB);
    }

    /// A banded column with a broad foot and an inverted stepped capital.
    private void pillar(int x, int z, int base, int cap) {
        fill(x - 1, base, z - 1, x + 1, base, z + 1, DARK_PRISMARINE);
        fill(x, base + 1, z, x, cap - 1, z, PRISMARINE_BRICKS);
        put(x, base + 1, z, CHISELED_DEEPSLATE);
        put(x, cap - 2, z, SEA_LANTERN);
        put(x, cap - 1, z, WAXED_CUT_COPPER);
        fill(x - 1, cap, z - 1, x + 1, cap, z + 1, DARK_PRISMARINE);
    }

    /// A tiled pavilion roof with raised hips, copper ribs and lanterns under the curled eaves.
    private void roof(int cx, int cz, int y, int rx, int rz, int tiers) {
        for (int x = -rx; x <= rx; x++) for (int z = -rz; z <= rz; z++) {
            int dx = rx - abs(x), dz = rz - abs(z);
            int inset = min(dx, dz);
            int rise = min(tiers, inset / 2);
            int lift = max(0, 2 - (dx + dz) / 2);
            int h = y + rise + lift;
            boolean rib = dx == dz && inset <= 2 * tiers || x == 0 || z == 0;
            Block tile = rib ? WAXED_WEATHERED_CUT_COPPER : DARK_PRISMARINE;
            if (inset == 0 || rise < tiers && inset % 2 == 0) tile = rib ? WAXED_CUT_COPPER : DARK_PRISMARINE_SLAB;
            if (inset == 1 || rib || lift > 0 || inset > 0 && inset % 2 == 0 && rise < tiers) {
                put(cx + x, h - 1, cz + z, PRISMARINE_BRICKS);
            }
            put(cx + x, h, cz + z, tile);
            if (dx + dz == 0) {
                put(cx + x, h - 2, cz + z, SEA_LANTERN);
                put(cx + x, h + 1, cz + z, DARK_PRISMARINE_SLAB);
            }
        }
    }

    /// Twin open lantern chambers and a tapered light at each corner of the compound.
    private void tower(int cx, int cz, int peak) {
        int eaves = peak - 11;
        for (int x = -5; x <= 5; x++) for (int z = -5; z <= 5; z++) {
            int ring = octagon(x, z);
            if (ring > 5) continue;
            put(cx + x, 5, cz + z, ring == 5 ? DARK_PRISMARINE : PRISMARINE_BRICKS);
            if (ring <= 4) {
                put(cx + x, eaves, cz + z, PRISMARINE_BRICKS);
                put(cx + x, eaves - 1, cz + z, DARK_PRISMARINE);
            }
            if (ring == 4 && min(abs(x), abs(z)) >= 2) {
                fill(cx + x, 6, cz + z, cx + x, eaves - 2, cz + z, PRISMARINE_BRICKS);
                put(cx + x, 6, cz + z, ANCIENT);
            }
        }
        for (int sx = -1; sx <= 1; sx += 2) for (int sz = -1; sz <= 1; sz += 2) {
            pillar(cx + sx * 3, cz + sz * 3, 6, eaves);
            fill(cx + sx * 2, eaves + 1, cz + sz * 2, cx + sx * 2, peak - 4, cz + sz * 2, PRISMARINE_BRICKS);
        }
        beacon(cx, 6, cz, eaves - 7);
        roof(cx, cz, eaves + 1, 7, 7, 2);
        fill(cx, eaves + 3, cz, cx, peak - 4, cz, SEA_LANTERN);
        roof(cx, cz, peak - 4, 4, 4, 1);
        finial(cx, peak, cz);
    }

    /// Crowns a roof with a four-pointed gilded spire.
    private void finial(int x, int peak, int z) {
        fill(x - 1, peak - 3, z, x + 1, peak - 3, z, PRISMARINE_BRICKS);
        fill(x, peak - 3, z - 1, x, peak - 3, z + 1, PRISMARINE_BRICKS);
        put(x, peak - 2, z, WAXED_CUT_COPPER);
        put(x, peak - 1, z, SEA_LANTERN);
        put(x, peak, z, DARK_PRISMARINE_SLAB);
    }

    /// Each side chapel contains a raised relic altar and four buried finds beneath a barrel vault.
    private void gallery(int side) {
        int cx = side * 22;
        for (int x = -6; x <= 6; x++) for (int z = -5; z <= 17; z++) {
            int ax = abs(x), az = abs(z - 6);
            boolean end = az == 11;
            int ceiling = 12 + (6 - ax) / 2;
            if (ax == 6 || end) {
                fill(cx + x, 5, z, cx + x, ceiling, z, PRISMARINE_BRICKS);
                put(cx + x, 5, z, DARK_PRISMARINE);
                put(cx + x, 11, z, DARK_PRISMARINE);
                int door = end ? ax : az;
                if (door <= 2) {
                    fill(cx + x, 5, z, cx + x, 10 - door / 2, z, WATER);
                } else if (!end && az >= 5 && az <= 7) {
                    fill(cx + x, 7, z, cx + x, 9, z, CYAN_STAINED_GLASS);
                }
            }
            if (ax + az == 5 || ax == 4 || az == 9) put(cx + x, 4, z, DARK_PRISMARINE);
            if (az == 6 && ax % 2 == 0) put(cx + x, ceiling - 1, z, SEA_LANTERN);
            put(cx + x, ceiling, z, az % 5 == 0 ? ANCIENT : DARK_PRISMARINE);
        }
        for (int dx = -1; dx <= 1; dx += 2) {
            int x = cx + dx * 5;
            for (int z = -4; z <= 16; z += 5) {
                if (z != 6) pillar(x, z, 5, 11);
            }
            for (int dz = -1; dz <= 1; dz += 2) {
                put(cx + 3 * dx, 4, 6 + 3 * dz, RELIC);
                put(cx + 3 * dx, 4, 6 + 4 * dz, ANCIENT);
                put(cx + 2 * dx, 4, 6 + 3 * dz, ANCIENT);
            }
            // Paired waterlogged fish face into the approach, leaving the center safe to swim through.
            for (int z = -4; z <= -1; z += 3) {
                int spike = cx + dx * 2;
                fill(spike, 5, z, spike, 6, z, DARK_PRISMARINE);
                put(spike, 7, z, PufferfishBlocks.PLACED_FISH.get());
            }
            put(cx + dx, 5, -7, SEA_LANTERN);
        }
        fill(cx - 2, 5, 4, cx + 2, 5, 8, DARK_PRISMARINE);
        fill(cx - 1, 6, 5, cx + 1, 6, 7, ANCIENT);
        put(cx, 6, 6, RELIC);
        for (int dz = -2; dz <= 2; dz += 4) put(cx, 5, 6 + dz, SEA_LANTERN);
        roof(cx, 6, 12, 8, 13, 3);
        for (int z = -5; z <= 17; z++) put(cx, 16, z, z % 6 == 0 ? SEA_LANTERN : PRISMARINE_BRICKS);
    }

    /// Three tiers of colonnades and a vaulted cupola surround a broken pair of conduit hoops.
    private void sanctuary() {
        for (int x = -13; x <= 13; x++) for (int z = -13; z <= 13; z++) {
            int ring = octagon(x, z);
            if (ring > 13) continue;
            int wz = 8 + z;
            int aisle = min(abs(x), abs(z));
            Block tile = switch (ring) {
                case 6, 10, 13 -> DARK_PRISMARINE;
                case 7 -> aisle % 3 == 0 ? SEA_LANTERN : ANCIENT;
                default -> abs(x) == abs(z) ? WAXED_WEATHERED_CUT_COPPER : PRISMARINE_BRICKS;
            };
            put(x, 4, wz, tile);
            if (ring <= 5) put(x, 5, wz, DARK_PRISMARINE);
            if (ring <= 4) put(x, 6, wz, ring == 4 ? PRISMARINE_BRICKS : ANCIENT);
            if (ring == 3 && aisle == 0) put(x, 6, wz, SEA_LANTERN);
            if (ring == 12 && aisle > 3) {
                fill(x, 5, wz, x, 14, wz, PRISMARINE_BRICKS);
                if (aisle == 5 || aisle == 8) fill(x, 7, wz, x, 12, wz, CYAN_STAINED_GLASS);
                put(x, 6, wz, DARK_PRISMARINE);
                put(x, 13, wz, DARK_PRISMARINE);
            }
            if (ring == 11 && aisle < 4) fill(x, 14 - aisle, wz, x, 15, wz, ANCIENT);
            if (ring >= 9) put(x, 15, wz, DARK_PRISMARINE);
            if (ring == 9) {
                fill(x, 16, wz, x, 20, wz, aisle % 3 == 0 ? PRISMARINE_BRICKS : CYAN_STAINED_GLASS);
                if (aisle % 3 == 1) put(x, 18, wz, SEA_LANTERN);
            }
            if (ring <= 9) {
                int y = 20 + (9 - ring) / 2;
                put(x, y, wz, ring % 3 == 1 ? ANCIENT : DARK_PRISMARINE);
                if (ring == 5 && aisle == 0 || ring == 0) put(x, y - 1, wz, SEA_LANTERN);
            }
        }
        for (int sx = -1; sx <= 1; sx += 2) for (int sz = -1; sz <= 1; sz += 2) {
            pillar(6 * sx, 8 + 6 * sz, 5, 15);
            pillar(4 * sx, 8 + 11 * sz, 5, 14);
            pillar(11 * sx, 8 + 4 * sz, 5, 14);
            beacon(3 * sx, 6, 8 + 3 * sz, 3);
        }
        roof(0, 8, 15, 14, 14, 3);
        // Open the lower roof to the upper lantern chamber.
        for (int x = -8; x <= 8; x++) for (int z = -8; z <= 8; z++) {
            if (octagon(x, z) <= 8) fill(x, 15, 8 + z, x, 18, 8 + z, WATER);
        }
        roof(0, 8, 20, 11, 11, 4);
        finial(0, HEIGHT, 8);
        put(0, 7, 8, SEA_LANTERN);
        for (int x = -2; x <= 2; x++) for (int y = -2; y <= 2; y++) for (int z = -2; z <= 2; z++) {
            if (y == 2 && abs(x) + abs(z) < 2 && z != -1) continue;
            if ((x == 0 || z == 0) && max(max(abs(x), abs(z)), abs(y)) == 2) {
                put(x, 10 + y, 8 + z, ANCIENT);
            }
        }
        put(0, 10, 8, PufferfishBlocks.ANCIENT_CONDUIT.get());
    }

    /// The rear court frames a view of the open sea through a stepped moon gate.
    private void moonGate() {
        for (int x = -10; x <= 10; x++) {
            int ax = abs(x);
            fill(x, 5, 23, x, 5, 29, DARK_PRISMARINE);
            if (ax <= 8) fill(x, 6, 24, x, 6, 28, PRISMARINE_BRICKS);
            for (int y = -6; y <= 8; y++) {
                int d = x * x + y * y;
                if (d < 30 || d > 68) continue;
                Block trim = d < 42 ? WAXED_WEATHERED_CUT_COPPER : ANCIENT;
                fill(x, y + 11, 25, x, y + 11, 27, trim);
                if (ax == 0 || y == 0 || ax == abs(y)) {
                    fill(x, y + 11, 25, x, y + 11, 27, d < 48 ? SEA_LANTERN : WAXED_CUT_COPPER);
                }
            }
        }
        for (int side = -1; side <= 1; side += 2) {
            pillar(side * 9, 26, 6, 12);
            beacon(side * 9, 13, 26, 3);
        }
    }

    /// A triple arch supporting the guardian above the processional stair.
    private void gateway() {
        for (int side = -1; side <= 1; side += 2) {
            for (int z = -11; z <= -7; z += 4) {
                pillar(7 * side, z, 5, 13);
                pillar(14 * side, z, 5, 12);
            }
            fill(side * 7, 5, -10, side * 7, 13, -8, ANCIENT);
            roof(11 * side, -9, 13, 5, 4, 2);
            for (int d = 0; d <= 2; d++) {
                int x = (6 - d) * side;
                fill(x, 9 + d, -11, x, 12, -7, PRISMARINE_BRICKS);
                put(x, 9 + d, -11, DARK_PRISMARINE);
            }
        }
        fill(-7, 12, -11, 7, 12, -7, ANCIENT);
        fill(-8, 13, -12, 8, 13, -6, DARK_PRISMARINE);
    }

    /// A stone pufferfish with a ribbed belly, flared fins and a five-pointed crown.
    private void idol() {
        nimbus();
        for (int x = -7; x <= 7; x++) for (int y = -6; y <= 6; y++) for (int z = -5; z <= 5; z++) {
            int ax = abs(x), ay = abs(y), az = abs(z);
            if (ax + ay > 10 || ax + az > 10 || ay + az > 9 || ax + ay + az > 13) continue;
            Block stone = y >= 0 ? ANCIENT : y == -1 ? DARK_PRISMARINE : PRISMARINE_BRICKS;
            if (y < -1 && ax % 3 == 0) stone = WAXED_WEATHERED_CUT_COPPER;
            if (y > 0 && (ax + 2 * y + z) % 5 == 0) stone = DARK_PRISMARINE;
            put(x, y + 17, z - 15, stone);
        }
        for (int side = -1; side <= 1; side += 2) {
            fin(side);
            quills(side);
        }
        crown();
        mask();

        // The fins have weathered unevenly.
        put(13, 20, -13, CRACKED_DEEPSLATE_TILES);
        put(12, 19, -14, WAXED_OXIDIZED_CUT_COPPER);
        put(-12, 17, -13, CRACKED_DEEPSLATE_TILES);
        put(-14, 24, -14, WAXED_WEATHERED_CUT_COPPER);
    }

    /// A copper wheel with luminous seals, visible between the spines.
    private void nimbus() {
        for (int x = -13; x <= 13; x++) for (int y = -9; y <= 9; y++) {
            // A wide ellipse keeps the lower arc above the entrance and the upper arc below the height limit.
            int d = 9 * x * x + 16 * y * y;
            if (d < 32 * 32 || d >= 40 * 40) continue;
            fill(x, 18 + y, -10, x, 18 + y, -9, DARK_PRISMARINE);
            boolean seal = x == 0 || y == 0 || abs(x) == abs(y) || abs(x) == 2 * abs(y);
            Block copper = d < 36 * 36 ? WAXED_WEATHERED_CUT_COPPER : WAXED_CUT_COPPER;
            put(x, 18 + y, -11, seal ? SEA_LANTERN : copper);
        }
    }

    /// Sweeps the three fin rays out and back from an ochre shoulder.
    private void fin(int side) {
        for (int i = 0; i <= 10; i++) {
            int x = (6 + i) * side;
            int z = -15 + i / 3;
            int top = 18 + 3 * i / 4;
            int middle = 16 + i / 2;
            int bottom = 14 + i / 5;
            if (i <= 7) fill(x, bottom, z, x, top, z + 1, DEEPSLATE_TILES);
            if (i <= 8) fill(x, bottom, z - 1, x, bottom, z + 1, WAXED_WEATHERED_CUT_COPPER);
            if (i <= 9) {
                fill(x, middle - 1, z, x, middle, z + 1, DARK_PRISMARINE);
                put(x, middle, z - 1, i == 9 ? CALCITE : WAXED_CUT_COPPER);
            }
            fill(x, top - 1, z, x, top, z + 1, ANCIENT);
            put(x, top, z - 1, i == 10 ? YELLOW_TERRACOTTA : WAXED_CUT_COPPER);
        }
        put(side * 11, 18, -15, YELLOW_TERRACOTTA);
    }

    /// A collar of tapered ivory-tipped spines around the cheeks and jaw.
    private void quills(int side) {
        for (int i = 0; i <= 3; i++) {
            int x = side * (6 + i);
            int z = -18 - i;
            Block tip = i == 3 ? CALCITE : i == 2 ? WAXED_CUT_COPPER : DARK_PRISMARINE;
            for (int slope = -1; slope <= 1; slope++) {
                int y = 17 + slope * (3 + i);
                if (i < 3) fill(x, y - 1, z - 1, x, y + 1, z + 1, ANCIENT);
                fill(x, y, z - 1, x, y, z, tip);
            }
        }
        for (int y = 13; y <= 22; y += 9) {
            int x = side * 4;
            fill(x, y, -21, x, y, -18, DARK_PRISMARINE);
            put(x, y, -22, WAXED_CUT_COPPER);
            // The lower left quill has lost its tip.
            if (side > 0 || y == 22) put(x, y, -23, CALCITE);
        }
    }

    /// Five tapering spires rise from the brow, with a gold cap on the central spine.
    private void crown() {
        for (int i = -2; i <= 2; i++) {
            int base = 22 - abs(i);
            int x = i * 3;
            fill(x - 1, base, -17, x + 1, base + 2, -15, DARK_PRISMARINE);
            fill(x, base, -18, x, base + 2, -18, WAXED_CUT_COPPER);
            x += Integer.signum(i);
            fill(x, base + 2, -17, x, base + 4, -16, ANCIENT);
            put(x, base + 4, -17, i == -2 ? WAXED_WEATHERED_CUT_COPPER : WAXED_CUT_COPPER);
            put(x, base + 5, -17, i == 0 ? GOLD_BLOCK : CALCITE);
        }
    }

    /// Recessed lantern eyes under a stepped stone brow and a projecting, closed beak.
    private void mask() {
        for (int side = -1; side <= 1; side += 2) {
            for (int i = 1; i <= 6; i++) {
                int x = side * i;
                int brow = 19 + i / 4;
                fill(x, 17, -21, x, brow, -19, i == 1 || i == 6 ? DARK_PRISMARINE : POLISHED_BLACKSTONE);
                fill(x, brow, -22, x, brow + 1, -20, DEEPSLATE_TILES);
                put(x, brow + 1, -22, i == 1 ? YELLOW_TERRACOTTA : WAXED_CUT_COPPER);
                if (i >= 2 && i <= 4) {
                    put(x, 18, -20, SEA_LANTERN);
                    put(x, 18, -21, LIGHT_BLUE_STAINED_GLASS);
                }
                if (i >= 3) {
                    int rim = i < 5 ? 16 : 17;
                    fill(x, 16, -21, x, rim, -19, ANCIENT);
                    put(x, rim, -22, i == 6 ? WAXED_CUT_COPPER : WAXED_WEATHERED_CUT_COPPER);
                }
            }
            fill(side * 2, 14, -22, side * 2, 16, -20, DARK_PRISMARINE);
        }
        fill(0, 17, -22, 0, 22, -20, DARK_PRISMARINE);
        put(0, 21, -22, YELLOW_TERRACOTTA);
        put(0, 22, -22, WAXED_CUT_COPPER);
        put(0, 20, -22, WAXED_CUT_COPPER);
        fill(-1, 14, -23, 1, 16, -20, DARK_PRISMARINE);
        fill(-1, 15, -23, 1, 15, -23, POLISHED_BLACKSTONE);
        fill(-1, 15, -24, 1, 15, -24, DARK_PRISMARINE_SLAB);
        fill(-1, 16, -24, 1, 16, -23, WAXED_OXIDIZED_CUT_COPPER);
        fill(-1, 14, -23, 1, 14, -23, WAXED_OXIDIZED_CUT_COPPER);
    }
}
