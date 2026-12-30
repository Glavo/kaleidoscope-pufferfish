// Copyright (c) 2026 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish.client;

import net.minecraft.resources.ResourceKey;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import org.glavo.mcmod.pufferfish.weather.PufferfishWeatherData;
import org.glavo.mcmod.pufferfish.weather.PufferfishWeatherType;
import org.glavo.mcmod.pufferfish.weather.WeatherSyncPayload;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;

/// Client-side cache of the active dimension's smoothed custom weather overlay.
@NotNullByDefault
public final class ClientWeatherState {
    /// Dimension key for which the cached weather state applies.
    private static @Nullable ResourceKey<Level> dimension;
    /// Active target weather type from the server.
    private static PufferfishWeatherType activeType = PufferfishWeatherType.NONE;
    /// Visual weather type retained until intensity finishes fading to zero.
    private static PufferfishWeatherType displayType = PufferfishWeatherType.NONE;
    /// Current client-interpolated intensity (0..1).
    private static float intensity;
    /// Target intensity received in the latest server sync packet.
    private static float targetIntensity;
    /// Remaining active duration ticks reported by the server.
    private static int remainingTicks;

    /// Prevents instantiation of the state holder.
    private ClientWeatherState() {}

    /// Applies an authoritative weather snapshot received from the server.
    public static void apply(WeatherSyncPayload payload) {
        if (dimension == null || !dimension.equals(payload.dimension())) {
            dimension = payload.dimension();
            intensity = payload.intensity();
        }
        activeType = payload.activeType();
        displayType = payload.displayType();
        targetIntensity = Mth.clamp(payload.intensity(), 0.0F, 1.0F);
        remainingTicks = Math.max(0, payload.remainingTicks());
        if (activeType != PufferfishWeatherType.NONE && displayType == PufferfishWeatherType.NONE) {
            displayType = activeType;
        }
        if (Math.abs(intensity - targetIntensity) > 0.25F) {
            intensity = targetIntensity;
        }
    }

    /// Advances smooth client-side fade-in/fade-out transitions each tick.
    public static void tick(@Nullable ResourceKey<Level> currentDimension) {
        if (currentDimension == null || (dimension != null && !dimension.equals(currentDimension))) {
            reset();
            dimension = currentDimension;
            return;
        }
        float goal = activeType != PufferfishWeatherType.NONE ? 1.0F : 0.0F;
        if (intensity < goal) {
            intensity = Math.min(goal, intensity + PufferfishWeatherData.INTENSITY_STEP);
        } else if (intensity > goal) {
            intensity = Math.max(goal, intensity - PufferfishWeatherData.INTENSITY_STEP);
        }
        if (activeType == PufferfishWeatherType.NONE && intensity <= 0.0F) {
            displayType = PufferfishWeatherType.NONE;
        }
        if (remainingTicks > 0) remainingTicks--;
    }

    /// Clears cached weather state when leaving a world or switching dimensions.
    public static void reset() {
        dimension = null;
        activeType = PufferfishWeatherType.NONE;
        displayType = PufferfishWeatherType.NONE;
        intensity = 0.0F;
        targetIntensity = 0.0F;
        remainingTicks = 0;
    }

    /// Returns the active target weather type for the given dimension.
    public static PufferfishWeatherType activeType(ResourceKey<Level> dim) {
        return dimension != null && dimension.equals(dim) ? activeType : PufferfishWeatherType.NONE;
    }

    /// Returns the currently displayed (possibly fading) weather type for the given dimension.
    public static PufferfishWeatherType displayType(ResourceKey<Level> dim) {
        return dimension != null && dimension.equals(dim) ? displayType : PufferfishWeatherType.NONE;
    }

    /// Returns the current interpolated intensity (0..1) for the given dimension.
    public static float intensity(ResourceKey<Level> dim) {
        return dimension != null && dimension.equals(dim) ? intensity : 0.0F;
    }
}
