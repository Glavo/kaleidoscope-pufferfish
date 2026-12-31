// Copyright (c) 2026 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish.client;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceKey;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.material.FogType;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.glavo.mcmod.pufferfish.shoal.PelagicShoal;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;

/// Client-side light shafts, halo breathing pulses, waterfall mist, bubble plume and arrival veil for the Shoal.
@NotNullByDefault
public final class ShoalGrandeurEffects {
    /// Duration of the gentle golden sea-mist fade-in after entering the Shoal.
    private static final int VEIL_TICKS = 34;
    /// Horizontal grid spacing between candidate underwater light shafts.
    private static final int SHAFT_SPACING = 10;
    /// Maximum distance in blocks at which light shafts remain visible.
    private static final float SHAFT_MAX_DISTANCE = 48.0F;
    /// Remaining ticks for the soft arrival veil overlay.
    private static int veilTicks;
    /// Last observed dimension to detect transitions into the Shoal without extra network packets.
    private static @Nullable ResourceKey<Level> lastDimension;

    /// Static client event handlers only.
    private ShoalGrandeurEffects() {}

    /// Clears transient state when leaving a world.
    public static void loggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        veilTicks = 0;
        lastDimension = null;
    }

    /// Computes normalized opacity for one underwater volumetric light shaft.
    public static float shaftAlpha(double cameraY, float sunHeight, float horizontalDistance, float sway) {
        if (cameraY < 70.0 || cameraY > 127.8) return 0.0F;
        float depthFade = Mth.clamp((float) ((cameraY - 70.0) / 18.0), 0.0F, 1.0F)
                * Mth.clamp((float) ((128.0 - cameraY) / 3.0), 0.25F, 1.0F);
        float lightFade = Mth.clamp(sunHeight * 1.45F + 0.18F, 0.0F, 1.0F);
        float distFade = Mth.clamp((horizontalDistance - 6.0F) / 8.0F, 0.0F, 1.0F)
                * Mth.clamp((SHAFT_MAX_DISTANCE - horizontalDistance) / 16.0F, 0.0F, 1.0F);
        return depthFade * lightFade * distFade * (0.14F + 0.06F * sway);
    }

    /// Spawns ambient landmark spectacle particles and tracks dimension entry transitions.
    public static void tick(ClientTickEvent.Post event) {
        var minecraft = Minecraft.getInstance();
        var level = minecraft.level;
        var player = minecraft.player;
        if (level == null || player == null) {
            veilTicks = 0;
            lastDimension = null;
            return;
        }
        var dim = level.dimension();
        if (dim != lastDimension) {
            if (lastDimension != null && dim == PelagicShoal.LEVEL) {
                veilTicks = VEIL_TICKS;
            }
            lastDimension = dim;
        }
        if (minecraft.isPaused()) return;
        if (veilTicks > 0) veilTicks--;
        if (dim != PelagicShoal.LEVEL) return;

        long time = level.getGameTime();
        var random = level.random;
        double px = player.getX();
        double pz = player.getZ();

        // Grand bronze halo tidal light wave pulsing around the 60-block ring.
        double haloDistSq = square(px - PelagicShoal.HALO_CENTER_X) + square(pz - PelagicShoal.HALO_CENTER_Z);
        if (haloDistSq < 190.0 * 190.0 && time % 2 == 0) {
            int tide = PelagicShoal.tide(time);
            float phase = (time % 600) / 600.0F;
            float waveAngle = tide < 0 ? Mth.PI * 0.5F - phase * Mth.PI * 0.72F
                    : tide > 0 ? -Mth.PI * 0.22F + phase * Mth.PI * 0.72F
                    : Mth.PI * 0.14F + Mth.sin(time * 0.06F) * 0.25F;
            for (int side = -1; side <= 1; side += 2) {
                for (int k = 0; k < 3; k++) {
                    float angle = waveAngle + (k - 1) * 0.09F;
                    double rx = PelagicShoal.HALO_CENTER_X + side * Mth.cos(angle) * PelagicShoal.HALO_RADIUS;
                    double ry = PelagicShoal.HALO_CENTER_Y + Mth.sin(angle) * PelagicShoal.HALO_RADIUS;
                    if (ry < 126.0) continue;
                    double rz = PelagicShoal.HALO_CENTER_Z + (random.nextDouble() - 0.5) * 1.6;
                    var particle = tide < 0 ? ParticleTypes.END_ROD : tide > 0 ? ParticleTypes.GLOW : ParticleTypes.WAX_ON;
                    level.addParticle(particle, rx, ry, rz, 0.0, tide * 0.08, 0.0);
                }
            }
        }

        // Waterfall impact mist cloud and low distant rumble.
        double fallDistSq = square(px - PelagicShoal.WATERFALL_X) + square(pz - PelagicShoal.WATERFALL_Z);
        if (fallDistSq < 200.0 * 200.0) {
            for (int i = 0; i < 4; i++) {
                double ox = PelagicShoal.WATERFALL_X + (random.nextDouble() - 0.5) * 10.0;
                double oz = PelagicShoal.WATERFALL_Z + (random.nextDouble() - 0.5) * 8.0;
                double oy = PelagicShoal.SEA_LEVEL + 0.4 + random.nextDouble() * 3.5;
                level.addParticle(i == 0 ? ParticleTypes.CAMPFIRE_COSY_SMOKE : ParticleTypes.CLOUD,
                        ox, oy, oz, (random.nextDouble() - 0.5) * 0.08, 0.09 + random.nextDouble() * 0.08,
                        (random.nextDouble() - 0.5) * 0.08);
                if (i < 2) {
                    level.addParticle(ParticleTypes.SPLASH, ox, PelagicShoal.SEA_LEVEL + 0.2, oz,
                            (random.nextDouble() - 0.5) * 0.25, 0.24, (random.nextDouble() - 0.5) * 0.25);
                }
            }
            if (time % 38 == 0) {
                float volume = Mth.clamp(1.0F - (float) Math.sqrt(fallDistSq) / 180.0F, 0.08F, 0.65F);
                level.playLocalSound(PelagicShoal.WATERFALL_X, PelagicShoal.SEA_LEVEL + 4, PelagicShoal.WATERFALL_Z,
                        SoundEvents.WEATHER_RAIN_ABOVE, SoundSource.AMBIENT, volume, 0.45F, false);
            }
        }

        // Glowing cyan bubble vortex rising beside the Crown Reef.
        double plumeDistSq = square(px - PelagicShoal.PLUME_X) + square(pz - PelagicShoal.PLUME_Z);
        if (plumeDistSq < 140.0 * 140.0) {
            for (int i = 0; i < 3; i++) {
                double angle = (time * 0.22) + i * 2.1;
                double radius = 0.8 + random.nextDouble() * 1.1;
                double bx = PelagicShoal.PLUME_X + Math.cos(angle) * radius;
                double bz = PelagicShoal.PLUME_Z + Math.sin(angle) * radius;
                double by = 104.0 + random.nextDouble() * 25.5;
                level.addParticle(i == 0 ? ParticleTypes.GLOW : ParticleTypes.BUBBLE_POP,
                        bx, by, bz, -Math.sin(angle) * 0.05, 0.16 + random.nextDouble() * 0.12, Math.cos(angle) * 0.05);
            }
            if (time % 3 == 0) {
                level.addParticle(ParticleTypes.END_ROD, PelagicShoal.PLUME_X + (random.nextDouble() - 0.5) * 2.2,
                        PelagicShoal.SEA_LEVEL + 0.5, PelagicShoal.PLUME_Z + (random.nextDouble() - 0.5) * 2.2,
                        0.0, 0.08, 0.0);
            }
        }

        // Golden trail shimmer echoing the migratory school heading toward the guardian's gills.
        if (time % 4 == 0 && square(px - 4.0) + square(pz + 8.0) < 120.0 * 120.0) {
            double t = ((time * 0.008) % 1.0);
            double fx = Mth.lerp(t, -12.0, 12.0) + Math.sin(t * Math.PI * 2.0) * 5.0;
            double fz = Mth.lerp(t, -28.0, 10.0);
            double fy = 122.0 + Math.sin(t * Math.PI * 3.0) * 2.5;
            level.addParticle(ParticleTypes.WAX_ON, fx, fy, fz, 0.0, 0.015, 0.0);
        }
    }

    /// Renders tilted additive god-ray shafts when diving through sunlit upper waters.
    public static void renderLevelStage(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) return;
        var minecraft = Minecraft.getInstance();
        var level = minecraft.level;
        var player = minecraft.player;
        if (level == null || player == null || level.dimension() != PelagicShoal.LEVEL) return;
        var camera = event.getCamera();
        if (camera.getFluidInCamera() != FogType.WATER) return;
        if (player.hasEffect(MobEffects.BLINDNESS) || player.hasEffect(MobEffects.DARKNESS)) return;

        var camPos = camera.getPosition();
        if (camPos.y < 70.0 || camPos.y > 127.8) return;
        int skyLight = level.getBrightness(LightLayer.SKY, camera.getBlockPosition());
        if (skyLight < 2) return;

        float partialTick = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        float sunHeight = Mth.cos(level.getTimeOfDay(partialTick) * Mth.TWO_PI);
        float clock = (level.getGameTime() + partialTick) * 0.025F;
        float lightScale = Mth.clamp(skyLight / 15.0F, 0.25F, 1.0F);
        float skewX = Mth.sin(level.getTimeOfDay(partialTick) * Mth.TWO_PI) * 14.0F;

        int gridMinX = Math.floorDiv(Mth.floor(camPos.x - SHAFT_MAX_DISTANCE), SHAFT_SPACING);
        int gridMaxX = Math.floorDiv(Mth.floor(camPos.x + SHAFT_MAX_DISTANCE), SHAFT_SPACING);
        int gridMinZ = Math.floorDiv(Mth.floor(camPos.z - SHAFT_MAX_DISTANCE), SHAFT_SPACING);
        int gridMaxZ = Math.floorDiv(Mth.floor(camPos.z + SHAFT_MAX_DISTANCE), SHAFT_SPACING);

        var pose = new PoseStack();
        pose.mulPose(event.getPoseStack().last().pose());
        pose.translate(-camPos.x, -camPos.y, -camPos.z);
        var matrix = pose.last().pose();

        RenderSystem.enableDepthTest();
        RenderSystem.depthMask(false);
        RenderSystem.disableCull();
        RenderSystem.enableBlend();
        RenderSystem.blendFuncSeparate(
                GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE,
                GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ZERO);
        RenderSystem.setShader(GameRenderer::getPositionColorShader);

        var buffer = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
        int emitted = 0;
        for (int gx = gridMinX; gx <= gridMaxX && emitted < 20; gx++) {
            for (int gz = gridMinZ; gz <= gridMaxZ && emitted < 20; gz++) {
                long hash = Mth.getSeed(gx, 17, gz);
                if (Math.floorMod(hash, 3) != 0) continue;
                float worldX = gx * SHAFT_SPACING + 2.0F + Math.floorMod(hash >> 8, 6);
                float worldZ = gz * SHAFT_SPACING + 2.0F + Math.floorMod(hash >> 16, 6);
                float dist = (float) Math.hypot(worldX - camPos.x, worldZ - camPos.z);
                float sway = 0.5F + 0.5F * Mth.sin(clock + Math.floorMod(hash >> 24, 100) * 0.06F);
                float alpha = shaftAlpha(camPos.y, sunHeight, dist, sway) * lightScale;
                if (alpha <= 0.008F) continue;
                float halfWidth = 1.6F + (Math.floorMod(hash >> 32, 3) * 0.65F);
                float bottomY = 74.0F + Math.floorMod(hash >> 40, 14);
                float swayOffset = Mth.sin(clock * 0.7F + gx * 0.9F + gz * 0.7F) * 1.4F;
                addCrossShaft(buffer, matrix, worldX, worldZ, bottomY, 128.0F, halfWidth, skewX + swayOffset, alpha);
                emitted++;
            }
        }
        if (emitted > 0) {
            var mesh = buffer.build();
            if (mesh != null) BufferUploader.drawWithShader(mesh);
        }

        RenderSystem.defaultBlendFunc();
        RenderSystem.disableBlend();
        RenderSystem.enableCull();
        RenderSystem.depthMask(true);
    }

    /// Emits two crossed tapered ribbons forming a soft volumetric underwater beam.
    private static void addCrossShaft(VertexConsumer buffer, Matrix4f matrix, float x, float z,
                                      float bottomY, float topY, float halfWidth, float skewX, float alpha) {
        float topR = 0.86F, topG = 0.96F, topB = 0.82F;
        float botR = 0.34F, botG = 0.78F, botB = 0.96F;
        float bottomHalf = halfWidth * 2.1F;
        // X-aligned plane.
        buffer.addVertex(matrix, x - halfWidth, topY, z).setColor(topR, topG, topB, alpha);
        buffer.addVertex(matrix, x + halfWidth, topY, z).setColor(topR, topG, topB, alpha);
        buffer.addVertex(matrix, x + bottomHalf + skewX, bottomY, z).setColor(botR, botG, botB, 0.0F);
        buffer.addVertex(matrix, x - bottomHalf + skewX, bottomY, z).setColor(botR, botG, botB, 0.0F);
        // Z-aligned plane.
        buffer.addVertex(matrix, x, topY, z - halfWidth).setColor(topR, topG, topB, alpha * 0.85F);
        buffer.addVertex(matrix, x, topY, z + halfWidth).setColor(topR, topG, topB, alpha * 0.85F);
        buffer.addVertex(matrix, x + skewX, bottomY, z + bottomHalf).setColor(botR, botG, botB, 0.0F);
        buffer.addVertex(matrix, x + skewX, bottomY, z - bottomHalf).setColor(botR, botG, botB, 0.0F);
    }

    /// Draws a gentle fading golden-aqua haze during the first second and a half after crossing the moon gate.
    public static void renderGui(RenderGuiEvent.Post event) {
        if (veilTicks <= 0) return;
        float partialTick = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        float progress = Mth.clamp((veilTicks - partialTick) / VEIL_TICKS, 0.0F, 1.0F);
        int alpha = Mth.clamp((int) (progress * progress * 115.0F), 0, 115);
        if (alpha <= 0) return;
        var graphics = event.getGuiGraphics();
        int color = (alpha << 24) | 0xDDF4FF;
        graphics.fill(0, 0, graphics.guiWidth(), graphics.guiHeight(), color);
    }

    /// Squares a double without allocating helper objects.
    private static double square(double value) {
        return value * value;
    }
}
