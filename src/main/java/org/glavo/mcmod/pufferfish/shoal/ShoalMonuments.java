// Copyright (c) 2026 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish.shoal;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import org.glavo.mcmod.pufferfish.worldgen.MarineStructureTemplate;
import org.jetbrains.annotations.NotNullByDefault;

import static java.lang.Math.abs;
import static net.minecraft.world.level.block.Blocks.*;

/// Builds biome-signature colossal surface monuments rising 28-68 blocks above the outer Pelagic Shoal.
@NotNullByDefault
final class ShoalMonuments {
    /// Grid cell size in blocks between candidate outer-sea monuments.
    private static final int GRID = 128;

    /// Static worldgen helpers only.
    private ShoalMonuments() {}

    /// Decorates any monument slice intersecting the given chunk while avoiding all protected zones.
    static void decorate(WorldGenLevel level, ChunkPos chunk) {
        var clip = MarineStructureTemplate.clip(level, chunk);
        var terrain = level.getLevel().getChunkSource().randomState();
        long seed = level.getSeed();

        // Crown every Sovereign Citadel with a haunting broken abyssal ring floating above the waves.
        var citadel = SovereignCitadel.center(chunk.getMiddleBlockX(), chunk.getMiddleBlockZ());
        if (clip.intersects(citadel.getX() - 44, citadel.getZ() - 44, citadel.getX() + 44, citadel.getZ() + 44)) {
            trenchSkyRing(level, clip, citadel.getX(), citadel.getZ());
        }

        int gx0 = Math.floorDiv(chunk.getMinBlockX() - 48, GRID);
        int gx1 = Math.floorDiv(chunk.getMaxBlockX() + 48, GRID);
        int gz0 = Math.floorDiv(chunk.getMinBlockZ() - 48, GRID);
        int gz1 = Math.floorDiv(chunk.getMaxBlockZ() + 48, GRID);
        for (int gx = gx0; gx <= gx1; gx++) {
            for (int gz = gz0; gz <= gz1; gz++) {
                long hash = Mth.getSeed(gx, 97, gz) ^ seed;
                if (Math.floorMod(hash, 3) != 0) continue;
                int cx = gx * GRID + 32 + Math.floorMod(hash >> 8, 64);
                int cz = gz * GRID + 32 + Math.floorMod(hash >> 16, 64);
                if (!clip.intersects(cx - 44, cz - 44, cx + 44, cz + 44)) continue;
                if (blocked(cx, cz)) continue;
                String region = ShoalTerrain.region(terrain, cx, cz);
                int variant = Math.floorMod(hash >> 24, 16);
                switch (region) {
                    case ShoalBiomes.LUMINOUS_SHOALS -> coralArch(level, clip, cx, cz, variant);
                    case ShoalBiomes.EMERALD_KELP_FOREST -> karstSpires(level, clip, cx, cz, variant);
                    case ShoalBiomes.MIRROR_SEA -> mirrorTowers(level, clip, cx, cz, variant);
                    case ShoalBiomes.OBSIDIAN_VENTS -> volcanicCone(level, clip, terrain, cx, cz, variant);
                    case ShoalBiomes.OSSUARY -> leviathanSpine(level, clip, cx, cz, variant);
                    case ShoalBiomes.CRUSHING_ABYSS -> sunkenBronzeRing(level, clip, cx, cz, variant);
                    default -> {}
                }
            }
        }
    }

    /// Rejects monument centers overlapping the arrival reef, return halls, sky pools or citadel trail.
    private static boolean blocked(int cx, int cz) {
        if (abs(cx) < 160 && abs(cz) < 160) return true;
        var site = ShoalTerrain.site(cx, cz);
        if (SkyArchipelago.contains(site, cx, cz)) return true;
        for (int dx = -36; dx <= 36; dx += 18) {
            for (int dz = -36; dz <= 36; dz += 18) {
                if (ShoalTerrain.reserved(cx + dx, cz + dz)) return true;
            }
        }
        return false;
    }

