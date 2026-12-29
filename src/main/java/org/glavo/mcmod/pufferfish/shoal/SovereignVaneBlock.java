// Copyright (c) 2026 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish.shoal;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.phys.BlockHitResult;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;

import static net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_FACING;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.LIT;

/// A quarter-turn outlet that vents the leviathan when its lit side faces the center.
@NotNullByDefault
final class SovereignVaneBlock extends Block {
    /// Codec for a fixed nozzle.
    private static final MapCodec<SovereignVaneBlock> VANE_CODEC = simpleCodec(SovereignVaneBlock::new);

    /// Starts sealed between encounters.
    SovereignVaneBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(LIT, false));
    }

    /// Supplies the fixture codec.
    @Override
    protected MapCodec<SovereignVaneBlock> codec() {
        return VANE_CODEC;
    }

    /// Lighting distinguishes working outlets from sealed ones.
    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(HORIZONTAL_FACING, LIT);
    }

    /// The four rotated sectors of the citadel start with the same quarter-turn to the center.
    @Override
    protected BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(HORIZONTAL_FACING, rotation.rotate(state.getValue(HORIZONTAL_FACING)));
    }

    /// Rotates an available outlet, letting the current boss validate the entire path.
    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (!(level instanceof ServerLevel server)) return InteractionResult.SUCCESS;
        var center = SovereignCitadel.center(pos.getX(), pos.getZ());
        @Nullable var boss = BrokenGillBellBlock.guardian(server, center);
        if (boss == null || !boss.isAlive() || boss.phase() != PelagicLeviathan.HOLD || !state.getValue(LIT)) {
            player.displayClientMessage(Component.translatable("message.pufferfish_please.leviathan.sealed"), true);
            return InteractionResult.CONSUME;
        }
        Direction facing = state.getValue(HORIZONTAL_FACING).getClockWise();
        level.setBlockAndUpdate(pos, state.setValue(HORIZONTAL_FACING, facing));
        level.playSound(null, pos, SoundEvents.COPPER_BULB_TURN_ON, SoundSource.BLOCKS, 1, 1);
        if (pos.relative(facing, 13).equals(center.above()) && !boss.vent(server, pos, facing)) {
            player.displayClientMessage(Component.translatable("message.pufferfish_please.leviathan.obstructed"), true);
        }
        return InteractionResult.CONSUME;
    }
}
