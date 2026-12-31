// Copyright (c) 2026 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish.shoal;

import java.util.Arrays;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.BubbleColumnBlock;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import org.glavo.mcmod.pufferfish.worldgen.MarineStructureTemplate;
import org.jetbrains.annotations.NotNullByDefault;

import static java.lang.Math.abs;
import static net.minecraft.world.level.block.Blocks.*;

/// An elevated 64-72 block sky lagoon, five-wide cascading waterfall, nine tidal rings and a hanging archipelago.
@NotNullByDefault
final class SkyArchipelago {
    /// Relative X of the main sky waterfall chute.
    private static final int FALL_DX = PelagicShoal.WATERFALL_X - 72;
    /// Relative Z of the main sky waterfall chute.
    private static final int FALL_DZ = PelagicShoal.WATERFALL_Z - 56;
    /// Water surface elevation of the suspended main pool.
    static final int POOL_SURFACE = PelagicShoal.SKY_POOL_SURFACE;
    /// Top elevation of the rim collar.
    private static final int POOL_RIM = POOL_SURFACE + 1;

    /// No generator state is shared across chunks.
    private SkyArchipelago() {}

    /// The high biome encloses the entire hanging island chain without altering the ocean below.
    static boolean contains(ShoalTerrain.Site site, int x, int z) {
        int dx = x - site.poolX(), dz = z - site.poolZ();
        return dx * dx + dz * dz <= 76 * 76;
    }

    /// Builds a sealed, grand basin independently of neighboring column generation.
    static void pool(BlockState[] blocks, int x, int z, double detail) {
        int edge = Math.max(abs(x), abs(z));
        if (edge <= 3) {
            lift(blocks, x, z, edge);
            return;
        }
        double a = Math.atan2(z, x);
        double radius = Math.hypot(x, z);
        double lobes = 4.6 * Math.cos(3 * a) + 3.0 * Math.sin(5 * a);
        double shore = 23 + lobes * 0.55;
        double noise = Mth.clamp(detail, -1, 1);
        double outer = Math.max(shore + 4, 29 + lobes + 2.8 * noise);
        // Keep the east flank clear of the first navigation beacon at (104, 56).
        if (x > 16) {
            outer = Math.min(outer, 25.5);
            shore = Math.min(shore, 20.5);
        }
        boolean spillway = abs(x - FALL_DX) <= 2 && z <= FALL_DZ + 6 && z >= FALL_DZ;
        if (!spillway && radius > outer) return;

        double band = Mth.clamp(radius / outer, 0.0, 1.0);
        int peak = radius >= shore ? POOL_RIM + (int) Math.max(0, (outer - radius) * 0.65 + noise * 2.2)
                : Math.min(POOL_SURFACE - 1, POOL_SURFACE - 11 + (int) (radius * 9 / shore + 1.5 * noise));
        int base = (int) (174 + 48 * Math.sqrt(band) + noise * 5 + 3 * Math.sin(a * 7));
        base = Math.min(base, peak - 4);
        if (spillway) {
            base = Math.min(base, POOL_SURFACE - 5);
            peak = POOL_SURFACE - 2;
        }
        for (int y = base; y < peak; y++) {
            var rock = y < base + 3 ? DEEPSLATE : y < base + 7 ? TUFF
                    : y < peak - 3 ? DARK_PRISMARINE : noise > 0.18 ? PRISMARINE_BRICKS : PRISMARINE;
            blocks[y] = rock.defaultBlockState();
        }
        blocks[peak] = (spillway ? CALCITE : radius >= shore ? (noise > 0 ? CALCITE : SMOOTH_QUARTZ)
                : (noise < -0.4 ? AMETHYST_BLOCK : PRISMARINE_BRICKS)).defaultBlockState();
        if (peak < POOL_SURFACE) Arrays.fill(blocks, peak + 1, POOL_RIM, WATER.defaultBlockState());
        if (spillway && abs(x - FALL_DX) == 2 && z > FALL_DZ) {
            blocks[POOL_SURFACE] = CALCITE.defaultBlockState();
            blocks[POOL_RIM] = PRISMARINE_BRICKS.defaultBlockState();
        }
        int decoration = Math.floorMod(Mth.getSeed(x, base, z), 41);
        if (!spillway && decoration == 0) {
            blocks[base - 1] = POINTED_DRIPSTONE.defaultBlockState()
                    .setValue(BlockStateProperties.VERTICAL_DIRECTION, Direction.DOWN);
        } else if (!spillway && decoration == 1) {
            blocks[base - 1] = AMETHYST_CLUSTER.defaultBlockState().setValue(BlockStateProperties.FACING, Direction.DOWN);
        } else if (!spillway && decoration == 2) {
            blocks[base - 1] = GLOW_LICHEN.defaultBlockState().setValue(BlockStateProperties.UP, true);
        } else if (!spillway && decoration == 3 && band > 0.7) {
            Arrays.fill(blocks, base - 4, base, CHAIN.defaultBlockState());
            blocks[base - 5] = SOUL_LANTERN.defaultBlockState().setValue(BlockStateProperties.HANGING, true);
        }
    }

