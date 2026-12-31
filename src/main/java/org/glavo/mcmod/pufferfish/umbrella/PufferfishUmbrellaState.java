// Copyright (c) 2026 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish.umbrella;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.item.ItemStack;
import org.glavo.mcmod.pufferfish.PufferfishPlease;
import org.jetbrains.annotations.NotNullByDefault;

/// Persistent lock and copper charge. Temporary use belongs to the holder.
@NotNullByDefault
public record PufferfishUmbrellaState(boolean lockedOpen, int lightningChargeTicks) {
    /// Unlocked and discharged stacks omit the component.
    public static final PufferfishUmbrellaState CLOSED = new PufferfishUmbrellaState(false, 0);
    /// Maximum lifetime in ticks.
    public static final int CHARGE = 200;
    /// Bounded save format.
    public static final Codec<PufferfishUmbrellaState> CODEC = RecordCodecBuilder.create(builder -> builder.group(
            Codec.BOOL.fieldOf("locked_open").forGetter(PufferfishUmbrellaState::lockedOpen),
            Codec.intRange(0, CHARGE).fieldOf("lightning_charge_ticks").forGetter(PufferfishUmbrellaState::lightningChargeTicks)
    ).apply(builder, PufferfishUmbrellaState::new));
    /// Inventory synchronization.
    public static final StreamCodec<ByteBuf, PufferfishUmbrellaState> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.BOOL, PufferfishUmbrellaState::lockedOpen,
            ByteBufCodecs.VAR_INT, PufferfishUmbrellaState::lightningChargeTicks, PufferfishUmbrellaState::new);

    /// Rejects invalid network and programmatic durations.
    public PufferfishUmbrellaState {
        if (lightningChargeTicks < 0 || lightningChargeTicks > CHARGE) throw new IllegalArgumentException("Invalid charge");
    }

    /// Reads the saved state.
    public static PufferfishUmbrellaState of(ItemStack stack) {
        return stack.getOrDefault(PufferfishPlease.UMBRELLA_STATE.get(), CLOSED);
    }

    /// Writes only non-default state.
    public void store(ItemStack stack) {
        if (equals(CLOSED)) stack.remove(PufferfishPlease.UMBRELLA_STATE.get());
        else stack.set(PufferfishPlease.UMBRELLA_STATE.get(), this);
    }
}
