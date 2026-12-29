// Copyright (c) 2026 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish.shoal;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.BlockHitResult;
import org.jetbrains.annotations.NotNullByDefault;

import static net.minecraft.world.level.block.state.properties.BlockStateProperties.AGE_2;

/// A permanent hall fixture with three stages: locked, harvested and ripe.
@NotNullByDefault
final class ReturnCoralBlock extends Block {
    /// Block codec for the harvest point.
    private static final MapCodec<ReturnCoralBlock> CORAL_CODEC = simpleCodec(ReturnCoralBlock::new);

    /// Creates a locked colony.
    ReturnCoralBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(AGE_2, 0));
    }

    /// Serializes the harvest point.
    @Override
    protected MapCodec<ReturnCoralBlock> codec() {
        return CORAL_CODEC;
    }

    /// Persists the hall's unlock and harvest status across chunk reloads.
    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(AGE_2);
    }

    /// Leaves the permanent colony submerged.
    @Override
    protected FluidState getFluidState(BlockState state) {
        return Fluids.WATER.getSource(false);
    }

    /// Waits until the next outgoing tide, including when harvested during the present one.
    static int ticksUntilHarvest(long time) {
        return 1200 - Math.floorMod(time - 600, 1200);
    }

    /// Claims one shared crop, recording depletion before giving or dropping any plates.
    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (state.getValue(AGE_2) != 2) return InteractionResult.PASS;
        if (!level.isClientSide && level.getBlockState(pos) == state) {
            level.setBlockAndUpdate(pos, state.setValue(AGE_2, 1));
            level.scheduleTick(pos, this, ticksUntilHarvest(level.getGameTime()));
            var crop = new ItemStack(TidalBlocks.GILL_PLATE.get(), 4);
            if (!player.addItem(crop)) player.drop(crop, false);
            level.playSound(null, pos, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.BLOCKS, 1.2F, 1.3F);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    /// A new tide restores a single crop without accumulating unattended harvests.
    @Override
    protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        if (state.getValue(AGE_2) != 1) return;
        level.setBlockAndUpdate(pos, state.setValue(AGE_2, 2));
        level.sendParticles(ParticleTypes.WAX_ON, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5,
                12, 0.3, 0.3, 0.3, 0.03);
    }
}
