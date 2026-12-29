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
import org.glavo.mcmod.pufferfish.worldgen.MarineStructureTemplate;
import org.jetbrains.annotations.NotNullByDefault;

import static net.minecraft.world.level.block.Blocks.*;

/// A suspended lagoon, seven tidal rings and four orbiting crystal islets.
@NotNullByDefault
final class SkyArchipelago {
    /// No generator state is shared across chunks.
    private SkyArchipelago() {}

    /// The high biome includes each satellite without changing the ocean beneath it.
    static boolean contains(ShoalTerrain.Site site, int x, int z) {
        int dx = x - site.poolX(), dz = z - site.poolZ();
        return dx * dx + dz * dz <= 58 * 58;
    }

    /// Builds a sealed, irregular basin independently of neighboring column generation.
    static void pool(BlockState[] blocks, int x, int z, double detail) {
        int edge = Math.max(Math.abs(x), Math.abs(z));
        if (edge <= 3) {
            lift(blocks, x, z, edge);
            return;
        }
        double a = Math.atan2(z, x);
        double radius = Math.hypot(x, z);
        double lobes = 4.3 * Math.cos(3 * a) + 2.8 * Math.sin(5 * a);
        double shore = 18 + lobes * .62;
        double noise = Mth.clamp(detail, -1, 1);
        double outer = Math.max(shore + 4, 24 + lobes + 3 * noise);
        if (radius > outer) return;
        double band = radius / outer;
        int peak = radius >= shore ? 208 + (int) Math.max(0, (outer - radius) * .55 + noise * 2)
                : Math.min(206, 198 + (int) (radius * 7 / shore + 1.5 * noise));
        int base = (int) (153 + 46 * Math.sqrt(band) + noise * 5 + 3 * Math.sin(a * 7));
        base = Math.min(base, peak - 3);
        for (int y = base; y < peak; y++) {
            var rock = y < base + 3 ? DEEPSLATE : y < base + 7 ? TUFF
                    : y < peak - 3 ? DARK_PRISMARINE : noise > .18 ? PRISMARINE_BRICKS : PRISMARINE;
            blocks[y] = rock.defaultBlockState();
        }
        blocks[peak] = (radius >= shore ? noise > 0 ? CALCITE : SMOOTH_QUARTZ
                : noise < -.4 ? AMETHYST_BLOCK : PRISMARINE_BRICKS).defaultBlockState();
        if (peak < 207) Arrays.fill(blocks, peak + 1, 208, WATER.defaultBlockState());
        int decoration = Math.floorMod(Mth.getSeed(x, base, z), 41);
        if (decoration == 0) {
            blocks[base - 1] = POINTED_DRIPSTONE.defaultBlockState()
                    .setValue(BlockStateProperties.VERTICAL_DIRECTION, Direction.DOWN);
        } else if (decoration == 1) {
            blocks[base - 1] = AMETHYST_CLUSTER.defaultBlockState().setValue(BlockStateProperties.FACING, Direction.DOWN);
        } else if (decoration == 2) {
            blocks[base - 1] = GLOW_LICHEN.defaultBlockState().setValue(BlockStateProperties.UP, true);
        } else if (decoration == 3 && band > .7) {
            Arrays.fill(blocks, base - 4, base, CHAIN.defaultBlockState());
            blocks[base - 5] = SOUL_LANTERN.defaultBlockState().setValue(BlockStateProperties.HANGING, true);
        }
    }

    /// Vanilla structure void admits swimmers but rejects liquid spread between the copper collars.
    private static void lift(BlockState[] blocks, int x, int z, int edge) {
        if (edge < 3) {
            Arrays.fill(blocks, 127, 208, WATER.defaultBlockState());
            if (x == 2 && z == 0) {
                blocks[124] = SOUL_SAND.defaultBlockState();
                Arrays.fill(blocks, 125, 208, BUBBLE_COLUMN.defaultBlockState().setValue(BubbleColumnBlock.DRAG_DOWN, false));
            }
            return;
        }
        int along = Math.min(Math.abs(x), Math.abs(z));
        Arrays.fill(blocks, 128, 200, (along == 3 ? CHAIN : STRUCTURE_VOID).defaultBlockState());
        for (int y = 127; y <= 199; y += 12) {
            var band = along == 0 ? SEA_LANTERN : along == 1 ? WAXED_CHISELED_COPPER
                    : along == 2 ? WAXED_WEATHERED_CUT_COPPER : WAXED_OXIDIZED_CHISELED_COPPER;
            blocks[y] = band.defaultBlockState();
        }
        Arrays.fill(blocks, 200, 208, WATER.defaultBlockState());
    }

    /// The templates fit in a fifteen-block square, and the two open outlets continue to sea level.
    static void decorate(WorldGenLevel level, ChunkPos chunk) {
        var site = ShoalTerrain.site(chunk.getMiddleBlockX(), chunk.getMiddleBlockZ());
        if (Math.abs(chunk.getMiddleBlockX() - site.poolX()) > 64
                || Math.abs(chunk.getMiddleBlockZ() - site.poolZ()) > 64) return;
        var origin = new BlockPos(site.poolX(), 0, site.poolZ());
        islet(level, chunk, origin.offset(41, 196, -18), false);
        islet(level, chunk, origin.offset(-46, 187, -6), false);
        islet(level, chunk, origin.offset(17, 199, 44), true);
        islet(level, chunk, origin.offset(-19, 191, -42), true);
    }

    /// Writes only this chunk's portion of an island or waterfall.
    private static void islet(WorldGenLevel level, ChunkPos chunk, BlockPos center, boolean waterfall) {
        if (Math.abs(chunk.getMiddleBlockX() - center.getX()) > 15
                || Math.abs(chunk.getMiddleBlockZ() - center.getZ()) > 15) return;
        String part = waterfall ? "waterfall" : "crystal";
        MarineStructureTemplate.place(level, "shoal/sky_islet_" + part, center.offset(-7, 0, -7),
                Rotation.NONE, MarineStructureTemplate.clip(level, chunk));
        if (waterfall && chunk.equals(new ChunkPos(center))) {
            var stream = WATER.defaultBlockState().setValue(LiquidBlock.LEVEL, 8);
            for (var p = center.below(); p.getY() >= 128 && level.isEmptyBlock(p); p = p.below()) {
                level.setBlock(p, stream, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
            }
        }
    }
}
