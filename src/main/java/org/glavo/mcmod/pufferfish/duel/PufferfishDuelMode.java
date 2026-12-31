// Copyright (c) 2026 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish.duel;

import com.mojang.serialization.Codec;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.util.StringRepresentable;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;

/// Supported match rulesets for pufferfish duels.
@NotNullByDefault
public enum PufferfishDuelMode implements StringRepresentable {
    /// Full combat bout matching material abilities, cultivation ranks and gene builds.
    COMBAT("combat"),
    /// Knockback ring-out match inside a golden bubble boundary with greatly reduced health loss.
    SUMO("sumo");

    /// Persistent codec keyed by serialized name.
    public static final Codec<PufferfishDuelMode> CODEC = StringRepresentable.fromEnum(PufferfishDuelMode::values);
    /// Compact network codec encoding the mode ordinal.
    public static final StreamCodec<ByteBuf, PufferfishDuelMode> STREAM_CODEC =
            ByteBufCodecs.idMapper(PufferfishDuelMode::byOrdinal, Enum::ordinal);

    /// Lowercase serialized identifier.
    private final String id;

    /// Creates a duel mode entry.
    PufferfishDuelMode(String id) {
        this.id = id;
    }

    @Override
    public String getSerializedName() {
        return id;
    }

    /// Returns the localized display name of this duel mode.
    public Component displayName() {
        return Component.translatable("duel.pufferfish_please.mode." + id);
    }

    /// Returns the mode corresponding to a clamped ordinal index.
    public static PufferfishDuelMode byOrdinal(int ordinal) {
        return ordinal == SUMO.ordinal() ? SUMO : COMBAT;
    }

    /// Looks up a duel mode by serialized name, returning null when unknown.
    @Nullable
    public static PufferfishDuelMode byName(String name) {
        for (var value : values()) {
            if (value.id.equalsIgnoreCase(name)) return value;
        }
        return null;
    }
}
