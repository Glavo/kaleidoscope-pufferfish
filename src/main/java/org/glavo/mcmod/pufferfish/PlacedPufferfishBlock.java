// Copyright (c) 2026 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish;

import com.mojang.serialization.MapCodec;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.SimpleWaterloggedBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Unmodifiable;

public class PlacedPufferfishBlock extends BaseEntityBlock implements SimpleWaterloggedBlock {
    public static final MapCodec<PlacedPufferfishBlock> CODEC = simpleCodec(PlacedPufferfishBlock::new);
    public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;
    public static final BooleanProperty LIT = BlockStateProperties.LIT;
    public static final BooleanProperty WATERLOGGED = BlockStateProperties.WATERLOGGED;

    public PlacedPufferfishBlock(Properties properties) {
        super(properties.dynamicShape());
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(WATERLOGGED, false).setValue(LIT, false));
    }

    @Override
    public boolean isRandomlyTicking(BlockState state) { return true; }

    @Override
    protected void randomTick(BlockState state, net.minecraft.server.level.ServerLevel level, BlockPos pos, net.minecraft.util.RandomSource random) {
        CopperPufferfish.randomTick(level, pos, random);
    }

    @Override
    protected MapCodec<? extends PlacedPufferfishBlock> codec() { return CODEC; }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        var entity = new PlacedPufferfishBlockEntity(pos, state);
        var fish = PufferfishLamps.fish(this);
        if (!fish.isEmpty()) entity.setFish(fish);
        return entity;
    }

    /// Void lamps shed sparse reverse portal motes above the lit shell.
    @Override
    public void animateTick(BlockState state, Level level, BlockPos pos, net.minecraft.util.RandomSource random) {
        if (this == PufferfishLamps.VARIANTS.get("void_pufferfish_lamp").block().get()) {
            level.addParticle(net.minecraft.core.particles.ParticleTypes.REVERSE_PORTAL, pos.getX() + random.nextDouble(),
                    pos.getY() + 0.8, pos.getZ() + random.nextDouble(), 0, 0.025, 0);
        }
    }

    /// Empty-hand interaction blinks a void display. Sneaking recovers its exact stack.
    @Override
    protected net.minecraft.world.InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
            net.minecraft.world.entity.player.Player player, net.minecraft.world.phys.BlockHitResult hit) {
        if (!state.is(PufferfishBlocks.PLACED_FISH.get()) || !player.getMainHandItem().isEmpty()
                || !(level.getBlockEntity(pos) instanceof PlacedPufferfishBlockEntity display)
                || !display.fish().is(PufferfishItems.VOID.get())) {
            return super.useWithoutItem(state, level, pos, player, hit);
        }
        if (!player.mayBuild() || !level.mayInteract(player, pos)) return net.minecraft.world.InteractionResult.FAIL;
        if (level instanceof net.minecraft.server.level.ServerLevel server) {
            var stack = display.fish();
            if (player.isShiftKeyDown()) {
                if (level.removeBlock(pos, false)) player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, stack);
            } else if (!VoidPufferfishBehavior.exhausted(stack)) {
                VoidPufferfishBehavior.blinkDisplay(server, player, pos, state, stack);
            }
        }
        return net.minecraft.world.InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    protected RenderShape getRenderShape(BlockState state) { return RenderShape.ENTITYBLOCK_ANIMATED; }

    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        return level.isClientSide ? null : createTickerHelper(type, PufferfishBlocks.PLACED_FISH_ENTITY.get(), PlacedPufferfishBlockEntity::serverTick);
    }

    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, net.minecraft.world.entity.LivingEntity placer, ItemStack stack) {
        super.setPlacedBy(level, pos, state, placer, stack);
        var cultivation = stack.get(PufferfishPlease.CULTIVATION.get());
        var genes = stack.get(PufferfishPlease.GENES.get());
        if ((cultivation != null || genes != null) && PufferfishLamps.isLamp(this) && level.getBlockEntity(pos) instanceof PlacedPufferfishBlockEntity entity) {
            var fish = entity.fish();
            if (cultivation != null) fish.set(PufferfishPlease.CULTIVATION.get(), cultivation);
            if (genes != null) fish.set(PufferfishPlease.GENES.get(), genes);
            entity.setFish(fish);
        }
    }

    /// Uses sturdy obsidian resistance or thick-skinned hide resistance when explosions trace this block.
    @Override
    public float getExplosionResistance(BlockState state, BlockGetter level, BlockPos pos, net.minecraft.world.level.Explosion explosion) {
        if (level.getBlockEntity(pos) instanceof PlacedPufferfishBlockEntity fish) {
            float res = super.getExplosionResistance(state, level, pos, explosion);
            if (fish.hasObsidianShell()) {
                res = Math.max(res, net.minecraft.world.level.block.Blocks.OBSIDIAN.getExplosionResistance());
            }
            int thick = org.glavo.mcmod.pufferfish.genetics.PufferfishGenes.traitGrade(
                    fish.fish(), org.glavo.mcmod.pufferfish.genetics.PufferfishTrait.THICK_SKINNED);
            if (thick >= 2) res = Math.max(res, 36.0F);
            else if (thick == 1) res = Math.max(res, 18.0F);
            return res;
        }
        return super.getExplosionResistance(state, level, pos, explosion);
    }

    /// Declares dynamic per-block-entity light emission for radiant, luminous and redstone placed fish.
    @Override
    public boolean hasDynamicLightEmission(BlockState state) {
        return !PufferfishLamps.isLamp(this);
    }

    /// Dynamically emits light for radiant, luminous and active redstone placed fish or lamps.
    @Override
    public int getLightEmission(BlockState state, BlockGetter level, BlockPos pos) {
        int fallback = super.getLightEmission(state, level, pos);
        if (PufferfishLamps.isLamp(this)) {
            return fallback;
        }
        if (level.getBlockEntity(pos) instanceof PlacedPufferfishBlockEntity entity) {
            return entity.lightEmission();
        }
        return fallback;
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        var facing = state.getValue(FACING);
        return level.getBlockEntity(pos) instanceof PlacedPufferfishBlockEntity entity
                ? entity.shape(facing) : PufferfishSize.placedShape(ItemStack.EMPTY, facing);
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) { builder.add(FACING, WATERLOGGED, LIT); }

    /// Left-clicking a placed amethyst pufferfish or lamp triggers a sonic chain resonance.
    @Override
    protected void attack(BlockState state, Level level, BlockPos pos, net.minecraft.world.entity.player.Player player) {
        if (level instanceof net.minecraft.server.level.ServerLevel server && AmethystResonance.isAmethystNode(server, pos)) {
            AmethystResonance.trigger(server, pos, player);
        }
        super.attack(state, level, pos, player);
    }

    /// Only placed pufferfish displays and redstone pufferfish lamps act as redstone signal sources.
    @Override
    protected boolean isSignalSource(BlockState state) {
        return state.is(PufferfishBlocks.PLACED_FISH.get())
                || PufferfishLamps.isLamp(this) && PufferfishLamps.fish(this).is(PufferfishItems.REDSTONE.get());
    }

    /// Outputs weak power 15 for redstone lamps, or proximity-scaled power for placed redstone fish.
    @Override
    protected int getSignal(BlockState state, BlockGetter level, BlockPos pos, Direction direction) {
        if (PufferfishLamps.isLamp(this) && PufferfishLamps.fish(this).is(PufferfishItems.REDSTONE.get())) {
            return 15;
        }
        return level.getBlockEntity(pos) instanceof PlacedPufferfishBlockEntity entity ? entity.redstonePower() : 0;
    }

    /// Placed redstone fish strongly power attached blocks; lamps remain weak sources.
    @Override
    protected int getDirectSignal(BlockState state, BlockGetter level, BlockPos pos, Direction direction) {
        if (PufferfishLamps.isLamp(this)) return 0;
        return level.getBlockEntity(pos) instanceof PlacedPufferfishBlockEntity entity ? entity.redstonePower() : 0;
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return defaultBlockState().setValue(FACING, context.getHorizontalDirection().getOpposite())
                .setValue(WATERLOGGED, context.getLevel().getFluidState(context.getClickedPos()).getType() == Fluids.WATER);
    }

    @Override
    protected BlockState updateShape(BlockState state, Direction direction, BlockState neighbor, LevelAccessor level, BlockPos pos, BlockPos neighborPos) {
        if (state.getValue(WATERLOGGED)) level.scheduleTick(pos, Fluids.WATER, Fluids.WATER.getTickDelay(level));
        return super.updateShape(state, direction, neighbor, level, pos, neighborPos);
    }

    @Override
    protected FluidState getFluidState(BlockState state) {
        return state.getValue(WATERLOGGED) ? Fluids.WATER.getSource(false) : super.getFluidState(state);
    }

    @Override
    protected BlockState rotate(BlockState state, Rotation rotation) { return state.setValue(FACING, rotation.rotate(state.getValue(FACING))); }

    @Override
    protected BlockState mirror(BlockState state, Mirror mirror) { return state.rotate(mirror.getRotation(state.getValue(FACING))); }

    /// Drops a lamp with its cultivation or a detached copy of the placed fish.
    @Override
    protected @Unmodifiable List<ItemStack> getDrops(BlockState state, LootParams.Builder params) {
        if (PufferfishLamps.isLamp(this)) return List.of(lampStack(params.getOptionalParameter(LootContextParams.BLOCK_ENTITY)));
        var stack = params.getOptionalParameter(LootContextParams.BLOCK_ENTITY) instanceof PlacedPufferfishBlockEntity fish
                ? fish.fish() : ItemStack.EMPTY;
        return stack.isEmpty() ? List.of() : List.of(stack);
    }

    @Override
    public ItemStack getCloneItemStack(LevelReader level, BlockPos pos, BlockState state) {
        if (PufferfishLamps.isLamp(this)) return lampStack(level.getBlockEntity(pos));
        return level.getBlockEntity(pos) instanceof PlacedPufferfishBlockEntity fish ? fish.fish() : ItemStack.EMPTY;
    }

    private ItemStack lampStack(BlockEntity entity) {
        var stack = new ItemStack(this);
        if (entity instanceof PlacedPufferfishBlockEntity fish) {
            var cultivation = fish.fish().get(PufferfishPlease.CULTIVATION.get());
            if (cultivation != null) stack.set(PufferfishPlease.CULTIVATION.get(), cultivation);
            var genes = fish.fish().get(PufferfishPlease.GENES.get());
            if (genes != null) stack.set(PufferfishPlease.GENES.get(), genes);
        }
        return stack;
    }
}
