// Copyright (c) 2026 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish.client;

import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.material.FogType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.ViewportEvent;
import org.glavo.mcmod.pufferfish.PufferfishEffects;
import org.glavo.mcmod.pufferfish.shoal.PelagicShoal;
import org.glavo.mcmod.pufferfish.shoal.ShoalBiomes;
import org.glavo.mcmod.pufferfish.weather.PufferfishWeatherType;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;

/// Underwater visibility interpolation and surface fog tinting for the Pelagic Shoal dimension.
@NotNullByDefault
final class ShoalFogController {
    /// Dim blue light at the nighttime horizon.
    private static final Vec3 NIGHT = new Vec3(0.045, 0.095, 0.22);
    /// Violet scattering near the moment the sun crosses the horizon.
    private static final Vec3 TWILIGHT = new Vec3(0.69, 0.56, 0.82);

    /// Fractional game tick shared by the sky and terrain passes.
    private double lastSample = Double.NEGATIVE_INFINITY;
    /// Current interpolated viewing distance before applying the client's chunk limit.
    private float distance;

    /// Resets fog interpolation state when leaving a world so the next session starts cleanly.
    void reset() {
        lastSample = Double.NEGATIVE_INFINITY;
        distance = 0.0F;
    }

    /// Retains the biome's own daylight color while lifting the dark blue horizon after sunset.
    static Vec3 brightnessDependentFogColor(Vec3 color, float brightness) {
        double dusk = 4 * brightness * (1 - brightness);
        return NIGHT.lerp(color, brightness).lerp(TWILIGHT, 0.37 * dusk * dusk);
    }

    /// Visibility in blocks for each basin, with a modest bonus for assisted diving.
    static float visibility(String biome, boolean assisted) {
        int base = switch (biome) {
            case ShoalBiomes.LUMINOUS_SHOALS -> 136;
            case ShoalBiomes.MIRROR_SEA -> 144;
            case ShoalBiomes.STARLIGHT_PELAGIA -> 128;
            case ShoalBiomes.EMERALD_KELP_FOREST -> 84;
            case ShoalBiomes.OBSIDIAN_VENTS -> 76;
            case ShoalBiomes.OSSUARY -> 88;
            case ShoalBiomes.CRUSHING_ABYSS -> 60;
            case ShoalBiomes.SILENT_TRENCH -> 52;
            default -> 96;
        };
        return assisted ? base * 1.2F : base;
    }

    /// Computes underwater visibility including the Starlight Tide clarity bonus.
    static float visibility(String biome, boolean assisted, PufferfishWeatherType weather, float intensity) {
        float base = visibility(biome, assisted);
        return weather == PufferfishWeatherType.STARLIGHT_TIDE
                ? base * (1.0F + 0.25F * Mth.clamp(intensity, 0.0F, 1.0F))
                : base;
    }

    /// Interpolates across biome borders without overwriting reduced vision from status effects.
    void renderFog(ViewportEvent.RenderFog event) {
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
