// Copyright (c) 2026 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BrushItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

public final class FishProcessingTableBlock extends BaseEntityBlock {
    public static final MapCodec<FishProcessingTableBlock> CODEC = simpleCodec(FishProcessingTableBlock::new);
    public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;
    private static final VoxelShape SHAPE = Block.box(1, 0, 1, 15, 12, 15);

    public FishProcessingTableBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH));
    }

    @Override protected MapCodec<? extends BaseEntityBlock> codec() { return CODEC; }
    @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new FishProcessingTableBlockEntity(pos, state); }
    @Override protected RenderShape getRenderShape(BlockState state) { return RenderShape.MODEL; }
    @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) { return SHAPE; }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) { builder.add(FACING); }
    @Override public BlockState getStateForPlacement(BlockPlaceContext context) { return defaultBlockState().setValue(FACING, context.getHorizontalDirection().getOpposite()); }
    @Override protected BlockState rotate(BlockState state, Rotation rotation) { return state.setValue(FACING, rotation.rotate(state.getValue(FACING))); }
    @Override protected BlockState mirror(BlockState state, Mirror mirror) { return state.rotate(mirror.getRotation(state.getValue(FACING))); }

    /// Inserts a single accepted item or applies the held tool to the occupied stand.
    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
            Player player, InteractionHand hand, BlockHitResult hit) {
        if (player.isSpectator() || !player.mayBuild()) return ItemInteractionResult.FAIL;
        if (stack.isEmpty()) return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        if (!(level.getBlockEntity(pos) instanceof FishProcessingTableBlockEntity table)) return ItemInteractionResult.FAIL;
        if (table.isEmpty()) {
            if (level.isClientSide) {
                if (!table.accepts(stack)) return ItemInteractionResult.FAIL;
            } else {
                if (!table.insert(stack)) return ItemInteractionResult.FAIL;
                stack.consume(1, player);
            }
        } else if (stack.getItem() instanceof BrushItem) {
            if (!level.isClientSide && !table.canBrush(player)) return ItemInteractionResult.FAIL;
            player.startUsingItem(hand);
        } else if (stack.is(PufferfishItems.ANCIENT_PEARL.get()) && PufferfishItems.isPufferfish(table.item())) {
            if (!level.isClientSide) {
                if (level instanceof net.minecraft.server.level.ServerLevel server
                        && org.glavo.mcmod.pufferfish.genetics.PufferfishBreeding.inspectWithAncientPearl(server, pos, table, player)) {
                    stack.consume(1, player);
                } else {
                    return ItemInteractionResult.CONSUME;
                }
            }
        } else if (!level.isClientSide && !table.cut(player, hand)) return ItemInteractionResult.FAIL;
        return ItemInteractionResult.sidedSuccess(level.isClientSide);
    }

    /// Returns the stored item to an empty-handed player without processing it.
    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (player.isSpectator() || !player.mayBuild()
                || !(level.getBlockEntity(pos) instanceof FishProcessingTableBlockEntity table) || table.isEmpty()) return InteractionResult.PASS;
        if (!level.isClientSide) {
            var item = table.removeItem();
            if (!player.getInventory().add(item)) player.drop(item, false);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState replacement, boolean moving) {
        if (!state.is(replacement.getBlock()) && !level.isClientSide
                && level.getBlockEntity(pos) instanceof FishProcessingTableBlockEntity table) Block.popResource(level, pos, table.removeItem());
        super.onRemove(state, level, pos, replacement, moving);
    }

    @Override
    protected boolean hasAnalogOutputSignal(BlockState state) {
        return true;
    }

    /// Emits deflation-scaled comparator power (15, 11, 7, or 3) when holding a redstone pufferfish.
    @Override
    protected int getAnalogOutputSignal(BlockState state, Level level, BlockPos pos) {
        return level.getBlockEntity(pos) instanceof FishProcessingTableBlockEntity table
                ? RedstonePufferfishBehavior.comparatorSignal(table.item()) : 0;
    }
}
