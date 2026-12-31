// Copyright (c) 2026 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish.client;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.math.Axis;
import net.minecraft.client.Camera;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.material.FogType;
import net.minecraft.world.phys.Vec3;
import org.glavo.mcmod.pufferfish.weather.PufferfishWeatherType;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;

/// Renders the Pelagic Shoal sky dome, horizon haze, cached starfield VBO, planetary ring, aurora, and discs.
@NotNullByDefault
final class ShoalSkyRenderer {
    /// Horizontal segments used for the atmospheric dome and planetary ring.
    private static final int DOME_SEGMENTS = 32;
    /// Vertical rings used for the atmospheric dome.
    private static final int DOME_RINGS = 10;
    /// Elevation angles for the atmospheric dome rings in degrees.
    private static final float[] DOME_ANGLES = {-24.0F, -8.0F, 0.0F, 8.0F, 18.0F, 30.0F, 44.0F, 58.0F, 72.0F, 84.0F, 90.0F};
    /// Fixed star directions and tint variations in unit-sphere coordinates.
    private static final Star[] STARS = createStars();
    /// Cached GPU vertex buffer holding the static 240-star dome; recreated lazily after reload or logout.
    private static @Nullable VertexBuffer starBuffer;

    /// Immutable precomputed star direction, angular half-size and warmth factor.
    @NotNullByDefault
    private record Star(float x, float y, float z, float size, float warmth) {}

    /// Static sky renderer helpers only.
    private ShoalSkyRenderer() {}

    /// Generates a deterministic dome of subtle stars independent of level state.
    private static Star[] createStars() {
        var random = RandomSource.create(20260719L);
        var stars = new Star[240];
        for (int i = 0; i < stars.length; i++) {
            float u = random.nextFloat() * Mth.TWO_PI;
            float y = 0.05F + random.nextFloat() * 0.95F;
            float r = Mth.sqrt(Math.max(0.0F, 1.0F - y * y));
            stars[i] = new Star(Mth.cos(u) * r, y, Mth.sin(u) * r,
                    0.45F + random.nextFloat() * 0.75F, random.nextFloat());
        }
        return stars;
    }

    /// Releases the cached starfield VertexBuffer on resource reload or logout.
    static void closeStarBuffer() {
        if (starBuffer == null) return;
        if (RenderSystem.isOnRenderThread()) {
            starBuffer.close();
            starBuffer = null;
        } else {
            RenderSystem.recordRenderCall(ShoalSkyRenderer::closeStarBuffer);
        }
    }

    /// Lazily builds and uploads the static starfield vertex buffer once per GL context / resource lifecycle.
    @Nullable
    private static VertexBuffer ensureStarBuffer() {
        if (starBuffer != null) return starBuffer;
        var builder = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
        float dist = 104.0F;
        for (var star : STARS) {
            float sx = star.x * dist, sy = star.y * dist, sz = star.z * dist;
            float size = star.size;
            float r = Mth.lerp(star.warmth, 0.72F, 1.0F);
            float g = Mth.lerp(star.warmth, 0.88F, 0.92F);
            float b = Mth.lerp(star.warmth, 1.0F, 0.78F);
            float tx = -star.z;
            float tz = star.x;
            float tLen = Mth.sqrt(tx * tx + tz * tz);
            if (tLen < 1.0e-4F) continue;
            tx = tx / tLen * size;
            tz = tz / tLen * size;
            float ux = -star.y * (tz / size) * size;
            float uy = (star.x * (tz / size) - star.z * (-tx / size)) * size;
            float uz = star.y * (tx / size) * size;
            builder.addVertex(sx - tx - ux, sy - uy, sz - tz - uz).setColor(r, g, b, 1.0F);
            builder.addVertex(sx + tx - ux, sy - uy, sz + tz - uz).setColor(r, g, b, 1.0F);
            builder.addVertex(sx + tx + ux, sy + uy, sz + tz + uz).setColor(r, g, b, 1.0F);
            builder.addVertex(sx - tx + ux, sy + uy, sz - tz + uz).setColor(r, g, b, 1.0F);
        }
        @Nullable var mesh = builder.build();
        if (mesh == null) return null;
        var vbo = new VertexBuffer(VertexBuffer.Usage.STATIC);
        vbo.bind();
        vbo.upload(mesh);
        VertexBuffer.unbind();
        starBuffer = vbo;
        return vbo;
    }

