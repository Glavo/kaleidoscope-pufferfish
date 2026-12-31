// Copyright (c) 2026 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish.duel;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;

/// Transient per-entity duel membership synchronized to clients for corner status and knockout stun visuals.
@NotNullByDefault
public record PufferfishDuelState(
        @Nullable UUID matchId,
        int corner,
        @Nullable UUID opponentId,
        int mode,
        boolean lethal,
        int countdownTicks,
        int stunTicks,
        long nextRewardGameTime
) {
    /// Corner constant representing no active duel side.
    public static final int CORNER_NONE = 0;
    /// Corner constant representing the red duel corner.
    public static final int CORNER_RED = 1;
    /// Corner constant representing the blue duel corner.
    public static final int CORNER_BLUE = 2;

    /// Idle non-dueling state.
    public static final PufferfishDuelState DEFAULT =
            new PufferfishDuelState(null, CORNER_NONE, null, 0, false, 0, 0, 0L);

    /// Persistent codec keeping reward cooldown safe across ticks while match IDs are cleaned up on reload.
    public static final Codec<PufferfishDuelState> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            UUIDUtil.CODEC.optionalFieldOf("match_id").forGetter(state -> Optional.ofNullable(state.matchId)),
            Codec.INT.optionalFieldOf("corner", 0).forGetter(PufferfishDuelState::corner),
            UUIDUtil.CODEC.optionalFieldOf("opponent_id").forGetter(state -> Optional.ofNullable(state.opponentId)),
            Codec.INT.optionalFieldOf("mode", 0).forGetter(PufferfishDuelState::mode),
            Codec.BOOL.optionalFieldOf("lethal", false).forGetter(PufferfishDuelState::lethal),
            Codec.INT.optionalFieldOf("countdown_ticks", 0).forGetter(PufferfishDuelState::countdownTicks),
            Codec.INT.optionalFieldOf("stun_ticks", 0).forGetter(PufferfishDuelState::stunTicks),
            Codec.LONG.optionalFieldOf("next_reward_time", 0L).forGetter(PufferfishDuelState::nextRewardGameTime)
    ).apply(instance, (matchId, corner, opponentId, mode, lethal, countdown, stun, nextReward) ->
            new PufferfishDuelState(matchId.orElse(null), corner, opponentId.orElse(null),
                    mode, lethal, countdown, stun, nextReward)));

    /// Network stream codec synchronizing duel corner, timers and stun visuals to clients.
    public static final StreamCodec<ByteBuf, PufferfishDuelState> STREAM_CODEC = StreamCodec.of(
            (buffer, state) -> {
                ByteBufCodecs.optional(UUIDUtil.STREAM_CODEC).encode(buffer, Optional.ofNullable(state.matchId));
                ByteBufCodecs.VAR_INT.encode(buffer, state.corner);
                ByteBufCodecs.optional(UUIDUtil.STREAM_CODEC).encode(buffer, Optional.ofNullable(state.opponentId));
                ByteBufCodecs.VAR_INT.encode(buffer, state.mode);
                ByteBufCodecs.BOOL.encode(buffer, state.lethal);
                ByteBufCodecs.VAR_INT.encode(buffer, state.countdownTicks);
                ByteBufCodecs.VAR_INT.encode(buffer, state.stunTicks);
                ByteBufCodecs.VAR_LONG.encode(buffer, state.nextRewardGameTime);
            },
            buffer -> new PufferfishDuelState(
                    ByteBufCodecs.optional(UUIDUtil.STREAM_CODEC).decode(buffer).orElse(null),
                    ByteBufCodecs.VAR_INT.decode(buffer),
                    ByteBufCodecs.optional(UUIDUtil.STREAM_CODEC).decode(buffer).orElse(null),
                    ByteBufCodecs.VAR_INT.decode(buffer),
                    ByteBufCodecs.BOOL.decode(buffer),
                    ByteBufCodecs.VAR_INT.decode(buffer),
                    ByteBufCodecs.VAR_INT.decode(buffer),
                    ByteBufCodecs.VAR_LONG.decode(buffer)
            )
    );

    /// Sanitizes corner, mode and timer fields.
    public PufferfishDuelState {
        corner = Math.max(0, Math.min(2, corner));
        mode = mode == PufferfishDuelMode.SUMO.ordinal() ? mode : 0;
        countdownTicks = Math.max(0, countdownTicks);
        stunTicks = Math.max(0, stunTicks);
        nextRewardGameTime = Math.max(0L, nextRewardGameTime);
    }

    /// Returns whether all membership and timer fields are empty.
    public boolean isEmpty() {
        return matchId == null && corner == CORNER_NONE && opponentId == null
                && stunTicks == 0 && nextRewardGameTime == 0L;
    }

    /// Returns whether this pufferfish currently belongs to an active duel match.
    public boolean isDueling() {
        return matchId != null && opponentId != null;
    }

    /// Returns whether the countdown has ended and combat is live.
    public boolean isFighting() {
        return isDueling() && countdownTicks == 0;
    }

    /// Returns whether the defeated fish is still in its post-match dizzy recovery window.
    public boolean isStunned() {
        return stunTicks > 0;
    }

    /// Returns the duel mode constant represented by this state.
    public PufferfishDuelMode duelMode() {
        return PufferfishDuelMode.byOrdinal(mode);
    }
}
