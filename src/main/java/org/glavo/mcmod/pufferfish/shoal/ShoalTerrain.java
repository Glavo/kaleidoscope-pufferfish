// Copyright (c) 2026 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish.shoal;

import java.util.Arrays;
import net.minecraft.util.Mth;
import net.minecraft.world.level.NoiseColumn;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.BubbleColumnBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Noises;
import net.minecraft.world.level.levelgen.RandomState;
import org.jetbrains.annotations.NotNullByDefault;

import static java.lang.Math.abs;
import static java.lang.Math.max;
import static net.minecraft.world.level.block.Blocks.*;

/// Continuous, seed-dependent shelves with deep valleys below the return halls.
@NotNullByDefault
final class ShoalTerrain {
    /// One deep shaft per navigation cell, with room for its elevated pool.
    private static final int SPACING = 512;

    /// The position of the return well, in block coordinates.
    @NotNullByDefault
    record Site(int x, int z) {
        /// Only the first well shares its valley with the crowned guardian.
        boolean arrival() {
            return x == 8 && z == 8;
        }

        /// Eastward offset leaves the sightline between the gate and the crown open.
        int poolX() {
            return x + 64;
        }

        /// The elevated pool lies beyond the well when viewed from the landing.
        int poolZ() {
            return z + 48;
        }

        /// Includes the outer lip of the island and a narrow surrounding air margin.
        boolean nearPool(int bx, int bz) {
            int dx = bx - poolX(), dz = bz - poolZ();
            return dx * dx + dz * dz <= 30 * 30;
        }
    }

    /// Keeps halls away from cell boundaries so each column needs only one lookup.
    static Site site(int x, int z) {
        int cx = Math.floorDiv(x - 8 + SPACING / 2, SPACING);
        int cz = Math.floorDiv(z - 8 + SPACING / 2, SPACING);
        long offset = Mth.getSeed(cx, 0, cz);
        return new Site(cx * SPACING + 8 + (int) (offset % 76),
                cz * SPACING + 8 + (int) ((offset >> 12) % 76));
    }

    /// Excludes the arrival basin, puzzle chambers and citadel approach from unrelated decorations.
    static boolean reserved(int x, int z) {
        if (SovereignCitadel.reserved(x, z) || SovereignCitadel.trail(x, z)) return true;
        if (abs(x) <= 96 && abs(z) <= 96) return true;
        var site = site(x, z);
        return abs(x - site.x) <= 20 && abs(z - site.z) <= 20;
    }

    /// A broad elevation field shared by the terrain and the biome boundaries.
    private static double shelf(RandomState random, int x, int z) {
        return random.getOrCreateNoise(Noises.EROSION).getValue(x * 2.2, 0, z * 2.2);
    }

    /// The broadest crests form glass shelves and the deepest troughs form lightless trenches.
    static String region(RandomState random, int x, int z) {
        double height = shelf(random, x, z);
        if (height > 0.39) return "mirror_sea";
        if (height > 0.19) return "luminous_shoals";
        if (height > -0.08) return "emerald_kelp_forest";
        if (height < -0.43) return "silent_trench";
        double heat = random.getOrCreateNoise(Noises.TEMPERATURE).getValue(x * 5.5, 0, z * 5.5);
        if (heat > 0.22) return "obsidian_vents";
        if (heat < -0.22) return "ossuary";
        return "crushing_abyss";
    }

    /// Interpolates between two distances with horizontal tangents at the joins.
    private static double ramp(double value, double low, double high) {
        double t = Mth.clamp((value - low) / (high - low), 0, 1);
        return t * t * (3 - 2 * t);
    }

    /// Returns the top solid seabed elevation, excluding sky islands and buildings.
    static int floor(RandomState random, int x, int z) {
        var site = site(x, z);
        double distance = Math.hypot(x - site.x, z - site.z);
        double rock = random.getOrCreateNoise(Noises.SURFACE).getValue(x * 2.5, 0, z * 2.5);
        double elevation = shelf(random, x, z);
        double height = 43 + 76 * ramp(elevation, -0.54, 0.43) + 12 * rock;
        // Ease into flat glass and steep trench walls without cutting cliffs along biome borders.
        if (elevation > 0.32) height = Mth.lerp(ramp(elevation, 0.32, 0.46), height, 117 + 2 * rock);
        if (elevation < -0.38) height = Mth.lerp(ramp(-elevation, 0.38, 0.62), height, 19 + 8 * rock);
        if (site.arrival()) {
            // Coral shoulders slope into a deep, clear channel between the pier and the face.
            double rim = 59 + 58 * ramp(distance, 30, 75) + 9 * rock;
            height = Mth.lerp(ramp(distance, 78, 119), rim, height);
            double shore = Math.hypot(x * 0.75, z + 50);
            height = Mth.lerp(ramp(shore, 9, 24), 130, height);
        }
        height = Mth.lerp(ramp(distance, 19, 52), 60, height);
        int bed = Mth.clamp((int) Math.round(height), 12, site.arrival() && z < -32 && abs(x) < 32 ? 130 : 125);
        return SovereignCitadel.floor(x, z, bed);
    }

