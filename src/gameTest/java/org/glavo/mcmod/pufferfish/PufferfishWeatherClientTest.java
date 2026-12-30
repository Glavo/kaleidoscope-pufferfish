// Copyright (c) 2026 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import org.glavo.mcmod.pufferfish.client.ClientWeatherState;
import org.glavo.mcmod.pufferfish.client.PelagicShoalEffects;
import org.glavo.mcmod.pufferfish.client.PufferfishWeatherRenderer;
import org.glavo.mcmod.pufferfish.client.RainPufferfishRenderer;
import org.glavo.mcmod.pufferfish.shoal.PelagicShoal;
import org.glavo.mcmod.pufferfish.test.ClientTestLevel;
import org.glavo.mcmod.pufferfish.test.RenderCapture;
import org.glavo.mcmod.pufferfish.weather.PufferfishWeather;
import org.glavo.mcmod.pufferfish.weather.PufferfishWeatherType;
import org.glavo.mcmod.pufferfish.weather.RainPufferfish;
import org.glavo.mcmod.pufferfish.weather.WeatherSyncPayload;
import org.jetbrains.annotations.NotNullByDefault;
import org.joml.Matrix3f;
import org.joml.Matrix4f;

/// Client-side smoke tests verifying rain fish rendering, weather textures, and smooth state caching.
@NotNullByDefault
public final class PufferfishWeatherClientTest {
    /// Prevents instantiation of the client test holder.
    private PufferfishWeatherClientTest() {}

    /// Checks rain pufferfish rendering, weather texture resources, ClientWeatherState transitions, and Shoal visibility.
    public static void verify(Minecraft minecraft) {
        verifyTextures(minecraft);
        verifyClientWeatherState();
        verifyShoalVisibility();
        verifyRainPufferfishRenderer(minecraft);
    }

    /// Confirms custom precipitation curtain textures load properly from the active resource manager.
    private static void verifyTextures(Minecraft minecraft) {
        var resources = minecraft.getResourceManager();
        if (resources.getResource(PufferfishWeatherRenderer.STARLIGHT_RAIN).isEmpty()) {
            throw new IllegalStateException("Missing starlight rain texture: " + PufferfishWeatherRenderer.STARLIGHT_RAIN);
        }
        if (resources.getResource(PufferfishWeatherRenderer.SQUALL_RAIN).isEmpty()) {
            throw new IllegalStateException("Missing squall rain texture: " + PufferfishWeatherRenderer.SQUALL_RAIN);
        }
    }

    /// Checks smooth intensity transitions and full reset when switching dimensions.
    private static void verifyClientWeatherState() {
        try {
            ClientWeatherState.reset();
            for (var type : PufferfishWeatherType.values()) {
                if (type == PufferfishWeatherType.NONE) continue;
                var dim = type.naturalDimension() == null ? Level.OVERWORLD : type.naturalDimension();
                ClientWeatherState.apply(new WeatherSyncPayload(dim, type, type, 0.5F, 200));
                if (ClientWeatherState.activeType(dim) != type || ClientWeatherState.displayType(dim) != type) {
                    throw new IllegalStateException("ClientWeatherState failed to store " + type);
                }
                var otherDim = dim == Level.OVERWORLD ? PelagicShoal.LEVEL : Level.OVERWORLD;
                ClientWeatherState.tick(otherDim);
                if (ClientWeatherState.intensity(dim) != 0.0F
                        || ClientWeatherState.displayType(dim) != PufferfishWeatherType.NONE) {
                    throw new IllegalStateException("ClientWeatherState failed to reset on dimension change from " + dim);
                }
            }
        } finally {
            ClientWeatherState.reset();
        }
    }

    /// Confirms Starlight Tide enhances underwater visibility inside the Pelagic Shoal.
    private static void verifyShoalVisibility() {
        float clear = PelagicShoalEffects.visibility("crushing_abyss", false, PufferfishWeatherType.NONE, 0.0F);
        float starlit = PelagicShoalEffects.visibility("crushing_abyss", false, PufferfishWeatherType.STARLIGHT_TIDE, 1.0F);
        if (starlit <= clear) {
            throw new IllegalStateException("Starlight Tide did not extend underwater visibility");
        }
    }

    /// Renders normal and volatile rain pufferfish through both RenderCapture and a real BufferSource.
    private static void verifyRainPufferfishRenderer(Minecraft minecraft) {
        var level = ClientTestLevel.level(minecraft);
        var entity = PufferfishWeather.RAIN_PUFFERFISH.get().create(level);
        if (entity == null) throw new IllegalStateException("Failed to create client RainPufferfish");
        var renderer = minecraft.getEntityRenderDispatcher().getRenderer(entity);
        if (!(renderer instanceof RainPufferfishRenderer rainRenderer)) {
            throw new IllegalStateException("Unexpected RainPufferfish renderer: " + renderer);
        }

        // Normal dyed falling drop.
        entity.setFish(PufferfishColors.dye(new ItemStack(Items.PUFFERFISH), DyeColor.LIGHT_BLUE));
        entity.setVolatile(false);
        var normalCapture = renderAndVerifyPose(rainRenderer, entity);
        if (normalCapture.count() <= 0) {
            throw new IllegalStateException("RainPufferfish emitted no vertices for normal drop");
        }

        // Volatile radiant falling drop.
        entity.setFish(new ItemStack(PufferfishItems.RADIANT.get()));
        entity.setVolatile(true);
        var volatileCapture = renderAndVerifyPose(rainRenderer, entity);
        if (volatileCapture.count() <= normalCapture.count()) {
            throw new IllegalStateException("Volatile radiant drop emitted no extra glow geometry");
        }

        // Verify lifecycle compatibility with a real vanilla BufferSource.
        var bufferSource = minecraft.renderBuffers().bufferSource();
        var realPose = new PoseStack();
        rainRenderer.render(entity, 0.0F, 0.5F, realPose, bufferSource, LightTexture.FULL_BRIGHT);
        bufferSource.endBatch();
    }

    /// Renders one frame and verifies that PoseStack matrices are fully restored.
    private static RenderCapture renderAndVerifyPose(RainPufferfishRenderer renderer, RainPufferfish entity) {
        var pose = new PoseStack();
        pose.translate(0.5, 1.0, -0.5);
        var beforePose = new Matrix4f(pose.last().pose());
        var beforeNormal = new Matrix3f(pose.last().normal());
        var capture = new RenderCapture();
        renderer.render(entity, 0.0F, 0.5F, pose, capture, LightTexture.FULL_BRIGHT);
        if (!pose.last().pose().equals(beforePose, 1.0E-6F)
                || !pose.last().normal().equals(beforeNormal, 1.0E-6F)) {
            throw new IllegalStateException("RainPufferfishRenderer did not restore PoseStack");
        }
        return capture;
    }
}
