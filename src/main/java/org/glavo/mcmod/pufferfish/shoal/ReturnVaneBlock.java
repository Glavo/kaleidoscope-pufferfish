// Copyright (c) 2026 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish.shoal;

import com.mojang.serialization.MapCodec;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.BubbleColumnBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

import static net.minecraft.world.level.block.state.properties.BlockStateProperties.AGE_2;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.FACING;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.LIT;

/// Three fixed outlets form an independent water circuit in each Return Hall.
@NotNullByDefault
final class ReturnVaneBlock extends GillBrickBlock {
    /// Block codec for the fixed outlets.
    private static final MapCodec<ReturnVaneBlock> VANE_CODEC = simpleCodec(ReturnVaneBlock::new);
    /// Vane positions followed by the coral pedestal, relative to the well floor.
    private static final @Unmodifiable List<BlockPos> CHANNEL = List.of(
            new BlockPos(-4, 1, -4), new BlockPos(2, 1, -4), new BlockPos(2, 1, 0), new BlockPos(2, 4, 0));
    /// The reward state also records permanent activation in the chunk.
    private static final BlockPos CORAL = CHANNEL.getLast().above();

    /// Creates a dormant vane.
    ReturnVaneBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(LIT, false));
    }

    /// Serializes this fixture.
    @Override
    protected MapCodec<ReturnVaneBlock> codec() {
        return VANE_CODEC;
    }

    /// The illuminated vanes show the consecutive connected segments.
    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(LIT);
    }

    /// Locates the matching coral without requiring any particular world or absolute position.
    private static @Nullable BlockPos findWell(Level level, BlockPos pos) {
        for (int i = 0; i < 3; i++) {
            BlockPos well = pos.subtract(CHANNEL.get(i));
            BlockPos coral = well.offset(CORAL);
            if (!level.isLoaded(coral) || !level.getBlockState(coral).is(TidalBlocks.RETURN_CORAL.get())) continue;
            if (CHANNEL.stream().limit(3).map(well::offset).allMatch(p ->
                    level.isLoaded(p) && level.getBlockState(p).is(TidalBlocks.RETURN_VANE.get()))) return well;
        }
        return null;
    }

    /// Checks both the nozzle and all intervening cells, excluding the receiving fixture.
    private static boolean connected(Level level, BlockPos pos, BlockPos target, Direction direction) {
        int length = pos.distManhattan(target);
        if (!pos.relative(direction, length).equals(target)) return false;
        for (int step = 1; step < length; step++) {
            if (!openWater(level, pos.relative(direction, step))) return false;
        }
        return true;
    }

    /// Advances the lit path until the first misdirected or blocked segment.
    private static int refresh(ServerLevel level, BlockPos well) {
        int count = 0;
        for (int i = 0; i < 3; i++) {
            BlockPos pos = well.offset(CHANNEL.get(i));
            BlockState state = level.getBlockState(pos);
            boolean lit = count == i && connected(level, pos, well.offset(CHANNEL.get(i + 1)), state.getValue(FACING));
            if (lit) count++;
            if (lit != state.getValue(LIT)) level.setBlockAndUpdate(pos, state.setValue(LIT, lit));
        }
        return count;
    }

    /// Solving the circuit opens a permanent lift. Further touches only replay its signal.
    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (!(level instanceof ServerLevel server)) return InteractionResult.SUCCESS;
        @Nullable BlockPos well = findWell(level, pos);
        if (well == null) return InteractionResult.PASS;
        BlockPos coralPos = well.offset(CORAL);
        BlockState coral = level.getBlockState(coralPos);
        if (coral.getValue(AGE_2) == 0) {
            super.useWithoutItem(state, level, pos, player, hit);
            int count = refresh(server, well);
            player.displayClientMessage(Component.translatable("message.pufferfish_please.return_vane", count), true);
            if (count != 3) return InteractionResult.CONSUME;
            level.setBlockAndUpdate(coralPos, coral.setValue(AGE_2, 2));
            BlockState sand = Blocks.SOUL_SAND.defaultBlockState();
            level.setBlockAndUpdate(well, sand);
            BubbleColumnBlock.updateColumn(level, well.above(), sand);
        }
        signal(server, well);
        player.displayClientMessage(Component.translatable("message.pufferfish_please.gill_harvest"), true);
        return InteractionResult.CONSUME;
    }

    /// Plays a short silver and gold trail without spawning persistent fish or extra drops.
    static void signal(ServerLevel level, BlockPos well) {
        level.playSound(null, well, SoundEvents.CONDUIT_ACTIVATE, SoundSource.BLOCKS, 1.2F, 1.1F);
        for (int y = 1; y <= 64; y += 2) {
            BlockPos pos = well.above(y);
            if (!openWater(level, pos)) break;
            level.sendParticles(ParticleTypes.END_ROD, pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5,
                    3, 0.3, 0.35, 0.3, 0.045);
        }
        Vec3 tip = well.offset(CORAL).getCenter();
        level.sendParticles(ParticleTypes.WAX_ON, tip.x, tip.y, tip.z, 26, 0.4, 0.4, 0.4, 0.04);
    }

    /// Bubbles follow the connected channels regardless of tide or nearby redstone.
    @Override
    public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource random) {
        if (!state.getValue(LIT)) return;
        Direction face = state.getValue(FACING);
        Vec3 velocity = Vec3.atLowerCornerOf(face.getNormal()).scale(0.14);
        for (int step = 1; step <= 5; step++) {
            BlockPos next = pos.relative(face, step);
            if (!openWater(level, next)) break;
            Vec3 start = next.getCenter();
            level.addParticle(ParticleTypes.BUBBLE, start.x, start.y, start.z, velocity.x, velocity.y, velocity.z);
        }
    }
}
