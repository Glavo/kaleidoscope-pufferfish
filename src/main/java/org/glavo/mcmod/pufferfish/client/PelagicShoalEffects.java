// Copyright (c) 2026 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish.client;

import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.DimensionSpecialEffects;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.material.FogType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RegisterDimensionSpecialEffectsEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;
import org.glavo.mcmod.pufferfish.PufferfishEffects;
import org.glavo.mcmod.pufferfish.shoal.PelagicShoal;
import org.glavo.mcmod.pufferfish.weather.PufferfishWeatherType;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;

/// The Shoal's high clouds, twilight horizon and graded underwater visibility.
@NotNullByDefault
public final class PelagicShoalEffects extends DimensionSpecialEffects {
    /// Dim blue light at the nighttime horizon.
    private static final Vec3 NIGHT = new Vec3(0.045, 0.095, 0.22);
    /// Violet scattering near the moment the sun crosses the horizon.
    private static final Vec3 TWILIGHT = new Vec3(0.69, 0.56, 0.82);
    /// Fractional game tick shared by the sky and terrain passes.
    private double lastSample = Double.NEGATIVE_INFINITY;
    /// Current interpolated viewing distance before applying the client's chunk limit.
    private float distance;

    /// Keeps the normal sun, moon and stars with the clouds above the upper sea.
    public PelagicShoalEffects() {
        super(224, false, SkyType.NORMAL, false, false);
    }

    /// Binds the atmosphere to the dimension type's effects identifier.
    public void register(RegisterDimensionSpecialEffectsEvent event) {
        event.register(PelagicShoal.LEVEL.location(), this);
    }

    /// Retains the biome's own daylight color while lifting the dark blue horizon after sunset.
    @Override
    public Vec3 getBrightnessDependentFogColor(Vec3 color, float brightness) {
        double dusk = 4 * brightness * (1 - brightness);
        return NIGHT.lerp(color, brightness).lerp(TWILIGHT, 0.37 * dusk * dusk);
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
        int base = switch (biome) {
            case "luminous_shoals" -> 136;
            case "mirror_sea" -> 144;
            case "starlight_pelagia" -> 128;
            case "emerald_kelp_forest" -> 84;
            case "obsidian_vents" -> 76;
            case "ossuary" -> 88;
            case "crushing_abyss" -> 60;
            case "silent_trench" -> 52;
            default -> 96;
        };
        return assisted ? base * 1.2F : base;
    }

    /// Computes underwater visibility including the Starlight Tide clarity bonus.
    public static float visibility(String biome, boolean assisted, PufferfishWeatherType weather, float intensity) {
        float base = visibility(biome, assisted);
        return weather == PufferfishWeatherType.STARLIGHT_TIDE
                ? base * (1.0F + 0.25F * Mth.clamp(intensity, 0.0F, 1.0F))
                : base;
    }

    @Override
    public boolean renderSnowAndRain(ClientLevel level, int ticks, float partialTick, LightTexture lightTexture,
                                     double camX, double camY, double camZ) {
        return PufferfishWeatherRenderer.renderShoalPrecipitation(level, ticks, partialTick, lightTexture, camX, camY, camZ);
    }

    @Override
    public boolean tickRain(ClientLevel level, int ticks, Camera camera) {
        return ClientWeatherState.displayType(level.dimension()) != PufferfishWeatherType.NONE;
    }

    /// Interpolates across biome borders without overwriting reduced vision from status effects.
    public void renderFog(ViewportEvent.RenderFog event) {
        if (event.isCanceled() || event.getType() != FogType.WATER) {
            lastSample = Double.NEGATIVE_INFINITY;
            return;
        }
        var camera = event.getCamera();
        @Nullable var player = Minecraft.getInstance().player;
        if (player == null || player.level().dimension() != PelagicShoal.LEVEL
                || camera.getEntity().level() != player.level() || obscured(player)
                || camera.getEntity() instanceof LivingEntity viewer && obscured(viewer)) {
            lastSample = Double.NEGATIVE_INFINITY;
            return;
        }
        var biome = player.level().getBiome(camera.getBlockPosition());
        var name = biome.unwrapKey().map(key -> key.location().getPath()).orElse("");
        boolean assisted = player.hasEffect(MobEffects.WATER_BREATHING) || player.hasEffect(MobEffects.CONDUIT_POWER)
                || player.hasEffect(PufferfishEffects.PUFFERFISH_POWER);
        float target = visibility(name, assisted,
                ClientWeatherState.displayType(PelagicShoal.LEVEL),
                ClientWeatherState.intensity(PelagicShoal.LEVEL));
        double now = player.level().getGameTime() + event.getPartialTick();
        double elapsed = now - lastSample;
        lastSample = now;
        // Both passes in one frame see the same distance, even on high refresh rate displays.
        distance = elapsed < 0 || elapsed > 20 ? target
                : Mth.lerp((float) (1 - Math.exp(-elapsed / 6)), distance, target);
        float far = Math.min(distance, event.getRenderer().getRenderDistance());
        if (far <= 0) return;
        event.setNearPlaneDistance(far * 0.14F);
        event.setFarPlaneDistance(far);
        event.setCanceled(true);
    }

    /// Vanilla applies either of these effects ahead of its usual water fog.
    private static boolean obscured(LivingEntity entity) {
        return entity.hasEffect(MobEffects.BLINDNESS) || entity.hasEffect(MobEffects.DARKNESS);
    }
}
