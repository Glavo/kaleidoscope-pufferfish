// Copyright (c) 2026 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish.weather;

import java.util.function.Consumer;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import org.glavo.mcmod.pufferfish.PufferfishPlease;
import org.jetbrains.annotations.NotNullByDefault;

/// Synchronizes a dimension's active and fading custom weather overlay from server to client.
@NotNullByDefault
public record WeatherSyncPayload(
        ResourceKey<Level> dimension,
        PufferfishWeatherType activeType,
        PufferfishWeatherType displayType,
        float intensity,
        int remainingTicks
) implements CustomPacketPayload {
    /// Network payload identifier for custom weather synchronization.
    public static final Type<WeatherSyncPayload> TYPE = new Type<>(PufferfishPlease.id("weather_sync"));
    /// Client-side receiver installed during client mod initialization to avoid loading client classes on servers.
    private static Consumer<WeatherSyncPayload> clientHandler = ignored -> {};

    /// Stream codec encoding dimension key, active/display weather types, intensity, and remaining duration.
    public static final StreamCodec<RegistryFriendlyByteBuf, WeatherSyncPayload> CODEC = StreamCodec.composite(
            ResourceKey.streamCodec(Registries.DIMENSION), WeatherSyncPayload::dimension,
            PufferfishWeatherType.STREAM_CODEC, WeatherSyncPayload::activeType,
            PufferfishWeatherType.STREAM_CODEC, WeatherSyncPayload::displayType,
            ByteBufCodecs.FLOAT, WeatherSyncPayload::intensity,
            ByteBufCodecs.VAR_INT, WeatherSyncPayload::remainingTicks,
            WeatherSyncPayload::new);

    @Override
    public Type<WeatherSyncPayload> type() {
        return TYPE;
    }

    /// Installs the client-side payload receiver.
    public static void setClientHandler(Consumer<WeatherSyncPayload> handler) {
        clientHandler = handler;
    }

    /// Registers the clientbound weather synchronization payload handler.
    public static void register(RegisterPayloadHandlersEvent event) {
        event.registrar("1").playToClient(TYPE, CODEC,
                (payload, context) -> context.enqueueWork(() -> clientHandler.accept(payload)));
    }
}
