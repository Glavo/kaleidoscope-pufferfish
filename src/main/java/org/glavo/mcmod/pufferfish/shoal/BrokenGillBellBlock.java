// Copyright (c) 2026 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish.shoal;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;

/// A challenge begins only when a player rings the bell in the flooded citadel.
@NotNullByDefault
final class BrokenGillBellBlock extends Block {
    /// Codec for the permanent bell stand.
    private static final MapCodec<BrokenGillBellBlock> BELL_CODEC = simpleCodec(BrokenGillBellBlock::new);

    /// Creates the immovable assembly.
    BrokenGillBellBlock(Properties properties) {
        super(properties);
    }

    /// Supplies the fixture codec.
    @Override
    protected MapCodec<BrokenGillBellBlock> codec() {
        return BELL_CODEC;
    }

    /// Includes the death animation in the lockout so one bell cannot spawn overlapping bosses.
    static @Nullable PelagicLeviathan guardian(ServerLevel level, BlockPos center) {
        var guardians = level.getEntitiesOfClass(PelagicLeviathan.class, new AABB(center).inflate(12));
        return guardians.isEmpty() ? null : guardians.getFirst();
    }

    /// Requires a clear, submerged volume large enough for the fully inflated guardian.
    private static boolean flooded(ServerLevel level, BlockPos spawn) {
        for (var pos : BlockPos.betweenClosed(spawn.offset(-4, 0, -4), spawn.offset(4, 7, 4))) {
            if (!level.isWaterAt(pos) || !level.getBlockState(pos).getCollisionShape(level, pos).isEmpty()) return false;
        }
        return true;
    }

    /// Checks the arena and starts the encounter on the logical server.
    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (!(level instanceof ServerLevel server)) return InteractionResult.SUCCESS;
        var center = SovereignCitadel.center(pos.getX(), pos.getZ());
        if (player.isSpectator() || level.dimension() != PelagicShoal.LEVEL
                || !pos.equals(center.north(18).above())) return InteractionResult.PASS;
        if (level.getDifficulty() == Difficulty.PEACEFUL) return hint(player, "peaceful");
        var spawn = center.above(5);
        if (!server.isPositionEntityTicking(spawn) || !server.areEntitiesLoaded(ChunkPos.asLong(spawn))) {
            return hint(player, "waiting");
        }
        if (guardian(server, center) != null) return hint(player, "active");
        if (!flooded(server, spawn)) return hint(player, "blocked");
        @Nullable var boss = SovereignBlocks.LEVIATHAN.get().create(server);
        if (boss == null) return InteractionResult.FAIL;
        boss.moveTo(spawn.getBottomCenter(), 180, 0);
        if (!server.addFreshEntity(boss)) return InteractionResult.FAIL;
        server.playSound(null, pos, SoundEvents.BELL_RESONATE, SoundSource.BLOCKS, 3, .55F);
        server.sendParticles(ParticleTypes.NAUTILUS, spawn.getX() + .5, spawn.getY() + 3, spawn.getZ() + .5,
                130, 3, 3, 3, .5);
        return hint(player, "awaken");
    }

    /// Gives the challenger immediate feedback.
    private static InteractionResult hint(Player player, String key) {
        player.displayClientMessage(Component.translatable("message.pufferfish_please.leviathan." + key), true);
        return InteractionResult.CONSUME;
    }
}