    /// Colors each formation with a mineable surface over a common stone substrate.
    private static Block crust(String region, double detail) {
        return switch (region) {
            case "luminous_shoals" -> detail > 0.25 ? PRISMARINE : SANDSTONE;
            case "mirror_sea" -> detail > 0.15 ? SMOOTH_QUARTZ : CALCITE;
            case "silent_trench" -> detail > 0.15 ? BLACKSTONE : DEEPSLATE;
            case "emerald_kelp_forest" -> detail > 0 ? MOSS_BLOCK : CLAY;
            case "obsidian_vents" -> detail > 0.32 ? BLACKSTONE : BASALT;
            case "ossuary" -> detail > 0.08 ? CALCITE : TUFF;
            default -> detail > 0.23 ? PRISMARINE : DEEPSLATE;
        };
    }

    /// Returns the same column for generation, height samples and structure suitability queries.
    static NoiseColumn column(RandomState random, int x, int z) {
        int bed = floor(random, x, z);
        String region = SovereignCitadel.reserved(x, z) ? "silent_trench"
                : reserved(x, z) ? (bed > 94 ? "luminous_shoals" : "crushing_abyss") : region(random, x, z);
        double detail = random.getOrCreateNoise(Noises.SURFACE_SECONDARY).getValue(x, 0, z);
        var blocks = new BlockState[256];
        blocks[0] = BEDROCK.defaultBlockState();
        Arrays.fill(blocks, 1, bed - 3, STONE.defaultBlockState());
        Arrays.fill(blocks, bed - 3, bed + 1, crust(region, detail).defaultBlockState());
        if (region.equals("mirror_sea")) {
            blocks[bed] = (detail < -0.32 ? CYAN_STAINED_GLASS : LIGHT_BLUE_STAINED_GLASS).defaultBlockState();
        } else if (region.equals("silent_trench") && detail < -0.24) {
            blocks[bed] = SCULK.defaultBlockState();
        }
        if (bed < 127) Arrays.fill(blocks, bed + 1, 128, WATER.defaultBlockState());
        Arrays.fill(blocks, max(128, bed + 1), blocks.length, AIR.defaultBlockState());
        var site = site(x, z);
        if (site.nearPool(x, z)) pool(blocks, x - site.poolX(), z - site.poolZ(), detail);
        return new NoiseColumn(0, blocks);
    }

    /// Carves a stone-backed lake with a sealed glass water lift and a permanent bubble lane.
    private static void pool(BlockState[] blocks, int x, int z, double detail) {
        int r = max(abs(x), abs(z));
        if (r <= 3) {
            if (r == 3) {
                Arrays.fill(blocks, 127, 201, CYAN_STAINED_GLASS.defaultBlockState());
                for (int y = 127; y <= 201; y += 12) {
                    blocks[y] = (x == 0 || z == 0 ? SEA_LANTERN : WAXED_CUT_COPPER).defaultBlockState();
                }
                Arrays.fill(blocks, 201, 208, WATER.defaultBlockState());
            } else if (x == 2 && z == 0) {
                blocks[124] = SOUL_SAND.defaultBlockState();
                Arrays.fill(blocks, 125, 208, BUBBLE_COLUMN.defaultBlockState().setValue(BubbleColumnBlock.DRAG_DOWN, false));
            } else {
                Arrays.fill(blocks, 128, 208, WATER.defaultBlockState());
            }
            return;
        }
        double radius = Math.hypot(x, z);
        detail = Mth.clamp(detail, -1, 1);
        if (radius > 25 + detail * 3) return;
        int base = 181 + (int) (radius * 0.85 + detail * 3);
        int rim = radius >= 19 ? 210 + (int) (detail * 2) : 199 + (int) (radius * 0.27);
        Arrays.fill(blocks, base, rim, DARK_PRISMARINE.defaultBlockState());
        blocks[base] = (x % 7 == 0 && z % 7 == 0 ? SEA_LANTERN : PRISMARINE).defaultBlockState();
        blocks[rim] = (radius >= 19 ? CALCITE : PRISMARINE_BRICKS).defaultBlockState();
        if (rim < 207) Arrays.fill(blocks, rim + 1, 208, WATER.defaultBlockState());
    }

    /// Column functions are stateless.
    private ShoalTerrain() {}
}
