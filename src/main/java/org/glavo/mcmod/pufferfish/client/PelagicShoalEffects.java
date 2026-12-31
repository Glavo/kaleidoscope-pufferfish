// Copyright (c) 2026 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish.client;

import net.minecraft.client.Camera;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.DimensionSpecialEffects;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.RegisterDimensionSpecialEffectsEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;
import org.glavo.mcmod.pufferfish.shoal.PelagicShoal;
import org.glavo.mcmod.pufferfish.weather.PufferfishWeatherType;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;

/// Dimension special-effects facade coordinating the Pelagic Shoal sky dome, fog controller, and weather rendering.
@NotNullByDefault
public final class PelagicShoalEffects extends DimensionSpecialEffects {
    /// Per-session fog interpolation state for underwater visibility transitions.
    private final ShoalFogController fog = new ShoalFogController();

    /// Immutable atmospheric color triplet for the zenith, mid-sky and horizon bands.
    @NotNullByDefault
    public record SkyPalette(Vec3 zenith, Vec3 mid, Vec3 horizon, float ringAlpha, float auroraAlpha, float starAlpha) {}

    /// Keeps the sky normal while elevating the cloud deck above the suspended sea.
    public PelagicShoalEffects() {
        super(PelagicShoal.CLOUD_HEIGHT, false, SkyType.NORMAL, false, false);
    }

    /// Binds the atmosphere to the dimension type's effects identifier.
    public void register(RegisterDimensionSpecialEffectsEvent event) {
        event.register(PelagicShoal.LEVEL.location(), this);
    }

    /// Releases cached GPU sky resources during client resource reloads.
    public static void resetResources() {
        ShoalSkyRenderer.closeStarBuffer();
    }

    /// Computes the layered atmospheric colors for the current solar angle and weather state.
    public static SkyPalette skyPalette(float timeOfDay, PufferfishWeatherType weather, float intensity) {
        return ShoalSkyRenderer.skyPalette(timeOfDay, weather, intensity);
    }

    /// Renders the Shoal's gradient dome, distant sea-haze band, cached starfield, planetary ring, aurora, and discs.
    @Override
    public boolean renderSky(ClientLevel level, int ticks, float partialTick, Matrix4f modelViewMatrix,
                             Camera camera, Matrix4f projectionMatrix, boolean isFoggy, Runnable setupFog) {
        return ShoalSkyRenderer.renderSky(level, ticks, partialTick, modelViewMatrix, camera, projectionMatrix, isFoggy, setupFog);
    }

    /// Retains the biome's own daylight color while lifting the dark blue horizon after sunset.
    @Override
    public Vec3 getBrightnessDependentFogColor(Vec3 color, float brightness) {
        return ShoalFogController.brightnessDependentFogColor(color, brightness);
    }

    /// Warms the solar arc without changing the built-in sunrise timing or opacity.
    @Override
    public float @Nullable [] getSunriseColor(float timeOfDay, float partialTick) {
        float @Nullable [] color = super.getSunriseColor(timeOfDay, partialTick);
        if (color != null) {
            color[0] = Mth.lerp(color[3], 0.68F, 1);
            color[1] = Mth.lerp(color[3], 0.79F, 0.81F);
            color[2] = Mth.lerp(color[3], 1, 0.54F);
        }
        return color;
    }

    /// Surface air does not use thick distance fog.
    @Override
    public boolean isFoggyAt(int x, int z) {
        return false;
    }

    /// Visibility in blocks for each basin, with a modest bonus for assisted diving.
    public static float visibility(String biome, boolean assisted) {
        return ShoalFogController.visibility(biome, assisted);
    }

    /// Computes underwater visibility including the Starlight Tide clarity bonus.
    public static float visibility(String biome, boolean assisted, PufferfishWeatherType weather, float intensity) {
        return ShoalFogController.visibility(biome, assisted, weather, intensity);
    }

    /// Delegates custom starlight and squall precipitation sheets to the weather renderer.
    @Override
    public boolean renderSnowAndRain(ClientLevel level, int ticks, float partialTick, LightTexture lightTexture,
                                     double camX, double camY, double camZ) {
        return PufferfishWeatherRenderer.renderShoalPrecipitation(level, ticks, partialTick, lightTexture, camX, camY, camZ);
    }

    /// Activates custom precipitation audio and surface particles during Shoal weather.
    @Override
    public boolean tickRain(ClientLevel level, int ticks, Camera camera) {
        return ClientWeatherState.displayType(level.dimension()) != PufferfishWeatherType.NONE;
    }

    /// Resets fog interpolation state and releases cached GPU sky buffers when leaving a world.
    public void loggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        fog.reset();
        ShoalSkyRenderer.closeStarBuffer();
    }

    /// Interpolates across biome borders without overwriting reduced vision from status effects.
    public void renderFog(ViewportEvent.RenderFog event) {
        fog.renderFog(event);
    }
}
