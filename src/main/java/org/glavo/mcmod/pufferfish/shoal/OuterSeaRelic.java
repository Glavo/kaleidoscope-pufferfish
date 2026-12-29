// Copyright (c) 2026 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish.shoal;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.BarrelBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.BubbleColumnBlock;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.storage.loot.LootTable;
import org.glavo.mcmod.pufferfish.PufferfishPlease;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;

import static java.lang.Math.abs;
import static java.lang.Math.max;
import static net.minecraft.world.level.block.Blocks.*;

/// A waterline mirror or a trench diving bell, fully contained within its generating chunk.
@NotNullByDefault
record OuterSeaRelic(BlockPos center, boolean mirror, boolean acrossX, long lootSeed) {
    /// Salvage found inside the dry chamber.
    private static final ResourceKey<LootTable> CACHE = ResourceKey.create(Registries.LOOT_TABLE,
            PufferfishPlease.id("chests/silent_trench"));

    /// Accepts only unoccupied terrain with enough room for every support and the full swimming lane.
    static @Nullable OuterSeaRelic locate(RandomState terrain, long seed, ChunkPos chunk) {
        var random = RandomSource.create(seed ^ Mth.getSeed(chunk.x, 4, chunk.z));
        if (random.nextInt(8) != 0) return null;
        int x = chunk.getMiddleBlockX() + random.nextInt(3) - 1;
        int z = chunk.getMiddleBlockZ() + random.nextInt(3) - 1;
        String region = ShoalTerrain.region(terrain, x, z);
        boolean mirror = region.equals("mirror_sea");
        if (!mirror && !region.equals("silent_trench")) return null;
        if (ShoalTerrain.site(x, z).nearPool(x, z)) return null;
        int low = Integer.MAX_VALUE, high = Integer.MIN_VALUE;
        for (int dx = -6; dx <= 6; dx++) for (int dz = -6; dz <= 6; dz++) {
            int bx = x + dx, bz = z + dz;
            if (ShoalTerrain.reserved(bx, bz)) return null;
            int bed = ShoalTerrain.floor(terrain, bx, bz);
            high = max(high, bed);
            low = Math.min(low, bed);
            if (mirror ? low < 106 || high > 120 : high > 48 || high - low > 16) return null;
        }
        return new OuterSeaRelic(new BlockPos(x, mirror ? 128 : high + 4, z), mirror, random.nextBoolean(), random.nextLong());
    }

    /// Builds in the terrain volume checked by the location pass.
    void build(WorldGenLevel level, RandomState terrain) {
        if (mirror) prism(level, terrain);
        else bell(level, terrain);
    }

    /// Turns the mirror to face one of the two horizontal axes.
    BlockPos frame(int side, int height, int depth) {
        return acrossX ? center.offset(side, height, depth) : center.offset(depth, height, side);
    }

    /// Only the prism rises above sea level. Neither structure replaces existing terrain.
    private static void put(WorldGenLevel level, BlockPos pos, Block block) {
        if (level.getBlockState(pos).is(WATER) || pos.getY() >= 128 && level.isEmptyBlock(pos)) {
            level.setBlock(pos, block.defaultBlockState(), Block.UPDATE_CLIENTS);
        }
    }

    /// Reflects the frame in the surface between Y=127 and Y=128, leaving its middle clear for boats.
    private void prism(WorldGenLevel level, RandomState terrain) {
        for (int side = -6; side <= 6; side++) {
            int radius = abs(side);
            for (int dy = max(0, 5 - radius); dy <= 6 - radius; dy++) {
                Block stone = radius == 3 && dy == 3 ? SEA_LANTERN : radius + dy == 6 ? CALCITE
                        : radius == 0 ? BUDDING_AMETHYST : AMETHYST_BLOCK;
                put(level, frame(side, dy, 0), stone);
                put(level, frame(side, -dy - 1, 0), stone);
                if (radius + dy == 6 && radius > 0 && radius < 6) {
                    for (int depth = -1; depth <= 1; depth += 2) {
                        put(level, frame(side, dy, depth), LIGHT_BLUE_STAINED_GLASS);
                        put(level, frame(side, -dy - 1, depth), LIGHT_BLUE_STAINED_GLASS);
                    }
                }
            }
            if (radius > 1) continue;
            var foot = frame(side, -7 + radius, 0);
            int bed = ShoalTerrain.floor(terrain, foot.getX(), foot.getZ());
            for (int y = bed + 1; y < foot.getY(); y++) put(level, foot.atY(y), radius == 0 ? AMETHYST_BLOCK : CALCITE);
        }
        for (var facing : Direction.Plane.VERTICAL) {
            boolean submerged = facing == Direction.UP;
            var tip = frame(0, submerged ? -5 : 4, 0);
            var crystal = AMETHYST_CLUSTER.defaultBlockState().setValue(BlockStateProperties.FACING, facing)
                    .setValue(BlockStateProperties.WATERLOGGED, submerged);
            level.setBlock(tip, crystal, Block.UPDATE_CLIENTS);
        }
    }

    /// Raised windows, a recessed barrel and an open bottom keep the central refuge dry and accessible.
    private void bell(WorldGenLevel level, RandomState terrain) {
        for (int dx = -4; dx <= 4; dx++) for (int dz = -4; dz <= 4; dz++) {
            int radius = max(abs(dx), abs(dz));
            int reach = abs(dx) + abs(dz);
            if (reach > 6) continue;
            var base = center.offset(dx, 0, dz);
            if (reach == 6 && radius == 3) {
                int bed = ShoalTerrain.floor(terrain, base.getX(), base.getZ());
                for (int y = bed + 1; y < base.getY(); y++) put(level, base.atY(y), POLISHED_BLACKSTONE_BRICKS);
            }
            for (int dy = 0; dy <= 8 - radius; dy++) {
                var pos = base.above(dy);
                if (pos.equals(cache())) continue;
                Block block;
                if (radius < 3 && dy < 5 - radius) block = AIR;
                else if (radius == 3 && dy > 0 && dy < 3 && reach <= 4) block = CYAN_STAINED_GLASS;
                else if (radius == 4 && dy > 0 && dy < 4) continue;
                else if (radius == 0 && dy >= 7 || radius == 3 && dy == 0 && reach == 3) block = SEA_LANTERN;
                else if (dy == 0 || dy == 8 - radius) block = WAXED_OXIDIZED_CUT_COPPER;
                else block = DEEPSLATE_TILES;
                put(level, pos, block);
            }
        }
        level.setBlock(cache(), BARREL.defaultBlockState().setValue(BarrelBlock.FACING, Direction.SOUTH), Block.UPDATE_CLIENTS);
        if (level.getBlockEntity(cache()) instanceof BarrelBlockEntity barrel) barrel.setLootTable(CACHE, lootSeed);
        // The air column is visible from the surface and provides a route out after a long dive.
        var lift = frame(6, 0, 0);
        var source = lift.atY(ShoalTerrain.floor(terrain, lift.getX(), lift.getZ()) + 1);
        put(level, source, SOUL_SAND);
        BubbleColumnBlock.updateColumn(level, source.above(), SOUL_SAND.defaultBlockState());
    }

    /// The barrel faces into the air pocket on the north wall.
    BlockPos cache() {
        return center.offset(0, 1, -3);
    }
}
