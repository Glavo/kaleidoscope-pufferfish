// Copyright (c) 2026 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish.shoal;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import org.jetbrains.annotations.NotNullByDefault;

import static net.minecraft.world.level.block.state.properties.BlockStateProperties.FACING;

/// A reversible water jet that leaves the fluid and non-player entities untouched.
@NotNullByDefault
class GillBrickBlock extends Block {
    /// Maximum reach across an uninterrupted water channel.
    private static final int RANGE = 8;
    /// Codec for portable bricks.
    private static final MapCodec<GillBrickBlock> BRICK_CODEC = simpleCodec(GillBrickBlock::new);

    /// Creates a jet pointing north by default.
    GillBrickBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(FACING, Direction.NORTH));
    }

    /// Serializes the portable block independently of the fixed hall variant.
    @Override
    protected MapCodec<? extends GillBrickBlock> codec() {
        return BRICK_CODEC;
    }

    /// Stores the outlet direction on the block.
    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING);
    }

    /// Faces the outlet back toward the player, including vertical placements.
    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return defaultBlockState().setValue(FACING, context.getNearestLookingDirection().getOpposite());
    }

    /// Rotates the outlet with a structure.
    @Override
    protected BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }

    /// Reflects the outlet with a structure.
    @Override
    protected BlockState mirror(BlockState state, Mirror mirror) {
        return state.setValue(FACING, mirror.mirror(state.getValue(FACING)));
    }

    /// Cycles through the four compass points, then up and down.
    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (!level.isClientSide) {
            Direction next = switch (state.getValue(FACING)) {
                case WEST -> Direction.UP;
                case UP -> Direction.DOWN;
                case DOWN -> Direction.NORTH;
                default -> state.getValue(FACING).getClockWise();
            };
            level.setBlockAndUpdate(pos, state.setValue(FACING, next));
            level.playSound(null, pos, SoundEvents.COPPER_BULB_TURN_ON, SoundSource.BLOCKS, 0.7F, 1.2F);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    /// Emits bubbles at the nozzle or draws them in while powered.
    @Override
    public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource random) {
        Direction face = state.getValue(FACING);
        if (!openWater(level, pos.relative(face))) return;
        Vec3 axis = Vec3.atLowerCornerOf(face.getNormal());
        boolean pull = level.hasNeighborSignal(pos);
        Vec3 start = pos.getCenter().add(axis.scale(pull ? 1.35 : 0.6));
        Vec3 velocity = axis.scale(pull ? -0.14 : 0.14);
        level.addParticle(ParticleTypes.BUBBLE, start.x, start.y, start.z, velocity.x, velocity.y, velocity.z);
    }

    /// Excludes unloaded chunks and waterlogged obstacles from a jet.
    static boolean openWater(Level level, BlockPos pos) {
        if (!level.isLoaded(pos)) return false;
        BlockState state = level.getBlockState(pos);
        return state.getFluidState().is(FluidTags.WATER) && state.getCollisionShape(level, pos).isEmpty();
    }

    /// Sums all incident currents at a swimmer before applying one speed cap.
    static Vec3 current(Level level, BlockPos pos) {
        if (!openWater(level, pos)) return Vec3.ZERO;
        Vec3 flow = Vec3.ZERO;
        var cursor = new BlockPos.MutableBlockPos();
        for (Direction ray : Direction.values()) {
            cursor.set(pos);
            for (int distance = 1; distance <= RANGE; distance++) {
                cursor.move(ray);
                if (openWater(level, cursor)) continue;
                if (!level.isLoaded(cursor)) break;
                BlockState state = level.getBlockState(cursor);
                if (state.is(TidalBlocks.TIDAL_GILL_BRICKS) && state.getValue(FACING) == ray.getOpposite()) {
                    boolean pull = level.hasNeighborSignal(cursor);
                    Direction motion = pull ? ray : ray.getOpposite();
                    boolean end = pull ? distance == 1 : distance == RANGE || !openWater(level, pos.relative(motion));
                    flow = flow.add(Vec3.atLowerCornerOf(motion.getNormal()).scale(end ? 0.2 : 1.0));
                }
                break;
            }
        }
        return flow.lengthSqr() > 1 ? flow.normalize() : flow;
    }

    /// Only players in water receive a push. Sneaking always lets a swimmer leave the stream.
    static void swim(PlayerTickEvent.Post event) {
        Player player = event.getEntity();
        if (player.level().isClientSide || !player.isInWater() || player.isPassenger() || player.isSpectator()
                || player.isShiftKeyDown() || player.getAbilities().flying) return;
        Vec3 current = current(player.level(), player.blockPosition());
        if (current == Vec3.ZERO) return;
        double strength = current.length();
        if (strength == 0) return;
        Vec3 axis = current.scale(1.0 / strength);
        double speed = player.getDeltaMovement().dot(axis);
        double acceleration = Math.clamp(0.32 * strength - speed, -0.08, 0.065);
        player.push(axis.scale(acceleration));
        player.hurtMarked = true;
    }
}
