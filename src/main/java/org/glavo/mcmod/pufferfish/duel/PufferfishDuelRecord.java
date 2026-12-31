// Copyright (c) 2026 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish.duel;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.item.ItemStack;
import org.glavo.mcmod.pufferfish.PufferfishPlease;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;

/// Immutable duel history stored sparsely on pufferfish stacks only after their first completed match.
@NotNullByDefault
public record PufferfishDuelRecord(int wins, int losses, int streak, int bestStreak) {
    /// Empty record; never attached to ItemStacks so unplayed pufferfish preserve vanilla 64 stacking.
    public static final PufferfishDuelRecord EMPTY = new PufferfishDuelRecord(0, 0, 0, 0);

    /// Persistent NBT codec for duel statistics.
    public static final Codec<PufferfishDuelRecord> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Codec.INT.optionalFieldOf("wins", 0).forGetter(PufferfishDuelRecord::wins),
            Codec.INT.optionalFieldOf("losses", 0).forGetter(PufferfishDuelRecord::losses),
            Codec.INT.optionalFieldOf("streak", 0).forGetter(PufferfishDuelRecord::streak),
            Codec.INT.optionalFieldOf("best_streak", 0).forGetter(PufferfishDuelRecord::bestStreak)
    ).apply(instance, PufferfishDuelRecord::new));

    /// Network codec synchronizing duel records to clients.
    public static final StreamCodec<ByteBuf, PufferfishDuelRecord> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, PufferfishDuelRecord::wins,
            ByteBufCodecs.VAR_INT, PufferfishDuelRecord::losses,
            ByteBufCodecs.VAR_INT, PufferfishDuelRecord::streak,
            ByteBufCodecs.VAR_INT, PufferfishDuelRecord::bestStreak,
            PufferfishDuelRecord::new
    );

    /// Clamps counters to non-negative values and maintains bestStreak invariants.
    public PufferfishDuelRecord {
        wins = Math.max(0, wins);
        losses = Math.max(0, losses);
        streak = Math.max(0, streak);
        bestStreak = Math.max(streak, bestStreak);
    }

    /// Returns whether this pufferfish has not yet completed any duels.
    public boolean isEmpty() {
        return wins == 0 && losses == 0;
    }

    /// Returns a new record with one victory added and streak incremented.
    public PufferfishDuelRecord recordWin() {
        int nextStreak = streak + 1;
        return new PufferfishDuelRecord(wins + 1, losses, nextStreak, Math.max(bestStreak, nextStreak));
    }

    /// Returns a new record with one defeat added and current streak reset.
    public PufferfishDuelRecord recordLoss() {
        return new PufferfishDuelRecord(wins, losses + 1, 0, bestStreak);
    }

    /// Reads the stored duel record on a stack, returning EMPTY when absent.
    public static PufferfishDuelRecord of(ItemStack stack) {
        @Nullable var record = stack.get(PufferfishPlease.DUEL_RECORD.get());
        return record == null ? EMPTY : record;
    }

    /// Attaches a non-empty duel record to a stack, or removes the component when empty.
    public static void set(ItemStack stack, PufferfishDuelRecord record) {
        if (record.isEmpty()) {
            stack.remove(PufferfishPlease.DUEL_RECORD.get());
        } else {
            stack.set(PufferfishPlease.DUEL_RECORD.get(), record);
        }
    }

    /// Formats a localized summary line for tooltips and Jade overlays.
    public Component displayText() {
        return streak > 0
                ? Component.translatable("tooltip.pufferfish_please.duel_record_streak", wins, losses, streak)
                        .withStyle(streak >= 3 ? ChatFormatting.GOLD : ChatFormatting.GRAY)
                : Component.translatable("tooltip.pufferfish_please.duel_record", wins, losses)
                        .withStyle(ChatFormatting.GRAY);
    }
}
