// Copyright (c) 2026 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish.shoal;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.BonemealableBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;

import static net.minecraft.world.level.block.state.properties.BlockStateProperties.OPEN;

/// A submerged tide indicator that retains its last pose during slack water.
@NotNullByDefault
final class TideFanCoralBlock extends Block implements BonemealableBlock {
    /// Block codec for transplantable coral.
    private static final MapCodec<TideFanCoralBlock> CORAL_CODEC = simpleCodec(TideFanCoralBlock::new);
    /// Selection bounds of a fanned-out colony.
    private static final VoxelShape SPREAD = Block.box(0, 0, 0, 16, 14, 16);
    /// Selection bounds while the fronds are folded.
    private static final VoxelShape FOLDED = Block.box(4, 0, 4, 12, 12, 12);

    /// Creates a dormant fan.
    TideFanCoralBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(OPEN, false));
    }

    /// Serializes the fan.
    @Override
    protected MapCodec<TideFanCoralBlock> codec() {
        return CORAL_CODEC;
    }

    /// Stores the current frond pose in the chunk.
    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(OPEN);
    }

    /// Requires a full water source at the placement site.
    @Override
    public @Nullable BlockState getStateForPlacement(BlockPlaceContext context) {
        Level level = context.getLevel();
        if (!level.getFluidState(context.getClickedPos()).isSourceOfType(Fluids.WATER)) return null;
        return defaultBlockState().setValue(OPEN, spread(level));
    }

    /// Requires solid ground.
    @Override
    protected boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) {
        return level.getBlockState(pos.below()).isFaceSturdy(level, pos.below(), Direction.UP);
    }

    /// Drops a detached colony and keeps the surrounding water flowing.
    @Override
    protected BlockState updateShape(BlockState state, Direction direction, BlockState neighbor,
                                     LevelAccessor level, BlockPos pos, BlockPos neighborPos) {
        if (direction == Direction.DOWN && !canSurvive(state, level, pos)) return Blocks.AIR.defaultBlockState();
        level.scheduleTick(pos, Fluids.WATER, Fluids.WATER.getTickDelay(level));
        return state;
    }

    /// Preserves water through the colony, like seagrass.
    @Override
    protected FluidState getFluidState(BlockState state) {
        return Fluids.WATER.getSource(false);
    }

    /// Adapts the selection bounds to the current tide.
    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return state.getValue(OPEN) ? SPREAD : FOLDED;
    }

    /// Starts tracking the global tide after a transplant.
    @Override
    protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState previous, boolean moved) {
        if (!level.isClientSide && !previous.is(this)) level.scheduleTick(pos, this, 1);
    }

    /// Keeps the previous half-cycle's posture through slack water, or opens fully during Starlight Tide.
    private static boolean spread(Level level) {
        if (org.glavo.mcmod.pufferfish.weather.PufferfishWeather.isActive(
                level, org.glavo.mcmod.pufferfish.weather.PufferfishWeatherType.STARLIGHT_TIDE)) {
            return true;
        }
        long time = level.getGameTime();
        int tide = PelagicShoal.tide(time);
        return tide > 0 || tide == 0 && PelagicShoal.tide(time - 120) > 0;
    }

    /// Periodically resynchronizes after a chunk is reloaded.
    @Override
    protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        long time = level.getGameTime();
        boolean open = spread(level);
        if (state.getValue(OPEN) != open) level.setBlock(pos, state.setValue(OPEN, open), UPDATE_CLIENTS);
        level.scheduleTick(pos, this, 40 - Math.floorMod(time, 40));
    }

    /// Any rooted colony can produce a cutting.
    @Override
    public boolean isValidBonemealTarget(LevelReader level, BlockPos pos, BlockState state) {
        return true;
    }

    /// Bone meal always yields a cutting.
    @Override
    public boolean isBonemealSuccess(Level level, RandomSource random, BlockPos pos, BlockState state) {
        return true;
    }

    /// Produces a transplant without modifying the neighboring water.
    @Override
    public void performBonemeal(ServerLevel level, RandomSource random, BlockPos pos, BlockState state) {
        popResource(level, pos, new ItemStack(this));
    }
}