    /// Computes the layered atmospheric colors for the current solar angle and weather state.
    static PelagicShoalEffects.SkyPalette skyPalette(float timeOfDay, PufferfishWeatherType weather, float intensity) {
        float sunAngle = timeOfDay * Mth.TWO_PI;
        float sunY = Mth.cos(sunAngle);
        float day = Mth.clamp(sunY * 2.1F + 0.45F, 0.0F, 1.0F);
        float twilight = Mth.clamp(1.0F - Math.abs(sunY) * 2.8F, 0.0F, 1.0F);
        twilight = twilight * twilight;

        var zenith = new Vec3(0.035, 0.052, 0.165)
                .lerp(new Vec3(0.11, 0.28, 0.62), day)
                .lerp(new Vec3(0.16, 0.17, 0.44), twilight * 0.65F);
        var mid = new Vec3(0.06, 0.11, 0.28)
                .lerp(new Vec3(0.32, 0.62, 0.84), day)
                .lerp(new Vec3(0.62, 0.44, 0.66), twilight * 0.72F);
        var horizon = new Vec3(0.065, 0.13, 0.28)
                .lerp(new Vec3(0.76, 0.90, 0.95), day)
                .lerp(new Vec3(0.98, 0.72, 0.68), twilight * 0.88F);

        float ringAlpha = Mth.lerp(day, 0.46F, 0.22F) + twilight * 0.16F;
        float starAlpha = Mth.clamp(1.0F - day * 1.45F, 0.0F, 1.0F);
        float auroraAlpha = starAlpha * 0.55F;

        float w = Mth.clamp(intensity, 0.0F, 1.0F);
        if (weather == PufferfishWeatherType.STARLIGHT_TIDE && w > 0.0F) {
            zenith = zenith.lerp(new Vec3(0.09, 0.08, 0.30), w * 0.65F);
            mid = mid.lerp(new Vec3(0.26, 0.24, 0.56), w * 0.55F);
            horizon = horizon.lerp(new Vec3(0.50, 0.46, 0.78), w * 0.48F);
            ringAlpha = Mth.lerp(w, ringAlpha, Math.max(ringAlpha, 0.62F));
            auroraAlpha = Mth.lerp(w, auroraAlpha, 0.78F);
            starAlpha = Math.max(starAlpha, 0.75F * w);
        } else if (weather == PufferfishWeatherType.ABYSSAL_SQUALL && w > 0.0F) {
            zenith = zenith.lerp(new Vec3(0.025, 0.05, 0.09), w * 0.82F);
            mid = mid.lerp(new Vec3(0.05, 0.10, 0.15), w * 0.82F);
            horizon = horizon.lerp(new Vec3(0.11, 0.18, 0.24), w * 0.80F);
            ringAlpha *= 1.0F - 0.85F * w;
            auroraAlpha *= 1.0F - 0.9F * w;
            starAlpha *= 1.0F - 0.9F * w;
        }
        return new PelagicShoalEffects.SkyPalette(zenith, mid, horizon, ringAlpha, auroraAlpha, starAlpha);
    }

