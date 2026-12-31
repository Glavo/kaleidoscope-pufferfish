// Copyright (c) 2026 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish.shoal;

import java.util.Arrays;
import net.minecraft.util.Mth;
import net.minecraft.world.level.NoiseColumn;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Noises;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.synth.NormalNoise;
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

        /// Includes the outer lip of the expanded sky basin and a narrow air margin.
        boolean nearPool(int bx, int bz) {
            int dx = bx - poolX(), dz = bz - poolZ();
            return dx * dx + dz * dz <= 38 * 38;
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

    /// Warps the continental field rather than comparing unrelated noises along the biome boundary.
    private static double shelf(RandomState random, int x, int z) {
        var shift = random.getOrCreateNoise(Noises.SHIFT);
        double dx = Mth.clamp(shift.getValue(x * 0.18, 0, z * 0.18), -1, 1);
        double dz = Mth.clamp(shift.getValue(z * 0.18, 37, x * 0.18), -1, 1);
        return random.getOrCreateNoise(Noises.EROSION).getValue((x + 6 * dx) * 2.2, 0, (z + 6 * dz) * 2.2);
    }

    /// Shares the same warped contours between the biome source and seabed.
    static String region(RandomState random, int x, int z) {
        return region(random, x, z, shelf(random, x, z));
    }

    /// Warm and cold depressions break up the ordinary abyss.
    private static String region(RandomState random, int x, int z, double height) {
        if (height > 0.39) return ShoalBiomes.MIRROR_SEA;
        if (height > 0.19) return ShoalBiomes.LUMINOUS_SHOALS;
        if (height > -0.08) return ShoalBiomes.EMERALD_KELP_FOREST;
        if (height < -0.43) return ShoalBiomes.SILENT_TRENCH;
        double heat = random.getOrCreateNoise(Noises.TEMPERATURE).getValue(x * 5.5, 0, z * 5.5);
        if (heat > 0.22) return ShoalBiomes.OBSIDIAN_VENTS;
        if (heat < -0.22) return ShoalBiomes.OSSUARY;
        return ShoalBiomes.CRUSHING_ABYSS;
    }

    /// Interpolates between two distances with horizontal tangents at the joins.
    private static double ramp(double value, double low, double high) {
        double t = Mth.clamp((value - low) / (high - low), 0, 1);
        return t * t * (3 - 2 * t);
    }

    /// Returns the top solid seabed elevation, excluding sky islands and buildings.
    static int floor(RandomState random, int x, int z) {
        return floor(random, x, z, site(x, z), shelf(random, x, z));
    }

    /// Models stepped faults, low atolls and the shallow salt beds above the tallest shelves.
    private static int floor(RandomState random, int x, int z, Site site, double elevation) {
        double distance = Math.hypot(x - site.x, z - site.z);
        double rock = random.getOrCreateNoise(Noises.SURFACE).getValue(x * 2.5, 0, z * 2.5);
        double height = 43 + 76 * ramp(elevation, -0.54, 0.43) + 12 * rock;
        if (elevation < -0.20) {
            height = Mth.lerp(ramp(-elevation, 0.38, 0.62), height, 22 + 9 * rock);
            double step = Math.floor(height / 8);
            double shelf = 8 * (step + ramp(height / 8 - step, 0.30, 0.70));
            height = Mth.lerp(0.78 * ramp(-elevation, 0.20, 0.43), height, shelf);
        } else if (elevation > -0.08) {
            double salt = 124 + Mth.clamp(rock * 4, -2, 2);
            if (rock > 0.64) salt += 2 * ramp(rock, 0.64, 0.82);
            if (elevation < 0.39 && distance > 52 && !site.nearPool(x, z) && !reserved(x, z)) {
                // Only one flank of a ridge reaches the surface, leaving an open lagoon behind it.
                double reef = random.getOrCreateNoise(Noises.RIDGE).getValue(x * 2.7, 0, z * 2.7);
                double crest = ramp(reef, 0.22, 0.57) * ramp(elevation, -0.08, 0.12);
                height = Mth.lerp(crest, height, 131 + 6 * rock);
            }
            height = Mth.lerp(ramp(elevation, 0.31, 0.39), height, salt);
        }
        if (site.arrival()) {
            // Preserve the dry cliff overlook and line of sight across the shared basin.
            double rim = 59 + 58 * ramp(distance, 30, 75) + 9 * rock;
            height = Mth.lerp(ramp(distance, 78, 119), rim, height);
            if (!reserved(x, z) && !site.nearPool(x, z) && distance >= 126 && distance <= 238) {
                height = Math.max(height, bayPeak(random, x - site.x, z - site.z, distance));
            }
            double shore = Math.hypot(x * 0.75, z + 50);
            height = Mth.lerp(ramp(shore, 9, 24), 145, height);
        }
        height = Mth.lerp(ramp(distance, 19, 52), 60, height);
        boolean pier = site.arrival() && z < -32 && abs(x) < 32;
        boolean mirror = !site.arrival() && elevation > 0.39 && !reserved(x, z);
        int cap = pier ? 146 : site.nearPool(x, z) || reserved(x, z) ? 125 : mirror ? 128 : 220;
        return SovereignCitadel.floor(x, z, Mth.clamp((int) Math.round(height), 12, cap));
    }

    /// Angular centers of the arrival bay sea-stack ridges in radians.
    private static final double[] BAY_CENTERS = {-2.75, -2.05, 2.55, 1.85, -0.58};
    /// Angular half-widths of the arrival bay sea-stack ridges in radians.
    private static final double[] BAY_WIDTHS = {0.42, 0.32, 0.38, 0.48, 0.34};
    /// Peak heights of the arrival bay sea-stack ridges above sea level.
    private static final double[] BAY_HEIGHTS = {76, 62, 68, 84, 58};

    /// Raises dramatic eroded sea-stack ridges encircling the arrival bay while leaving wide ocean gateways.
    private static double bayPeak(RandomState random, int dx, int dz, double distance) {
        double angle = Math.atan2(dz, dx);
        double ridge = random.getOrCreateNoise(Noises.RIDGE).getValue(dx * 1.9, 0, dz * 1.9);
        double radial = ramp(distance, 128, 168) * (1.0 - ramp(distance, 200, 236));
        double peak = 0;
        // West cliff wall, northwest sentinel, southwest gate stack, south-southwest mountain and northeast ridge.
        for (int i = 0; i < BAY_CENTERS.length; i++) {
            double delta = Math.atan2(Math.sin(angle - BAY_CENTERS[i]), Math.cos(angle - BAY_CENTERS[i]));
            double angular = 1.0 - ramp(abs(delta), BAY_WIDTHS[i] * 0.25, BAY_WIDTHS[i]);
            peak = Math.max(peak, BAY_HEIGHTS[i] * angular * radial * (0.78 + 0.32 * Math.max(0.0, ridge)));
        }
        return 126.0 + peak;
    }

    /// Chooses a coherent surface band with hard exposed walls and sediment on the gentler slopes.
    private static Block crust(String region, int bed, int slope, double detail, double grain) {
        return switch (region) {
            case ShoalBiomes.LUMINOUS_SHOALS -> slope > 2 ? PRISMARINE : detail > 0.40 ? SMOOTH_SANDSTONE
                    : grain < -0.18 ? SANDSTONE : SAND;
            case ShoalBiomes.MIRROR_SEA -> bed >= 127 ? CALCITE : abs(grain) < 0.035 && detail < -0.17 ? AMETHYST_BLOCK
                    : detail > 0.18 ? SMOOTH_QUARTZ : grain < -0.26 ? SAND : CALCITE;
            case ShoalBiomes.SILENT_TRENCH -> detail < -0.13 || bed < 24 && grain < 0.12 ? SCULK
                    : slope >= 2 ? DEEPSLATE : grain > 0.25 ? TUFF : BLACKSTONE;
            case ShoalBiomes.EMERALD_KELP_FOREST -> slope > 2 ? TUFF : bed > 126 ? SAND : detail < -0.29 ? CLAY
                    : grain > 0.46 ? MOSSY_COBBLESTONE : grain < -0.3 ? GRAVEL : bed < 91 ? MUD : MOSS_BLOCK;
            case ShoalBiomes.OBSIDIAN_VENTS -> grain > 0.72 ? CRYING_OBSIDIAN : abs(grain) < 0.028 && detail < 0 ? MAGMA_BLOCK
                    : slope > 2 ? BLACKSTONE : detail < -0.18 ? POLISHED_BASALT : BASALT;
            case ShoalBiomes.OSSUARY -> slope >= 2 ? TUFF : detail > 0.28 ? CALCITE : grain < -0.22 ? MUD : GRAVEL;
            default -> slope > 2 ? DEEPSLATE : detail > 0.31 ? PRISMARINE : grain < -0.13 ? TUFF : DARK_PRISMARINE;
        };
    }

    /// Keeps solid rock under loose sediment, including above the roof of a flooded hollow.
    private static Block foundation(Block surface) {
        if (surface == SAND) return SANDSTONE;
        if (surface == GRAVEL || surface == MUD || surface == MOSS_BLOCK) return TUFF;
        if (surface == SCULK) return DEEPSLATE;
        if (surface == MAGMA_BLOCK || surface == CRYING_OBSIDIAN) return BASALT;
        return surface;
    }

    /// Combines winding fissures with broad grottoes. Positive values indicate open water.
    private static double opening(NormalNoise channels, NormalNoise chambers, int x, int y, int z) {
        double passage = abs(channels.getValue(x * 4.8, y * 6.8, z * 4.8));
        double hollow = chambers.getValue(x * 1.2, y * 2.4, z * 1.2);
        return max(hollow - 0.32, 0.11 + hollow * 0.22 - passage);
    }

    /// Interpolates four-block vertical intervals, retaining bedrock and a two-block roof.
    private static void carve(BlockState[] blocks, RandomState random, int x, int z, int bed) {
        var channels = random.getOrCreateNoise(Noises.SPAGHETTI_3D_1);
        var chambers = random.getOrCreateNoise(Noises.CAVE_CHEESE);
        double from = opening(channels, chambers, x, 14, z);
        for (int start = 14; start <= bed - 2; start += 4) {
            double to = opening(channels, chambers, x, start + 4, z);
            for (int i = 0; i < 4 && start + i <= bed - 2; i++) {
                if (Mth.lerp(i * 0.25, from, to) > 0) blocks[start + i] = WATER.defaultBlockState();
            }
            from = to;
        }
    }

    /// Returns the same column for generation, height samples and structure suitability queries.
    static NoiseColumn column(RandomState random, int x, int z) {
        var site = site(x, z);
        double elevation = shelf(random, x, z);
        int bed = floor(random, x, z, site, elevation);
        boolean protectedArea = reserved(x, z);
        String region = SovereignCitadel.reserved(x, z) ? ShoalBiomes.SILENT_TRENCH
                : protectedArea ? (bed > 94 ? ShoalBiomes.LUMINOUS_SHOALS : ShoalBiomes.CRUSHING_ABYSS) : region(random, x, z, elevation);
        double detail = random.getOrCreateNoise(Noises.SURFACE_SECONDARY).getValue(x, 0, z);
        double grain = random.getOrCreateNoise(Noises.SURFACE).getValue(x * 5, 61, z * 5);
        int slope = protectedArea ? 0 : max(abs(bed - floor(random, x + 1, z)), abs(bed - floor(random, x, z + 1)));
        var surface = crust(region, bed, slope, detail, grain);
        var blocks = new BlockState[PelagicShoal.WORLD_HEIGHT];
        blocks[0] = BEDROCK.defaultBlockState();
        Arrays.fill(blocks, 1, bed - 3, STONE.defaultBlockState());
        Arrays.fill(blocks, bed - 3, bed, foundation(surface).defaultBlockState());
        blocks[bed] = surface.defaultBlockState();
        if (bed < 127) Arrays.fill(blocks, bed + 1, 128, WATER.defaultBlockState());
        Arrays.fill(blocks, max(128, bed + 1), blocks.length, AIR.defaultBlockState());
        if (site.nearPool(x, z)) SkyArchipelago.pool(blocks, x - site.poolX(), z - site.poolZ(), detail);
        else if (!protectedArea && (bed < 92 || region.equals(ShoalBiomes.OBSIDIAN_VENTS) || region.equals(ShoalBiomes.CRUSHING_ABYSS)
                || region.equals(ShoalBiomes.SILENT_TRENCH)) && !reserved(x - 6, z) && !reserved(x + 6, z)
                && !reserved(x, z - 6) && !reserved(x, z + 6)) carve(blocks, random, x, z, bed);
        return new NoiseColumn(0, blocks);
    }

    /// Column functions are stateless.
    private ShoalTerrain() {}
}
