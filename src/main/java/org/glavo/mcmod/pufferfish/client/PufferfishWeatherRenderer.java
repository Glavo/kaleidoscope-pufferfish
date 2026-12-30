// Copyright (c) 2026 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.material.FogType;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;
import org.glavo.mcmod.pufferfish.PufferfishEffects;
import org.glavo.mcmod.pufferfish.PufferfishHeadgear;
import org.glavo.mcmod.pufferfish.PufferfishItems;
import org.glavo.mcmod.pufferfish.PufferfishPlease;
import org.glavo.mcmod.pufferfish.shoal.PelagicShoal;
import org.glavo.mcmod.pufferfish.weather.PufferfishWeatherType;
import org.jetbrains.annotations.NotNullByDefault;

/// Renders Overworld fog/rain atmosphere, ambient weather particles, and Pelagic Shoal precipitation sheets.
@NotNullByDefault
public final class PufferfishWeatherRenderer {
    /// Custom texture for Pelagic Shoal Starlight Tide streaks.
    public static final ResourceLocation STARLIGHT_RAIN = PufferfishPlease.id("textures/environment/starlight_rain.png");
    /// Custom texture for Pelagic Shoal Abyssal Squall rain sheets.
    public static final ResourceLocation SQUALL_RAIN = PufferfishPlease.id("textures/environment/squall_rain.png");

    /// Prevents instantiation of the renderer helper.
    private PufferfishWeatherRenderer() {}