    /// Vanilla structure void admits swimmers but rejects liquid spread between the copper collars.
    private static void lift(BlockState[] blocks, int x, int z, int edge) {
        if (edge < 3) {
            Arrays.fill(blocks, 127, POOL_RIM, WATER.defaultBlockState());
            if (x == 2 && z == 0) {
                blocks[124] = SOUL_SAND.defaultBlockState();
                Arrays.fill(blocks, 125, POOL_RIM, BUBBLE_COLUMN.defaultBlockState().setValue(BubbleColumnBlock.DRAG_DOWN, false));
            }
            return;
        }
        int along = Math.min(abs(x), abs(z));
        Arrays.fill(blocks, 128, 224, (along == 3 ? CHAIN : STRUCTURE_VOID).defaultBlockState());
        for (int y = 127; y <= 223; y += 12) {
            var band = along == 0 ? SEA_LANTERN : along == 1 ? WAXED_CHISELED_COPPER
                    : along == 2 ? WAXED_WEATHERED_CUT_COPPER : WAXED_OXIDIZED_CHISELED_COPPER;
            blocks[y] = band.defaultBlockState();
        }
        Arrays.fill(blocks, 224, POOL_RIM, WATER.defaultBlockState());
    }

    /// Adds the five-wide main waterfall, orbiting crystal islets, elevated floating chain and sky arches.
    static void decorate(WorldGenLevel level, ChunkPos chunk) {
        var site = ShoalTerrain.site(chunk.getMiddleBlockX(), chunk.getMiddleBlockZ());
        if (abs(chunk.getMiddleBlockX() - site.poolX()) > 84
                || abs(chunk.getMiddleBlockZ() - site.poolZ()) > 84) return;
        var origin = new BlockPos(site.poolX(), 0, site.poolZ());
        var clip = MarineStructureTemplate.clip(level, chunk);

        // Five-wide thundering silver waterfall plunging 103 blocks straight to sea level.
        mainWaterfall(level, clip, origin.offset(FALL_DX, POOL_SURFACE, FALL_DZ));

        // Original four satellite template islets lifted to orbit the higher lagoon.
        islet(level, chunk, origin.offset(41, 222, -20), false);
        islet(level, chunk, origin.offset(-46, 217, -6), false);
        islet(level, chunk, origin.offset(17, 228, 44), true);
        islet(level, chunk, origin.offset(-19, 221, -42), true);

        // Five additional procedural hanging islands forming a sweeping inverted sea archipelago.
        floatingIsland(level, clip, origin.offset(-40, 246, -28), 11, 14, true);
        floatingIsland(level, clip, origin.offset(24, 254, -36), 9, 12, false);
        floatingIsland(level, clip, origin.offset(-52, 236, 24), 12, 16, true);
        floatingIsland(level, clip, origin.offset(4, 268, 50), 10, 14, false);
        floatingIsland(level, clip, origin.offset(-22, 278, 18), 8, 11, false);

        // Floating stone arches bridging high islands across the sky.
        skyBridge(level, clip, origin.offset(-40, 246, -28), origin.offset(-19, 222, -42));
        skyBridge(level, clip, origin.offset(-22, 278, 18), origin.offset(4, 268, 50));
    }

