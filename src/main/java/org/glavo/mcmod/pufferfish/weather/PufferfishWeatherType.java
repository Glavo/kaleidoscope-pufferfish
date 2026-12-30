// Copyright (c) 2026 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish.weather;

import com.mojang.serialization.Codec;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceKey;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.level.Level;
import org.glavo.mcmod.pufferfish.shoal.PelagicShoal;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;

/// Defines the four custom weather overlays and the inactive none state.
@NotNullByDefault
public enum PufferfishWeatherType implements StringRepresentable {
    /// No custom weather overlay is active.
    NONE("none", null),
    /// Overworld rainstorm that drops live and volatile pufferfish from the sky.
    PUFFERFISH_RAIN("pufferfish_rain", Level.OVERWORLD),
    /// Overworld salt-water fog granting fishing, spawn, oxidation, and tire-wear bonuses.
    BRINE_MIST("brine_mist", Level.OVERWORLD),
    /// Pelagic Shoal starlight rain boosting cultivation, awakening, coral opening, and radiant craft.
    STARLIGHT_TIDE("starlight_tide", PelagicShoal.LEVEL),
    /// Pelagic Shoal storm supercharging currents, allowing Channeling, and boosting deep-sea spawns.
    ABYSSAL_SQUALL("abyssal_squall", PelagicShoal.LEVEL);

    /// Codec serializing weather types by lowercase identifier.
    public static final Codec<PufferfishWeatherType> CODEC = StringRepresentable.fromEnum(PufferfishWeatherType::values);
    /// Stream codec transferring weather types over the network.
    public static final StreamCodec<ByteBuf, PufferfishWeatherType> STREAM_CODEC =
            ByteBufCodecs.idMapper(id -> values()[Math.clamp(id, 0, values().length - 1)], Enum::ordinal);

    /// Serialized lowercase identifier used in commands, saves, and translation keys.
    private final String serializedName;
    /// Dimension where this weather may trigger naturally, or null for NONE.
    private final @Nullable ResourceKey<Level> naturalDimension;

    /// Creates a weather type bound to an optional natural dimension.
    PufferfishWeatherType(String serializedName, @Nullable ResourceKey<Level> naturalDimension) {
        this.serializedName = serializedName;
        this.naturalDimension = naturalDimension;
    }

    @Override
    public String getSerializedName() {
        return serializedName;
    }

    /// Returns the dimension where this weather occurs naturally, or null for NONE.
    public @Nullable ResourceKey<Level> naturalDimension() {
        return naturalDimension;
    }

    /// Returns whether this weather naturally belongs to the supplied dimension.
    public boolean supportsDimension(ResourceKey<Level> dimension) {
        return naturalDimension == null || naturalDimension.equals(dimension);
    }

    /// Returns the localized display name for commands and UI feedback.
    public Component displayName() {
        return Component.translatable("weather.pufferfish_please." + serializedName);
    }

    /// Parses a weather type by serialized name, returning null if unrecognized.
    public static @Nullable PufferfishWeatherType byName(String name) {
        for (var type : values()) {
            if (type.serializedName.equals(name)) return type;
        }
        return null;
    }
}
