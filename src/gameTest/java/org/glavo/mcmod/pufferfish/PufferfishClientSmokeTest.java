// Copyright (c) 2026 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish;

import com.mojang.logging.LogUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.renderer.entity.ThrownItemRenderer;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import org.glavo.mcmod.pufferfish.client.PelagicLeviathanRenderer;
import org.glavo.mcmod.pufferfish.client.PufferfishFlailHeadRenderer;
import org.glavo.mcmod.pufferfish.shoal.SovereignBlocks;
import org.glavo.mcmod.pufferfish.shoal.ShoalAtmosphereClientTest;

@EventBusSubscriber(modid = PufferfishPlease.MODID, value = Dist.CLIENT)
public final class PufferfishClientSmokeTest {
    private static int phase;
    private static boolean projectileRendererChecked;

    @SubscribeEvent
    public static void checkProjectileRenderer(EntityRenderersEvent.AddLayers event) {
        if (Boolean.getBoolean("pufferfish_please.clientSmokeTest")) {
            if (!(event.getRenderer(PufferfishPlease.THROWN_PUFFERFISH.get()) instanceof ThrownItemRenderer<?>)) {
                throw new IllegalStateException("Missing pufferfish projectile renderer");
            }
            if (!(event.getRenderer(PufferfishPlease.FLAIL_HEAD.get()) instanceof PufferfishFlailHeadRenderer)) {
                throw new IllegalStateException("Missing flail head renderer");
            }
            if (!(event.getRenderer(SovereignBlocks.LEVIATHAN.get()) instanceof PelagicLeviathanRenderer)) {
                throw new IllegalStateException("Missing leviathan renderer");
            }
            if (!(event.getRenderer(PufferfishChariots.ENTITY.get()) instanceof org.glavo.mcmod.pufferfish.client.PufferfishChariotRenderer)) {
                throw new IllegalStateException("Missing chariot renderer");
            }
            if (!(event.getRenderer(PufferfishBalloons.ENTITY.get()) instanceof org.glavo.mcmod.pufferfish.client.PufferfishBalloonRenderer)) {
                throw new IllegalStateException("Missing balloon renderer");
            }
            if (!(event.getRenderer(org.glavo.mcmod.pufferfish.weather.PufferfishWeather.RAIN_PUFFERFISH.get())
                    instanceof org.glavo.mcmod.pufferfish.client.RainPufferfishRenderer)) {
                throw new IllegalStateException("Missing rain pufferfish renderer");
            }
            projectileRendererChecked = true;
        }
    }

    /// Exercises the default resources and both transitions into and out of a test pack.
    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        Minecraft minecraft = Minecraft.getInstance();
        if (!Boolean.getBoolean("pufferfish_please.clientSmokeTest") || phase == 3
                || minecraft.screen == null || minecraft.getOverlay() != null) {
            return;
        }
        PufferfishResourcesClientTest.verify(minecraft);
        ShoalAtmosphereClientTest.verify(minecraft);
        checkCopperHalo(minecraft);
        PufferfishDyedTextureClientTest.verify(minecraft, phase == 1);
        RadiantPufferfishClientTest.verify(minecraft);
        PufferfishSpawnEggClientTest.verify(minecraft);
        PufferfishMobClientTest.verify(minecraft);
        PufferfishPowerClientTest.verify(minecraft);
        PufferfishCurseClientTest.verify(minecraft);
        PufferfishTooltipClientTest.verify();
        if (net.neoforged.fml.ModList.get().isLoaded("jade")) PufferfishJadeClientTest.verify(minecraft);
        PufferfishHeadgearClientTest.verify(minecraft);
        PufferfishCompatibilityClientTest.verify(minecraft);
        PufferfishGloveClientTest.verify(minecraft);
        PufferfishDeflationClientTest.verify(minecraft);
        PufferfishSizeClientTest.verify(minecraft);
        PufferfishPumpClientTest.verify(minecraft);
        FishProcessingTableClientTest.verify(minecraft);
        PufferfishConduitClientTest.verify(minecraft);
        PufferfishPlacementClientTest.verify(minecraft);
        PufferfishLampClientTest.verify(minecraft);
        PufferfishFlailClientTest.verify(minecraft);
        PufferfishShieldClientTest.verify(minecraft);
        PufferfishArmorClientTest.verify(minecraft);
        PufferfishCatArmorClientTest.verify(minecraft);
        PufferfishBoatClientTest.verify(minecraft);
        PufferfishChariotClientTest.verify(minecraft);
        PufferfishUmbrellaClientTest.verify(minecraft);
        PufferfishBalloonClientTest.verify(minecraft);
        PufferfishGeneClientTest.verify(minecraft);
        PufferfishWalkingClientTest.verify(minecraft);
        PufferfishDuelClientTest.verify(minecraft);
        PufferfishWeatherClientTest.verify(minecraft);
        PufferfishRowingClientTest.verify(minecraft);
        PufferfishFlailFirstPersonClientTest.verify(minecraft);
        PufferfishFlailOrbitClientTest.verify(minecraft);
        AuditFixesClientTest.verify(minecraft);
        if (net.neoforged.fml.ModList.get().isLoaded("create")) {
            org.glavo.mcmod.pufferfish.compat.create.PufferfishEngineClientTest.verify(minecraft);
        }
        if (!projectileRendererChecked) {
            throw new IllegalStateException("Projectile renderer registration was not checked");
        }
        phase++;
        if (phase < 3) {
            if (phase == 1) PufferfishDyedTextureClientTest.enablePack(minecraft);
            else PufferfishDyedTextureClientTest.disablePack(minecraft);
            projectileRendererChecked = false;
            minecraft.reloadResourcePacks();
        } else {
            LogUtils.getLogger().info("Pufferfish client smoke test passed: resource contracts, rendering behavior, optional integrations and resource reload");
            minecraft.stop();
        }
    }

    /// Both loom products must retain their mask after a resource reload.
    private static void checkCopperHalo(Minecraft minecraft) {
        for (boolean shield : java.util.List.of(false, true)) {
            var texture = PufferfishPlease.id(shield ? "entity/shield/copper_halo" : "entity/banner/copper_halo");
            var sprite = minecraft.getTextureAtlas(shield ? Sheets.SHIELD_SHEET : Sheets.BANNER_SHEET).apply(texture);
            if (!sprite.contents().name().equals(texture)) {
                throw new IllegalStateException("Missing Copper Halo mask: " + texture);
            }
        }
    }

}
