// Copyright (c) 2026 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish.worldgen;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import org.jetbrains.annotations.NotNullByDefault;

/// Adds small colonies on exposed, submerged masonry without replacing a fixture or dry pocket.
@NotNullByDefault
final class MarineOvergrowthPass {
    /// A possible support and the decoration chosen for its upper face.
    @NotNullByDefault
    private record Patch(BlockPos support, BlockState colony) {}

    /// Only a sparse sample of the current slice reaches this pass.
    private final List<Patch> patches = new ArrayList<>();

    /// Ignores transparent blocks, machinery and protected inlays.
    void offer(BlockPos pos, BlockState state, long salt, boolean sediment) {
        if (!state.is(Blocks.TUFF_BRICKS) && !state.is(Blocks.PRISMARINE) && !state.is(Blocks.DEEPSLATE_BRICKS)
                && !state.is(Blocks.MOSSY_STONE_BRICKS) && !state.is(Blocks.DEEPSLATE_TILES)) return;
        BlockState plant = switch ((int) (salt >>> 31 & 7)) {
            case 0 -> Blocks.SEA_PICKLE.defaultBlockState().setValue(BlockStateProperties.PICKLES, 1 + (int) ((salt >>> 19) % 3));
            case 1 -> Blocks.TUBE_CORAL_FAN.defaultBlockState();
            case 2, 3 -> Blocks.SEAGRASS.defaultBlockState();
            case 4 -> Blocks.KELP.defaultBlockState().setValue(BlockStateProperties.AGE_25, 25);
            case 5 -> sediment ? Blocks.GRAVEL.defaultBlockState() : Blocks.BRAIN_CORAL_FAN.defaultBlockState();
            default -> Blocks.GLOW_LICHEN.defaultBlockState().setValue(BlockStateProperties.DOWN, true)
                    .setValue(BlockStateProperties.WATERLOGGED, true);
        };
        patches.add(new Patch(pos, plant));
    }

    /// Checks only the candidate and its direct support, both within the placement clip.
    void place(WorldGenLevel level, BoundingBox clip) {
        for (var patch : patches) {
            var above = patch.support.above();
            if (clip.isInside(above) && level.getBlockState(above).is(Blocks.WATER)
                    && level.getBlockState(patch.support).isFaceSturdy(level, patch.support, Direction.UP)) {
                int flags = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;
                if (patch.colony.is(Blocks.KELP) && clip.isInside(above.above()) && level.getBlockState(above.above()).is(Blocks.WATER)) {
                    level.setBlock(above, Blocks.KELP_PLANT.defaultBlockState(), flags);
                    above = above.above();
                }
                level.setBlock(above, patch.colony, flags);
            }
        }
    }
}
