// Copyright (c) 2026 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish.shoal;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SimpleWaterloggedBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.NotNullByDefault;

import static net.minecraft.world.level.block.state.properties.BlockStateProperties.AGE_2;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_FACING;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.WATERLOGGED;

/// A waterloggable trophy whose fins spread and eyes brighten with each breath.
@NotNullByDefault
final class LeviathanEffigyBlock extends Block implements SimpleWaterloggedBlock {
    /// Codec for the placeable trophy.
    private static final MapCodec<LeviathanEffigyBlock> EFFIGY_CODEC = simpleCodec(LeviathanEffigyBlock::new);
    /// A constant support keeps changes in the silhouette from moving other entities.
    private static final VoxelShape SHAPE = Block.box(2, 0, 2, 14, 14, 14);

    /// Starts dry and deflated.
    LeviathanEffigyBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(WATERLOGGED, false).setValue(AGE_2, 0));
    }

    /// Supplies the trophy codec.
    @Override
    protected MapCodec<LeviathanEffigyBlock> codec() {
        return EFFIGY_CODEC;
    }

    /// Stores orientation, water and one of three expansion poses.
    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(HORIZONTAL_FACING, WATERLOGGED, AGE_2);
    }

    /// The outline includes the plinth and body.
    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPE;
    }

    /// Faces the placing player.
    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return defaultBlockState().setValue(HORIZONTAL_FACING, context.getHorizontalDirection().getOpposite())
                .setValue(WATERLOGGED, context.getLevel().isWaterAt(context.getClickedPos()));
    }

    /// Preserves the source under submerged trophies.
    @Override
    protected FluidState getFluidState(BlockState state) {
        return state.getValue(WATERLOGGED) ? Fluids.WATER.getSource(false) : super.getFluidState(state);
    }

    /// Schedules normal fluid propagation after neighboring changes.
    @Override
    protected BlockState updateShape(BlockState state, Direction direction, BlockState neighbor, LevelAccessor level,
                                     BlockPos pos, BlockPos neighborPos) {
        if (state.getValue(WATERLOGGED)) level.scheduleTick(pos, Fluids.WATER, Fluids.WATER.getTickDelay(level));
        return super.updateShape(state, direction, neighbor, level, pos, neighborPos);
    }

    /// Starts the breathing cycle once, including when placed by a command.
    @Override
    protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState old, boolean moving) {
        if (!level.isClientSide && !old.is(this)) level.scheduleTick(pos, this, 12);
    }

    /// Alternates between the two extremes through the intermediate pose.
    @Override
    protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        int next = Math.abs((int) (level.getGameTime() / 12 % 4) - 2);
        if (state.getValue(AGE_2) != next) level.setBlock(pos, state.setValue(AGE_2, next), Block.UPDATE_CLIENTS);
        level.scheduleTick(pos, this, 12);
    }

    /// Releases small bubbles at the mouth while submerged.
    @Override
    public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource random) {
        if (!state.getValue(WATERLOGGED) || state.getValue(AGE_2) != 2) return;
        var side = state.getValue(HORIZONTAL_FACING);
        level.addParticle(ParticleTypes.BUBBLE, pos.getX() + .5 + .46 * side.getStepX(), pos.getY() + .42,
                pos.getZ() + .5 + .46 * side.getStepZ(), 0, .06, 0);
    }
}