    /// Renders the Shoal's gradient dome, distant sea-haze band, cached starfield, planetary ring, aurora, and discs.
    static boolean renderSky(ClientLevel level, int ticks, float partialTick, Matrix4f modelViewMatrix,
                             Camera camera, Matrix4f projectionMatrix, boolean isFoggy, Runnable setupFog) {
        setupFog.run();
        if (isFoggy) return false;
        var fogType = camera.getFluidInCamera();
        if (fogType == FogType.POWDER_SNOW || fogType == FogType.LAVA) return false;

        float timeOfDay = level.getTimeOfDay(partialTick);
        float sunAngle = timeOfDay * Mth.TWO_PI;
        var weather = ClientWeatherState.displayType(level.dimension());
        float intensity = ClientWeatherState.intensity(level.dimension());
        var palette = skyPalette(timeOfDay, weather, intensity);

        var pose = new PoseStack();
        pose.mulPose(modelViewMatrix);
        var matrix = pose.last().pose();

        RenderSystem.depthMask(false);
        RenderSystem.disableCull();
        RenderSystem.disableBlend();
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);

        renderDome(matrix, palette);

        RenderSystem.enableBlend();
        RenderSystem.blendFuncSeparate(
                GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE,
                GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ZERO);

        renderHorizonBand(matrix, palette, sunAngle);

        if (palette.starAlpha() > 0.02F) {
            pose.pushPose();
            pose.mulPose(Axis.YP.rotationDegrees(-90.0F));
            pose.mulPose(Axis.XP.rotationDegrees(timeOfDay * 360.0F));
            renderStars(pose.last().pose(), projectionMatrix, palette.starAlpha());
            pose.popPose();
        }

        if (palette.ringAlpha() > 0.02F) {
            pose.pushPose();
            pose.mulPose(Axis.YP.rotationDegrees(22.0F));
            pose.mulPose(Axis.ZP.rotationDegrees(28.0F));
            renderPlanetaryRing(pose.last().pose(), palette.ringAlpha(), timeOfDay);
            pose.popPose();
        }

        if (palette.auroraAlpha() > 0.03F) {
            renderAurora(matrix, (ticks + partialTick) * 0.01F, palette.auroraAlpha());
        }

        pose.pushPose();
        pose.mulPose(Axis.YP.rotationDegrees(-90.0F));
        pose.mulPose(Axis.XP.rotationDegrees(timeOfDay * 360.0F));
        float squallMute = weather == PufferfishWeatherType.ABYSSAL_SQUALL ? 1.0F - 0.72F * intensity : 1.0F;
        renderCelestialDisc(pose.last().pose(), 100.0F, 15.0F, 34.0F,
                1.0F, 0.94F, 0.78F, 1.0F, 0.74F, 0.56F, 0.92F * squallMute);
        renderCelestialDisc(pose.last().pose(), -100.0F, 10.5F, 24.0F,
                0.86F, 0.95F, 1.0F, 0.42F, 0.72F, 1.0F, 0.85F * squallMute);
        pose.popPose();

