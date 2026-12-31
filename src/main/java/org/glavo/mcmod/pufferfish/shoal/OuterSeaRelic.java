// Copyright (c) 2026 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish.shoal;

import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.BubbleColumnBlock;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.levelgen.RandomState;
import org.glavo.mcmod.pufferfish.worldgen.MarineStructureTemplate;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;

import static java.lang.Math.abs;
import static net.minecraft.world.level.block.Blocks.*;

/// A waterline mirror or trench diving bell, fully contained within its generating chunk.
@NotNullByDefault
record OuterSeaRelic(BlockPos center, boolean mirror, Rotation rotation, boolean alternate) {
    /// Chooses a level patch with clearance for both the rotating template and a safe swimming lane.
    static @Nullable OuterSeaRelic locate(RandomState terrain, long seed, ChunkPos chunk) {
        var random = RandomSource.create(seed ^ Mth.getSeed(chunk.x, 4, chunk.z));
        if (random.nextInt(8) != 0) return null;
        int x = chunk.getMiddleBlockX(), z = chunk.getMiddleBlockZ();
        String region = ShoalTerrain.region(terrain, x, z);
        boolean mirror = region.equals(ShoalBiomes.MIRROR_SEA);
        if (!mirror && !region.equals(ShoalBiomes.SILENT_TRENCH)) return null;
        if (ShoalTerrain.site(x, z).nearPool(x, z)) return null;
        int low = Integer.MAX_VALUE, high = Integer.MIN_VALUE;
        for (int dx = -7; dx <= 7; dx++) for (int dz = -7; dz <= 7; dz++) {
            int bx = x + dx, bz = z + dz;
            if (ShoalTerrain.reserved(bx, bz)) return null;
            int bed = ShoalTerrain.floor(terrain, bx, bz);
            high = Math.max(high, bed);
            low = Math.min(low, bed);
            if (mirror ? low < 109 || high > 128 : high > 62 || high - low > 24) return null;
        }
        return new OuterSeaRelic(new BlockPos(x, mirror ? 128 : high + 4, z), mirror, Rotation.getRandom(random), random.nextBoolean());
    }

    /// Transforms a local offset from the midpoint of the entrance into a world position.
    BlockPos frame(int side, int height, int depth) {
        return center.offset(new BlockPos(side, height, depth).rotate(rotation));
    }

    /// Places the decorative shell between terrain preparation and the final escape lift.
    void build(WorldGenLevel level, RandomState terrain) {
        var clip = MarineStructureTemplate.clip(level, new ChunkPos(center));
        if (mirror) {
            channel(level, terrain);
            MarineStructureTemplate.place(level, alternate ? "shoal/mirror_arch_wide" : "shoal/mirror_arch_tall",
                    frame(-7, -11, -3), rotation, clip);
        } else {
            MarineStructureTemplate.place(level, alternate ? "shoal/trench_bell_tilted" : "shoal/trench_bell_intact",
                    frame(-6, -3, -6), rotation, clip);
            anchors(level, terrain);
        }
    }

    /// Scoops a tapered lagoon into the salt flat so the submerged half of the arch is visible.
    private void channel(WorldGenLevel level, RandomState terrain) {
        for (int side = -7; side <= 7; side++) for (int depth = -7; depth <= 7; depth++) {
            var pos = frame(side, 0, depth);
            int original = ShoalTerrain.floor(terrain, pos.getX(), pos.getZ());
            int bottom = (alternate ? 119 : 116) + Math.max(0, abs(side) - 4) + Math.max(0, abs(depth) - 2) * 2;
            if (abs(side) <= 2) bottom = Math.min(124, bottom);
            bottom = Math.min(original, bottom);
            if (depth == 0 && abs(side) <= 1) bottom = alternate ? 120 : 117;
            for (int y = original + 1; y < bottom; y++) level.setBlock(pos.atY(y), CALCITE.defaultBlockState(), Block.UPDATE_CLIENTS);
            level.setBlock(pos.atY(bottom), SMOOTH_QUARTZ.defaultBlockState(), Block.UPDATE_CLIENTS);
            for (int y = bottom + 1; y <= original; y++) {
                level.setBlock(pos.atY(y), (y < 128 ? WATER : AIR).defaultBlockState(), Block.UPDATE_CLIENTS);
            }
        }
    }

    /// Extends the four chain legs down to the actual trench floor, then starts the return current.
    private void anchors(WorldGenLevel level, RandomState terrain) {
        for (int side = -3; side <= 3; side += 6) for (int depth = -3; depth <= 3; depth += 6) {
            var leg = frame(side, -3, depth);
            int bed = ShoalTerrain.floor(terrain, leg.getX(), leg.getZ());
            for (int y = bed + 1; y < leg.getY(); y++) {
                var state = y <= bed + 2 ? POLISHED_BLACKSTONE_BRICKS.defaultBlockState()
                        : CHAIN.defaultBlockState().setValue(BlockStateProperties.WATERLOGGED, true);
                level.setBlock(leg.atY(y), state, Block.UPDATE_CLIENTS);
            }
        }
        var lift = frame(6, 0, 0);
        var source = lift.atY(ShoalTerrain.floor(terrain, lift.getX(), lift.getZ()) + 1);
        level.setBlock(source, SOUL_SAND.defaultBlockState(), Block.UPDATE_CLIENTS);
        BubbleColumnBlock.updateColumn(level, source.above(), SOUL_SAND.defaultBlockState());
    }

    /// The embedded barrel faces the dry interior.
    BlockPos cache() {
        return frame(0, 1, -3);
    }
}