    /// Writes a block only inside this chunk's vertical and horizontal bounds.
    private static void set(WorldGenLevel level, BoundingBox clip, int x, int y, int z, BlockState state) {
        if (y < level.getMinBuildHeight() || y >= level.getMaxBuildHeight() || !clip.isInside(x, y, z)) return;
        level.setBlock(new BlockPos(x, y, z), state, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
    }

    /// Luminous Shoals: crescent limestone sea cliff arch crowned with coral and trailing waterfalls.
    private static void coralArch(WorldGenLevel level, BoundingBox clip, int cx, int cz, int variant) {
        int span = 22 + (variant & 3) * 3;
        int apex = 158 + (variant & 7);
        var stream = WATER.defaultBlockState().setValue(LiquidBlock.LEVEL, 8);
        for (int dx = -span; dx <= span; dx++) {
            double t = (double) dx / span;
            if (abs(t) > 1.0) continue;
            int yTop = 126 + (int) Math.round((apex - 126) * (1.0 - t * t));
            int yBot = abs(t) < 0.6 ? 128 + (int) Math.round(18.0 * (1.0 - (t / 0.6) * (t / 0.6))) : 114;
            int thickness = 4 + (int) Math.round(3.0 * (1.0 - abs(t) * 0.4));
            for (int y = yBot; y <= yTop; y++) {
                for (int dz = -thickness; dz <= thickness; dz++) {
                    if (abs(dz) > thickness - (y == yTop ? 1 : 0)) continue;
                    var block = y == yTop ? (dx % 3 == 0 ? FIRE_CORAL_BLOCK : BUBBLE_CORAL_BLOCK)
                            : y >= yTop - 3 ? CALCITE : SANDSTONE;
                    set(level, clip, cx + dx, y, cz + dz, block.defaultBlockState());
                }
            }
            if (abs(dx) == 5) {
                for (int y = yBot - 1; y >= PelagicShoal.SEA_LEVEL; y--) {
                    set(level, clip, cx + dx, y, cz, stream);
                }
            }
        }
    }

    /// Emerald Kelp Forest: slender mossy sea-stack karst spires rising 48-68 blocks above the waves.
    private static void karstSpires(WorldGenLevel level, BoundingBox clip, int cx, int cz, int variant) {
        int[][] offsets = {{0, 0, 52 + (variant & 15)}, {-14, 10, 44}, {15, -8, 38}, {-8, -16, 48}};
        for (int[] spire : offsets) {
            int sx = cx + spire[0], sz = cz + spire[1];
            int peak = PelagicShoal.SEA_LEVEL + spire[2];
            if (!clip.intersects(sx - 7, sz - 7, sx + 7, sz + 7)) continue;
            for (int y = 112; y <= peak; y++) {
                double t = (double) (y - 112) / (peak - 112);
                double radius = Math.max(1.0, 5.2 * (1.0 - t * 0.72) + Math.sin(y * 0.32) * 0.4);
                int r = Mth.ceil(radius);
                for (int dx = -r; dx <= r; dx++) {
                    for (int dz = -r; dz <= r; dz++) {
                        if (Math.hypot(dx, dz) > radius) continue;
                        var block = y > peak - 4 ? MOSS_BLOCK : (dx + dz + y) % 3 == 0 ? MOSSY_COBBLESTONE : TUFF;
                        set(level, clip, sx + dx, y, sz + dz, block.defaultBlockState());
                    }
                }
            }
            set(level, clip, sx, peak + 1, sz, MOSS_BLOCK.defaultBlockState());
        }
    }

    /// Mirror Sea: twin white calcite/amethyst obelisks flanking a suspended crystal ring gate above navigable water.
    private static void mirrorTowers(WorldGenLevel level, BoundingBox clip, int cx, int cz, int variant) {
        int height = 40 + (variant & 15);
        for (int side = -1; side <= 1; side += 2) {
            int tx = cx + side * 14;
            for (int y = 122; y <= PelagicShoal.SEA_LEVEL + height; y++) {
                int r = y < 134 ? 3 : y < 156 ? 2 : 1;
                for (int dx = -r; dx <= r; dx++) {
                    for (int dz = -r; dz <= r; dz++) {
                        if (abs(dx) + abs(dz) > r + 1) continue;
                        var block = y % 9 == 0 ? AMETHYST_BLOCK
                                : y % 12 == 0 ? SEA_LANTERN
                                : (dx == 0 && dz == 0) ? SMOOTH_QUARTZ : CALCITE;
                        set(level, clip, tx + dx, y, cz + dz, block.defaultBlockState());
                    }
                }
            }
        }
        int ringY = 148;
        int radius = 12;
        for (int x = cx - radius - 1; x <= cx + radius + 1; x++) {
            for (int y = ringY - radius - 1; y <= ringY + radius + 1; y++) {
                double d = Math.hypot(x - cx, y - ringY);
                if (d < radius - 1.2 || d > radius + 1.1) continue;
                var block = Math.abs(d - radius) < 0.45 ? AMETHYST_BLOCK : SMOOTH_QUARTZ;
                set(level, clip, x, y, cz, block.defaultBlockState());
                if (y == ringY + radius) set(level, clip, x, y, cz, SEA_LANTERN.defaultBlockState());
            }
        }
    }

    /// Obsidian Vents: towering volcanic sea cone glowing with magma fissures and a smoking caldera.
    private static void volcanicCone(WorldGenLevel level, BoundingBox clip, RandomState terrain, int cx, int cz, int variant) {
        int peak = 176 + (variant & 15);
        int baseRadius = 22;
        int bed = Math.max(96, ShoalTerrain.floor(terrain, cx, cz));
        for (int dx = -baseRadius; dx <= baseRadius; dx++) {
            for (int dz = -baseRadius; dz <= baseRadius; dz++) {
                double r = Math.hypot(dx, dz);
                if (r > baseRadius) continue;
                int x = cx + dx, z = cz + dz;
                if (!clip.isInside(x, bed, z)) continue;
                double t = r / baseRadius;
                int h = (int) Math.round(Mth.lerp(Math.sqrt(t), peak, bed));
                if (r < 4.5) h = peak - 4;
                boolean fissure = abs(dx - dz) <= 1 && r > 4.0 && r < 17.0;
                for (int y = bed; y <= h; y++) {
                    BlockState state;
                    if (fissure && y == h) state = MAGMA_BLOCK.defaultBlockState();
                    else if (y == h && r < 4.5) state = MAGMA_BLOCK.defaultBlockState();
                    else if (y > peak - 10) state = (x + z + y) % 3 == 0 ? OBSIDIAN.defaultBlockState() : BLACKSTONE.defaultBlockState();
                    else state = (y & 3) == 0 ? BASALT.defaultBlockState() : BLACKSTONE.defaultBlockState();
                    set(level, clip, x, y, z, state);
                }
                if (r < 2.2 && (dx == 0 || dz == 0)) {
                    set(level, clip, x, peak - 3, z, CAMPFIRE.defaultBlockState().setValue(BlockStateProperties.SIGNAL_FIRE, true));
                }
            }
        }
    }

    /// Graveyard of Leviathans: monumental ancient ribcage spine bursting 34-48 blocks out of the sea.
    private static void leviathanSpine(WorldGenLevel level, BoundingBox clip, int cx, int cz, int variant) {
        int length = 62;
        int maxRise = 36 + (variant & 15);
        for (int i = -length / 2; i <= length / 2; i++) {
            double t = (double) i / (length / 2.0);
            int spineY = 122 + (int) Math.round(maxRise * Math.pow(Math.max(0.0, 1.0 - t * t), 0.72));
            int x = cx + i;
            int z = cz + (int) Math.round(Math.sin(t * 1.4) * 7.0);
            for (int oy = -1; oy <= 1; oy++) {
                for (int oz = -1; oz <= 1; oz++) {
                    set(level, clip, x, spineY + oy, z + oz,
                            BONE_BLOCK.defaultBlockState().setValue(BlockStateProperties.AXIS, Direction.Axis.X));
                }
            }
            if (Math.floorMod(i, 7) == 0 && abs(i) < 26) {
                for (int side = -1; side <= 1; side += 2) {
                    for (int s = 0; s <= 18; s++) {
                        double a = s / 18.0;
                        int rx = x;
                        int rz = z + side * (int) Math.round(Math.sin(a * Math.PI * 0.85) * 14.0);
                        int ry = spineY + (int) Math.round(Math.sin(a * Math.PI * 0.75) * 8.0) - s;
                        if (ry < 118) break;
                        set(level, clip, rx, ry, rz,
                                BONE_BLOCK.defaultBlockState().setValue(BlockStateProperties.AXIS, Direction.Axis.Y));
                        set(level, clip, rx, ry + 1, rz, CALCITE.defaultBlockState());
                    }
                }
            }
        }
    }

    /// Crushing Abyss: tilted half-submerged ancient bronze ring and towering broken portal pillar.
    private static void sunkenBronzeRing(WorldGenLevel level, BoundingBox clip, int cx, int cz, int variant) {
        int radius = 28 + (variant & 7);
        int cy = 126;
        for (int dx = -radius - 2; dx <= radius + 2; dx++) {
            for (int dy = -6; dy <= radius + 2; dy++) {
                double d = Math.hypot(dx, dy);
                if (d < radius - 2.0 || d > radius + 1.5) continue;
                // Break the upper arc so it reads as an ancient collapsed maritime monument.
                if (dx > 8 && dy > 16) continue;
                int x = cx + dx;
                int y = cy + dy;
                int z = cz + dy / 5;
                var block = (dy % 8 == 0 && Math.abs(d - radius) < 0.7) ? SEA_LANTERN
                        : (dx + dy) % 2 == 0 ? WAXED_OXIDIZED_CHISELED_COPPER : DEEPSLATE_BRICKS;
                set(level, clip, x, y, z, block.defaultBlockState());
                set(level, clip, x, y, z + 1, WAXED_WEATHERED_CUT_COPPER.defaultBlockState());
            }
        }
    }

    /// Silent Trench: haunting broken abyssal halo suspended above the waves around each Sovereign Citadel.
    private static void trenchSkyRing(WorldGenLevel level, BoundingBox clip, int cx, int cz) {
        int radius = 38;
        int ringY = 136;
        for (int dx = -radius - 2; dx <= radius + 2; dx++) {
            for (int dz = -radius - 2; dz <= radius + 2; dz++) {
                double r = Math.hypot(dx, dz);
                if (r < radius - 1.8 || r > radius + 1.8) continue;
                double angle = Math.atan2(dz, dx);
                // Keep the western approach lane clear above the descent shaft.
                if (dx < -22 && abs(dz) < 12) continue;
                if (Math.sin(angle * 4.0) > 0.78) continue;
                int wave = (int) Math.round(Math.cos(angle * 3.0) * 5.0);
                for (int y = ringY + wave - 1; y <= ringY + wave + 2; y++) {
                    var block = (y == ringY + wave && Math.abs(r - radius) < 0.6 && Math.abs(Math.sin(angle * 6.0)) < 0.15)
                            ? SEA_LANTERN : (y & 1) == 0 ? POLISHED_BLACKSTONE_BRICKS : DEEPSLATE_TILES;
                    set(level, clip, cx + dx, y, cz + dz, block.defaultBlockState());
                }
            }
        }
    }
}