        RenderSystem.defaultBlendFunc();
        RenderSystem.disableBlend();
        RenderSystem.enableCull();
        RenderSystem.depthMask(true);
        RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
        return true;
    }

    /// Draws the cached static starfield VertexBuffer modulated by the current star opacity.
    private static void renderStars(Matrix4f poseMatrix, Matrix4f projectionMatrix, float alpha) {
        @Nullable var vbo = ensureStarBuffer();
        if (vbo == null) return;
        @Nullable var shader = GameRenderer.getPositionColorShader();
        if (shader == null) return;
        RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, alpha);
        vbo.bind();
        vbo.drawWithShader(poseMatrix, projectionMatrix, shader);
        VertexBuffer.unbind();
        RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
    }

    /// Draws the opaque upper and lower sky hemisphere with smooth vertical color stops.
    private static void renderDome(Matrix4f matrix, PelagicShoalEffects.SkyPalette palette) {
        var buffer = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
        float radius = 120.0F;
        for (int ring = 0; ring < DOME_RINGS; ring++) {
            float e0 = DOME_ANGLES[ring] * Mth.DEG_TO_RAD;
            float e1 = DOME_ANGLES[ring + 1] * Mth.DEG_TO_RAD;
            float y0 = Mth.sin(e0) * radius;
            float y1 = Mth.sin(e1) * radius;
            float r0 = Mth.cos(e0) * radius;
            float r1 = Mth.cos(e1) * radius;
            var c0 = domeColor(palette, DOME_ANGLES[ring]);
            var c1 = domeColor(palette, DOME_ANGLES[ring + 1]);
            for (int seg = 0; seg < DOME_SEGMENTS; seg++) {
                float a0 = seg * Mth.TWO_PI / DOME_SEGMENTS;
                float a1 = (seg + 1) * Mth.TWO_PI / DOME_SEGMENTS;
                float x00 = Mth.cos(a0) * r0, z00 = Mth.sin(a0) * r0;
                float x10 = Mth.cos(a1) * r0, z10 = Mth.sin(a1) * r0;
                float x11 = Mth.cos(a1) * r1, z11 = Mth.sin(a1) * r1;
                float x01 = Mth.cos(a0) * r1, z01 = Mth.sin(a0) * r1;
                buffer.addVertex(matrix, x00, y0, z00).setColor((float) c0.x, (float) c0.y, (float) c0.z, 1.0F);
                buffer.addVertex(matrix, x10, y0, z10).setColor((float) c0.x, (float) c0.y, (float) c0.z, 1.0F);
                buffer.addVertex(matrix, x11, y1, z11).setColor((float) c1.x, (float) c1.y, (float) c1.z, 1.0F);
                buffer.addVertex(matrix, x01, y1, z01).setColor((float) c1.x, (float) c1.y, (float) c1.z, 1.0F);
            }
        }
        @Nullable var mesh = buffer.build();
        if (mesh != null) BufferUploader.drawWithShader(mesh);
    }

    /// Interpolates between the horizon, mid-sky and zenith color stops for a given elevation angle.
    private static Vec3 domeColor(PelagicShoalEffects.SkyPalette palette, float degrees) {
        if (degrees <= 0.0F) {
            return palette.horizon().lerp(palette.zenith().scale(0.55), Mth.clamp(-degrees / 28.0F, 0.0F, 1.0F));
        }
        if (degrees < 36.0F) {
            float t = degrees / 36.0F;
            return palette.horizon().lerp(palette.mid(), t * t * (3.0F - 2.0F * t));
        }
        float t = (degrees - 36.0F) / 54.0F;
        return palette.mid().lerp(palette.zenith(), Mth.clamp(t * t * (3.0F - 2.0F * t), 0.0F, 1.0F));
    }

    /// Adds a delicate rose-gold sea haze band and solar horizon glow for distant cliff perspective.
    private static void renderHorizonBand(Matrix4f matrix, PelagicShoalEffects.SkyPalette palette, float sunAngle) {
        var buffer = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
        float radius = 116.0F;
        float sunGlow = Mth.clamp(1.0F - Math.abs(Mth.cos(sunAngle)) * 2.2F, 0.0F, 1.0F);
        float hr = Mth.lerp(sunGlow, (float) palette.horizon().x, 1.0F);
        float hg = Mth.lerp(sunGlow, (float) palette.horizon().y, 0.72F);
        float hb = Mth.lerp(sunGlow, (float) palette.horizon().z, 0.56F);
        float alpha = 0.24F + sunGlow * 0.28F;
        for (int seg = 0; seg < DOME_SEGMENTS; seg++) {
            float a0 = seg * Mth.TWO_PI / DOME_SEGMENTS;
            float a1 = (seg + 1) * Mth.TWO_PI / DOME_SEGMENTS;
            float x0 = Mth.cos(a0) * radius, z0 = Mth.sin(a0) * radius;
            float x1 = Mth.cos(a1) * radius, z1 = Mth.sin(a1) * radius;
            buffer.addVertex(matrix, x0, -4.0F, z0).setColor(hr, hg, hb, 0.0F);
            buffer.addVertex(matrix, x1, -4.0F, z1).setColor(hr, hg, hb, 0.0F);
            buffer.addVertex(matrix, x1, 4.0F, z1).setColor(hr, hg, hb, alpha);
            buffer.addVertex(matrix, x0, 4.0F, z0).setColor(hr, hg, hb, alpha);

            buffer.addVertex(matrix, x0, 4.0F, z0).setColor(hr, hg, hb, alpha);
            buffer.addVertex(matrix, x1, 4.0F, z1).setColor(hr, hg, hb, alpha);
            buffer.addVertex(matrix, x1, 24.0F, z1).setColor(hr, hg, hb, 0.0F);
            buffer.addVertex(matrix, x0, 24.0F, z0).setColor(hr, hg, hb, 0.0F);
        }
        @Nullable var mesh = buffer.build();
        if (mesh != null) BufferUploader.drawWithShader(mesh);
    }

    /// Renders a subtle translucent celestial arch sweeping across the entire sky vault.
    private static void renderPlanetaryRing(Matrix4f matrix, float alpha, float timeOfDay) {
        var buffer = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
        float radius = 108.0F;
        float drift = timeOfDay * Mth.TWO_PI;
        for (int seg = 0; seg < 48; seg++) {
            float a0 = seg * Mth.TWO_PI / 48.0F;
            float a1 = (seg + 1) * Mth.TWO_PI / 48.0F;
            float c0 = Mth.cos(a0), s0 = Mth.sin(a0);
            float c1 = Mth.cos(a1), s1 = Mth.sin(a1);
            float wave0 = 0.72F + 0.28F * Mth.sin(a0 * 2.0F + drift);
            float wave1 = 0.72F + 0.28F * Mth.sin(a1 * 2.0F + drift);
            addRingRibbon(buffer, matrix, radius, c0, s0, c1, s1, -11.0F, -2.5F,
                    0.56F, 0.84F, 1.0F, 0.0F, 0.0F, alpha * 0.42F * wave0, alpha * 0.42F * wave1);
            addRingRibbon(buffer, matrix, radius, c0, s0, c1, s1, -2.5F, 2.5F,
                    1.0F, 0.88F, 0.68F, alpha * 0.58F * wave0, alpha * 0.58F * wave1,
                    alpha * 0.58F * wave0, alpha * 0.58F * wave1);
            addRingRibbon(buffer, matrix, radius, c0, s0, c1, s1, 2.5F, 11.0F,
                    0.56F, 0.84F, 1.0F, alpha * 0.42F * wave0, alpha * 0.42F * wave1, 0.0F, 0.0F);
        }
        @Nullable var mesh = buffer.build();
        if (mesh != null) BufferUploader.drawWithShader(mesh);
    }

    /// Emits one quad segment along a tilted ring ribbon with independent endpoint alphas.
    private static void addRingRibbon(VertexConsumer buffer, Matrix4f matrix, float radius,
                                      float c0, float s0, float c1, float s1, float yLow, float yHigh,
                                      float r, float g, float b, float aLow0, float aLow1, float aHigh0, float aHigh1) {
        float x0 = c0 * radius, z0 = s0 * radius;
        float x1 = c1 * radius, z1 = s1 * radius;
        buffer.addVertex(matrix, x0, yLow, z0).setColor(r, g, b, aLow0);
        buffer.addVertex(matrix, x1, yLow, z1).setColor(r, g, b, aLow1);
        buffer.addVertex(matrix, x1, yHigh, z1).setColor(r, g, b, aHigh1);
        buffer.addVertex(matrix, x0, yHigh, z0).setColor(r, g, b, aHigh0);
    }

    /// Draws sweeping cyan-violet aurora ribbons overhead during nights and Starlight Tide.
    private static void renderAurora(Matrix4f matrix, float time, float alpha) {
        var buffer = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
        for (int band = 0; band < 2; band++) {
            float baseZ = band == 0 ? 48.0F : -52.0F;
            float baseY = band == 0 ? 46.0F : 58.0F;
            float phase = time + band * 1.9F;
            for (int i = -14; i < 14; i++) {
                float x0 = i * 7.0F;
                float x1 = (i + 1) * 7.0F;
                float z0 = baseZ + Mth.sin(i * 0.35F + phase) * 14.0F;
                float z1 = baseZ + Mth.sin((i + 1) * 0.35F + phase) * 14.0F;
                float taper0 = Mth.clamp(1.0F - Math.abs(i) / 14.0F, 0.0F, 1.0F);
                float taper1 = Mth.clamp(1.0F - Math.abs(i + 1) / 14.0F, 0.0F, 1.0F);
                float a0 = alpha * taper0 * 0.42F;
                float a1 = alpha * taper1 * 0.42F;
                float r = band == 0 ? 0.34F : 0.62F;
                float g = band == 0 ? 0.96F : 0.56F;
                float b = band == 0 ? 0.88F : 1.0F;
                buffer.addVertex(matrix, x0, baseY, z0).setColor(r, g, b, a0);
                buffer.addVertex(matrix, x1, baseY, z1).setColor(r, g, b, a1);
                buffer.addVertex(matrix, x1, baseY + 28.0F, z1).setColor(0.48F, 0.38F, 0.98F, 0.0F);
                buffer.addVertex(matrix, x0, baseY + 28.0F, z0).setColor(0.48F, 0.38F, 0.98F, 0.0F);
            }
        }
        @Nullable var mesh = buffer.build();
        if (mesh != null) BufferUploader.drawWithShader(mesh);
    }

    /// Draws a luminous oversized sun or water-moon disc with a radial atmospheric halo.
    private static void renderCelestialDisc(Matrix4f matrix, float y, float coreRadius, float haloRadius,
                                            float cr, float cg, float cb,
                                            float hr, float hg, float hb, float alpha) {
        if (alpha <= 0.01F) return;
        var buffer = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
        float sign = y >= 0.0F ? 1.0F : -1.0F;
        int segs = 20;
        for (int i = 0; i < segs; i++) {
            float a0 = i * Mth.TWO_PI / segs;
            float a1 = (i + 1) * Mth.TWO_PI / segs;
            float c0 = Mth.cos(a0), s0 = Mth.sin(a0);
            float c1 = Mth.cos(a1), s1 = Mth.sin(a1);
            buffer.addVertex(matrix, c0 * coreRadius * 0.7F, y, s0 * coreRadius * 0.7F).setColor(hr, hg, hb, alpha * 0.55F);
            buffer.addVertex(matrix, c1 * coreRadius * 0.7F, y, s1 * coreRadius * 0.7F).setColor(hr, hg, hb, alpha * 0.55F);
            buffer.addVertex(matrix, c1 * haloRadius, y, s1 * haloRadius).setColor(hr, hg, hb, 0.0F);
            buffer.addVertex(matrix, c0 * haloRadius, y, s0 * haloRadius).setColor(hr, hg, hb, 0.0F);
            buffer.addVertex(matrix, 0.0F, y + sign * 0.05F, 0.0F).setColor(cr, cg, cb, alpha);
            buffer.addVertex(matrix, c0 * coreRadius, y + sign * 0.05F, s0 * coreRadius).setColor(hr, hg, hb, alpha * 0.85F);
            buffer.addVertex(matrix, c1 * coreRadius, y + sign * 0.05F, s1 * coreRadius).setColor(hr, hg, hb, alpha * 0.85F);
            buffer.addVertex(matrix, 0.0F, y + sign * 0.05F, 0.0F).setColor(cr, cg, cb, alpha);
        }
        @Nullable var mesh = buffer.build();
        if (mesh != null) BufferUploader.drawWithShader(mesh);
    }
}