    /// Pours the primary five-block waterfall column straight down to sea level with a subtle submerged glow.
    private static void mainWaterfall(WorldGenLevel level, BoundingBox clip, BlockPos lip) {
        if (!clip.intersects(lip.getX() - 3, lip.getZ() - 1, lip.getX() + 3, lip.getZ() + 1)) return;
        var stream = WATER.defaultBlockState().setValue(LiquidBlock.LEVEL, 8);
        for (int dx = -2; dx <= 2; dx++) {
            int x = lip.getX() + dx;
            int z = lip.getZ();
            for (int y = lip.getY(); y >= PelagicShoal.SEA_LEVEL; y--) {
                var pos = new BlockPos(x, y, z);
                if (clip.isInside(pos) && (level.isEmptyBlock(pos) || y >= lip.getY() - 1)) {
                    level.setBlock(pos, stream, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
                }
            }
            var glow = new BlockPos(x, PelagicShoal.SEA_LEVEL - 4, z);
            if (clip.isInside(glow)) {
                level.setBlock(glow, SEA_LANTERN.defaultBlockState(), Block.UPDATE_CLIENTS);
            }
        }
    }

    /// Writes only this chunk's portion of a template islet or waterfall.
    private static void islet(WorldGenLevel level, ChunkPos chunk, BlockPos center, boolean waterfall) {
        if (abs(chunk.getMiddleBlockX() - center.getX()) > 15
                || abs(chunk.getMiddleBlockZ() - center.getZ()) > 15) return;
        String part = waterfall ? "waterfall" : "crystal";
        MarineStructureTemplate.place(level, "shoal/sky_islet_" + part, center.offset(-7, 0, -7),
                Rotation.NONE, MarineStructureTemplate.clip(level, chunk));
        if (waterfall && chunk.equals(new ChunkPos(center))) {
            var stream = WATER.defaultBlockState().setValue(LiquidBlock.LEVEL, 8);
            for (var p = center.below(); p.getY() >= PelagicShoal.SEA_LEVEL && level.isEmptyBlock(p); p = p.below()) {
                level.setBlock(p, stream, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
            }
        }
    }

    /// Generates an inverted conical floating island with optional rim water pond and cascading silver stream.
    private static void floatingIsland(WorldGenLevel level, BoundingBox clip, BlockPos center,
                                       int radius, int depth, boolean waterfall) {
        if (!clip.intersects(center.getX() - radius, center.getZ() - radius,
                center.getX() + radius, center.getZ() + radius)) return;
        var stream = WATER.defaultBlockState().setValue(LiquidBlock.LEVEL, 8);
        for (int dx = -radius; dx <= radius; dx++) {
            for (int dz = -radius; dz <= radius; dz++) {
                double r = Math.hypot(dx, dz);
                if (r > radius) continue;
                double t = r / radius;
                int x = center.getX() + dx;
                int z = center.getZ() + dz;
                int drop = Math.max(1, (int) Math.round(depth * (1.0 - t * t)));
                int topY = center.getY() + (t > 0.7 ? 1 : 0);
                for (int y = center.getY() - drop; y <= topY; y++) {
                    var pos = new BlockPos(x, y, z);
                    if (!clip.isInside(pos)) continue;
                    BlockState state;
                    if (y == topY && t < 0.65 && waterfall) {
                        state = WATER.defaultBlockState();
                    } else if (y == topY) {
                        state = ((dx + dz) & 1) == 0 ? CALCITE.defaultBlockState() : SMOOTH_QUARTZ.defaultBlockState();
                    } else if (y >= center.getY() - 2) {
                        state = PRISMARINE.defaultBlockState();
                    } else if (y == center.getY() - drop && Math.floorMod(Mth.getSeed(x, y, z), 5) == 0) {
                        state = SEA_LANTERN.defaultBlockState();
                    } else {
                        state = y % 3 == 0 ? TUFF.defaultBlockState() : DARK_PRISMARINE.defaultBlockState();
                    }
                    level.setBlock(pos, state, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
                }
                if (abs(dx) <= 1 && dz == 0 && (dx + dz) == 0 && !waterfall) {
                    var spire = new BlockPos(x, center.getY() + 2, z);
                    if (clip.isInside(spire)) level.setBlock(spire, AMETHYST_CLUSTER.defaultBlockState(), Block.UPDATE_CLIENTS);
                }
            }
        }
        if (waterfall) {
            for (int y = center.getY(); y >= PelagicShoal.SEA_LEVEL; y--) {
                var pos = new BlockPos(center.getX(), y, center.getZ() + radius - 1);
                if (clip.isInside(pos) && level.isEmptyBlock(pos)) {
                    level.setBlock(pos, stream, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
                }
            }
        }
    }

    /// Spans a delicate arched floating stone bridge between two neighboring sky islands.
    private static void skyBridge(WorldGenLevel level, BoundingBox clip, BlockPos from, BlockPos to) {
        int steps = Math.max(abs(to.getX() - from.getX()), abs(to.getZ() - from.getZ()));
        for (int i = 0; i <= steps; i++) {
            double t = (double) i / steps;
            int x = (int) Math.round(Mth.lerp(t, from.getX(), to.getX()));
            int z = (int) Math.round(Mth.lerp(t, from.getZ(), to.getZ()));
            int arch = (int) Math.round(Math.sin(t * Math.PI) * 9.0);
            int y = (int) Math.round(Mth.lerp(t, from.getY(), to.getY())) + arch;
            if (!clip.intersects(x - 1, z - 1, x + 1, z + 1)) continue;
            for (int ox = -1; ox <= 1; ox++) {
                var pos = new BlockPos(x + ox, y, z);
                if (clip.isInside(pos)) {
                    level.setBlock(pos, (i % 6 == 0 && ox == 0 ? SEA_LANTERN : CALCITE).defaultBlockState(),
                            Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
                }
            }
        }
    }
}