    /// Resets client weather state when logging out of a world.
    public static void loggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        ClientWeatherState.reset();
    }

    /// Advances smooth weather transitions and spawns ambient particles near the player.
    public static void tick(ClientTickEvent.Post event) {
        var minecraft = Minecraft.getInstance();
        var level = minecraft.level;
        var player = minecraft.player;
        if (level == null || player == null) {
            ClientWeatherState.reset();
            return;
        }
        ClientWeatherState.tick(level.dimension());
        if (minecraft.isPaused()) return;
        var type = ClientWeatherState.displayType(level.dimension());
        float intensity = ClientWeatherState.intensity(level.dimension());
        if (type == PufferfishWeatherType.NONE || intensity <= 0.05F) return;

        var random = level.random;
        var origin = player.blockPosition();
        switch (type) {
            case BRINE_MIST -> {
                if (random.nextFloat() < intensity) {
                    double x = origin.getX() + (random.nextDouble() - 0.5) * 24.0;
                    double z = origin.getZ() + (random.nextDouble() - 0.5) * 24.0;
                    int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING, Mth.floor(x), Mth.floor(z));
                    if (Math.abs(y - origin.getY()) <= 16) {
                        level.addParticle(ParticleTypes.CLOUD, x, y + 0.4 + random.nextDouble() * 2.0, z,
                                0.02, 0.005, 0.01);
                    }
                }
            }
            case STARLIGHT_TIDE -> {
                for (int i = 0; i < 2; i++) {
                    if (random.nextFloat() > intensity) continue;
                    double x = origin.getX() + (random.nextDouble() - 0.5) * 28.0;
                    double z = origin.getZ() + (random.nextDouble() - 0.5) * 28.0;
                    double y = Math.max(128.5, origin.getY() + 4.0 + random.nextDouble() * 14.0);
                    level.addParticle(random.nextBoolean() ? ParticleTypes.END_ROD : ParticleTypes.GLOW,
                            x, y, z, 0.0, -0.05, 0.0);
                }
            }
            case ABYSSAL_SQUALL -> {
                for (int i = 0; i < 2; i++) {
                    if (random.nextFloat() > intensity) continue;
                    double x = origin.getX() + (random.nextDouble() - 0.5) * 22.0;
                    double z = origin.getZ() + (random.nextDouble() - 0.5) * 22.0;
                    level.addParticle(random.nextBoolean() ? ParticleTypes.SPLASH : ParticleTypes.BUBBLE_POP,
                            x, 128.2, z, (random.nextDouble() - 0.5) * 0.1, 0.08, (random.nextDouble() - 0.5) * 0.1);
                }
                if (random.nextInt(320) == 0) {
                    level.playLocalSound(origin.getX(), origin.getY(), origin.getZ(),
                            SoundEvents.LIGHTNING_BOLT_THUNDER, SoundSource.WEATHER,
                            0.35F * intensity, 0.7F + random.nextFloat() * 0.25F, false);
                }
            }
            default -> {}
        }
    }

    /// Blends fog colors smoothly toward the active custom weather palette.
    public static void computeFogColor(ViewportEvent.ComputeFogColor event) {
        var player = Minecraft.getInstance().player;
        if (player == null) return;
        var level = player.level();
        var type = ClientWeatherState.displayType(level.dimension());
        float intensity = ClientWeatherState.intensity(level.dimension());
        if (type == PufferfishWeatherType.NONE || intensity <= 0.0F) return;

        float daylight = Mth.clamp(Mth.cos(level.getTimeOfDay((float) event.getPartialTick()) * ((float) Math.PI * 2.0F)) * 2.0F + 0.5F, 0.0F, 1.0F);
        float targetR;
        float targetG;
        float targetB;
        float weight;
        switch (type) {
            case BRINE_MIST -> {
                targetR = Mth.lerp(daylight, 0.12F, 0.68F);
                targetG = Mth.lerp(daylight, 0.20F, 0.80F);
                targetB = Mth.lerp(daylight, 0.28F, 0.82F);
                weight = 0.72F * intensity;
            }
            case PUFFERFISH_RAIN -> {
                targetR = Mth.lerp(daylight, 0.08F, 0.32F);
                targetG = Mth.lerp(daylight, 0.14F, 0.50F);
                targetB = Mth.lerp(daylight, 0.20F, 0.56F);
                weight = 0.45F * intensity;
            }
            case STARLIGHT_TIDE -> {
                targetR = Mth.lerp(daylight, 0.18F, 0.36F);
                targetG = Mth.lerp(daylight, 0.16F, 0.34F);
                targetB = Mth.lerp(daylight, 0.38F, 0.62F);
                weight = 0.42F * intensity;
            }
            case ABYSSAL_SQUALL -> {
                targetR = Mth.lerp(daylight, 0.04F, 0.09F);
                targetG = Mth.lerp(daylight, 0.08F, 0.16F);
                targetB = Mth.lerp(daylight, 0.11F, 0.20F);
                weight = 0.75F * intensity;
            }
            default -> {
                return;
            }
        }
        event.setRed(Mth.lerp(weight, event.getRed(), targetR));
        event.setGreen(Mth.lerp(weight, event.getGreen(), targetG));
        event.setBlue(Mth.lerp(weight, event.getBlue(), targetB));
    }

    /// Adjusts air fog distances for Brine Mist (with headgear/radiant/power clarity tiers) and Abyssal Squall.
    public static void renderFog(ViewportEvent.RenderFog event) {
        if (event.isCanceled() || event.getType() != FogType.NONE) return;
        var player = Minecraft.getInstance().player;
        if (player == null) return;
        var dim = player.level().dimension();
        var type = ClientWeatherState.displayType(dim);
        float intensity = ClientWeatherState.intensity(dim);
        if (type == PufferfishWeatherType.NONE || intensity <= 0.0F) return;

        float targetNear;
        float targetFar;
        if (type == PufferfishWeatherType.BRINE_MIST && dim == Level.OVERWORLD) {
            boolean radiantOrPower = player.hasEffect(PufferfishEffects.PUFFERFISH_POWER)
                    || (PufferfishHeadgear.isWearing(player) && PufferfishItems.isRadiant(player.getItemBySlot(EquipmentSlot.HEAD)));
            if (radiantOrPower) {
                targetNear = 112.0F;
                targetFar = 176.0F;
            } else if (PufferfishHeadgear.isWearing(player)) {
                targetNear = 56.0F;
                targetFar = 112.0F;
            } else {
                targetNear = 24.0F;
                targetFar = 64.0F;
            }
        } else if (type == PufferfishWeatherType.ABYSSAL_SQUALL && dim == PelagicShoal.LEVEL) {
            targetNear = 18.0F;
            targetFar = 72.0F;
        } else {
            return;
        }
        float near = Mth.lerp(intensity, event.getNearPlaneDistance(), Math.min(targetNear, event.getRenderer().getRenderDistance()));
        float far = Mth.lerp(intensity, event.getFarPlaneDistance(), Math.min(targetFar, event.getRenderer().getRenderDistance()));
        event.setNearPlaneDistance(near);
        event.setFarPlaneDistance(Math.max(near + 4.0F, far));
        event.setCanceled(true);
    }

    /// Renders custom starlight or squall precipitation curtains inside the Pelagic Shoal.
    public static boolean renderShoalPrecipitation(ClientLevel level, int ticks, float partialTick,
                                                   LightTexture lightTexture, double camX, double camY, double camZ) {
        var type = ClientWeatherState.displayType(level.dimension());
        float intensity = ClientWeatherState.intensity(level.dimension());
        if (intensity <= 0.01F || (type != PufferfishWeatherType.STARLIGHT_TIDE && type != PufferfishWeatherType.ABYSSAL_SQUALL)) {
            return false;
        }

        boolean starlight = type == PufferfishWeatherType.STARLIGHT_TIDE;
        lightTexture.turnOnLightLayer();
        RenderSystem.enableDepthTest();
        RenderSystem.depthMask(false);
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableCull();
        RenderSystem.setShader(GameRenderer::getParticleShader);
        RenderSystem.setShaderTexture(0, starlight ? STARLIGHT_RAIN : SQUALL_RAIN);

        var tesselator = Tesselator.getInstance();
        var buffer = tesselator.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.PARTICLE);
        int range = starlight ? 6 : 8;
        int baseX = Mth.floor(camX);
        int baseZ = Mth.floor(camZ);
        float scroll = ((ticks + partialTick) * (starlight ? 0.015F : 0.095F)) % 1.0F;
        float tilt = starlight ? 0.0F : 0.45F;
        float alpha = (starlight ? 0.65F : 0.80F) * intensity;
        int light = LightTexture.FULL_BRIGHT;
        float r = starlight ? 0.78F : 0.62F;
        float g = starlight ? 0.90F : 0.80F;
        float b = starlight ? 1.00F : 0.88F;

        for (int dz = -range; dz <= range; dz += 2) {
            for (int dx = -range; dx <= range; dx += 2) {
                int wx = baseX + dx;
                int wz = baseZ + dz;
                int hash = wx * 3121 + wz * 45238971;
                if ((hash & 3) == 0 && starlight) continue;
                int topY = Math.max(128, Mth.floor(camY) + 12);
                int bottomY = Math.max(126, level.getHeight(Heightmap.Types.MOTION_BLOCKING, wx, wz));
                if (topY <= bottomY) continue;
                float x0 = (float) (wx + 0.5 - camX);
                float z0 = (float) (wz + 0.5 - camZ);
                float y0 = (float) (bottomY - camY);
                float y1 = (float) (topY - camY);
                float vShift = ((hash & 255) / 255.0F) + scroll;
                float vTop = vShift;
                float vBot = vShift + (topY - bottomY) * (starlight ? 0.14F : 0.25F);
                float halfW = starlight ? 0.45F : 0.55F;

                buffer.addVertex(x0 - halfW + tilt, y1, z0 - halfW).setUv(0.0F, vTop).setColor(r, g, b, alpha).setLight(light);
                buffer.addVertex(x0 + halfW + tilt, y1, z0 + halfW).setUv(1.0F, vTop).setColor(r, g, b, alpha).setLight(light);
                buffer.addVertex(x0 + halfW, y0, z0 + halfW).setUv(1.0F, vBot).setColor(r, g, b, alpha).setLight(light);
                buffer.addVertex(x0 - halfW, y0, z0 - halfW).setUv(0.0F, vBot).setColor(r, g, b, alpha).setLight(light);
            }
        }
        var mesh = buffer.build();
        if (mesh != null) {
            BufferUploader.drawWithShader(mesh);
        }
        RenderSystem.enableCull();
        RenderSystem.depthMask(true);
        RenderSystem.disableBlend();
        lightTexture.turnOffLightLayer();
        return true;
    }
}
