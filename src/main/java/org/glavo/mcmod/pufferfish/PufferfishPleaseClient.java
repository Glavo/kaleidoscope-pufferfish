// Copyright (c) 2026 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish;

import java.util.EnumMap;
import net.minecraft.client.renderer.entity.ThrownItemRenderer;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.DyeColor;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.ModList;
import org.glavo.mcmod.pufferfish.compat.create.client.CreateClientIntegration;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.ModelEvent;
import net.neoforged.neoforge.client.event.RegisterClientReloadListenersEvent;
import net.neoforged.neoforge.client.extensions.common.RegisterClientExtensionsEvent;
import net.neoforged.neoforge.client.event.RegisterSpriteSourceTypesEvent;
import org.glavo.mcmod.pufferfish.client.PufferfishItemModel;
import org.glavo.mcmod.pufferfish.client.PufferfishGloveRenderer;
import org.glavo.mcmod.pufferfish.client.PufferfishSpriteSource;
import org.glavo.mcmod.pufferfish.client.PufferfishTextures;
import org.glavo.mcmod.pufferfish.client.PufferfishConduitRenderer;
import org.glavo.mcmod.pufferfish.client.PufferfishFlailHeadRenderer;
import org.glavo.mcmod.pufferfish.client.PufferfishFlailItemRenderer;
import org.glavo.mcmod.pufferfish.client.PufferfishLampItemRenderer;
import org.glavo.mcmod.pufferfish.client.PufferfishShieldRenderer;
import org.glavo.mcmod.pufferfish.client.PufferfishBoatItemRenderer;
import org.glavo.mcmod.pufferfish.client.DeflatedPufferfishItemRenderer;
import org.glavo.mcmod.pufferfish.client.PufferfishUmbrellaClientEvents;
import org.glavo.mcmod.pufferfish.client.PufferfishUmbrellaRenderer;
import org.glavo.mcmod.pufferfish.umbrella.PufferfishUmbrellas;
import org.glavo.mcmod.pufferfish.client.PufferfishTooltips;
import org.glavo.mcmod.pufferfish.client.PelagicLeviathanRenderer;
import org.glavo.mcmod.pufferfish.client.PelagicShoalEffects;
import org.glavo.mcmod.pufferfish.shoal.SovereignBlocks;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;

/// Registers input, model and rendering hooks on the physical client.
@NotNullByDefault
@Mod(value = PufferfishPlease.MODID, dist = Dist.CLIENT)
public class PufferfishPleaseClient {
    /// Shared flail renderer, available after the first client setup request.
    private @Nullable PufferfishFlailItemRenderer flailRenderer;
    /// Shared lamp renderer, available after the first client setup request.
    private @Nullable PufferfishLampItemRenderer lampRenderer;
    /// Shared shield renderer, available after the first client setup request.
    private @Nullable PufferfishShieldRenderer shieldRenderer;
    /// Shared boat renderer, available after the first client setup request.
    private @Nullable PufferfishBoatItemRenderer boatRenderer;
    /// Shared worn fish renderer, available after the first client setup request.
    private @Nullable DeflatedPufferfishItemRenderer deflatedFishRenderer;

    /// Installs client renderers, resource listeners and the Shoal's atmosphere.
    public PufferfishPleaseClient(IEventBus bus) {
        var shoal = new PelagicShoalEffects();
        bus.addListener(shoal::register);
        NeoForge.EVENT_BUS.addListener(shoal::loggingOut);
        NeoForge.EVENT_BUS.addListener(EventPriority.LOW, shoal::renderFog);
        NeoForge.EVENT_BUS.addListener(org.glavo.mcmod.pufferfish.client.ShoalGrandeurEffects::loggingOut);
        NeoForge.EVENT_BUS.addListener(org.glavo.mcmod.pufferfish.client.ShoalGrandeurEffects::tick);
        NeoForge.EVENT_BUS.addListener(org.glavo.mcmod.pufferfish.client.ShoalGrandeurEffects::renderLevelStage);
        NeoForge.EVENT_BUS.addListener(org.glavo.mcmod.pufferfish.client.ShoalGrandeurEffects::renderGui);
        org.glavo.mcmod.pufferfish.weather.WeatherSyncPayload.setClientHandler(
                org.glavo.mcmod.pufferfish.client.ClientWeatherState::apply);
        org.glavo.mcmod.pufferfish.weather.PufferfishWeather.setClientStateLookups(
                org.glavo.mcmod.pufferfish.client.ClientWeatherState::activeType,
                org.glavo.mcmod.pufferfish.client.ClientWeatherState::intensity);
        NeoForge.EVENT_BUS.addListener(org.glavo.mcmod.pufferfish.client.PufferfishWeatherRenderer::loggingOut);
        NeoForge.EVENT_BUS.addListener(org.glavo.mcmod.pufferfish.client.PufferfishWeatherRenderer::tick);
        NeoForge.EVENT_BUS.addListener(org.glavo.mcmod.pufferfish.client.PufferfishWeatherRenderer::computeFogColor);
        NeoForge.EVENT_BUS.addListener(org.glavo.mcmod.pufferfish.client.PufferfishWeatherRenderer::renderFog);
        if (ModList.get().isLoaded("create")) {
            CreateClientIntegration.register(bus);
        }
        bus.addListener(this::registerSprites);
        bus.addListener((net.neoforged.neoforge.client.event.RegisterParticleProvidersEvent event) ->
                event.registerSpecial(PufferfishEffects.CURSE_APPEARANCE.get(),
                        (options, level, x, y, z, dx, dy, dz) -> new org.glavo.mcmod.pufferfish.client.PufferfishCurseParticle(level, x, y, z, options.getItem())));
        bus.addListener(this::clientSetup);
        bus.addListener(this::registerModels);
        bus.addListener(EventPriority.LOWEST, this::wrapModels);
        bus.addListener(this::registerReloadListeners);
        bus.addListener(this::registerRenderers);
        bus.addListener((EntityRenderersEvent.AddLayers event) -> {
            var golemRenderer = event.getRenderer(net.minecraft.world.entity.EntityType.IRON_GOLEM);
            if (golemRenderer instanceof net.minecraft.client.renderer.entity.IronGolemRenderer ironGolemRenderer) {
                ironGolemRenderer.addLayer(new org.glavo.mcmod.pufferfish.client.PufferfishGolemHeadLayer(ironGolemRenderer));
            }
            var renderer = event.getRenderer(net.minecraft.world.entity.EntityType.CAT);
            if (renderer instanceof net.minecraft.client.renderer.entity.CatRenderer catRenderer) {
                catRenderer.addLayer(new org.glavo.mcmod.pufferfish.client.PufferfishCatArmorLayer(catRenderer));
            }
        });
        bus.addListener(EventPriority.LOWEST, this::registerItemExtensions);
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, PufferfishGloveRenderer::renderHand);
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGH, org.glavo.mcmod.pufferfish.client.PufferfishRowingAnimation::renderHands);
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, org.glavo.mcmod.pufferfish.client.PufferfishFlailArmAnimation::renderHand);
        NeoForge.EVENT_BUS.addListener(org.glavo.mcmod.pufferfish.client.PufferfishFlailTether::beginFrame);
        NeoForge.EVENT_BUS.addListener(org.glavo.mcmod.pufferfish.client.PufferfishFlailInput::attack);
        PufferfishUmbrellaClientEvents.register();
        NeoForge.EVENT_BUS.addListener(org.glavo.mcmod.pufferfish.client.PufferfishChariotInput::tick);
        NeoForge.EVENT_BUS.addListener(org.glavo.mcmod.pufferfish.client.PufferfishBalloonInput::tick);
        NeoForge.EVENT_BUS.addListener(org.glavo.mcmod.pufferfish.client.PufferfishFlailTether::captureWorld);
        NeoForge.EVENT_BUS.addListener(org.glavo.mcmod.pufferfish.client.HeavyPufferfishVisuals::tick);
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, PufferfishTooltips::hideCreativeCategory);
        NeoForge.EVENT_BUS.addListener(PufferfishTooltips::details);
    }

    /// Returns the shared boat item renderer.
    private PufferfishBoatItemRenderer boatRenderer() {
        if (boatRenderer == null) boatRenderer = new PufferfishBoatItemRenderer();
        return boatRenderer;
    }

    /// Returns the shared shield item renderer.
    private PufferfishShieldRenderer shieldRenderer() {
        if (shieldRenderer == null) shieldRenderer = new PufferfishShieldRenderer();
        return shieldRenderer;
    }

    /// Registers the shield blocking property on the render thread.
    private void clientSetup(net.neoforged.fml.event.lifecycle.FMLClientSetupEvent event) {
        event.enqueueWork(() -> PufferfishShields.VARIANTS.values().forEach(item ->
                net.minecraft.client.renderer.item.ItemProperties.register(item.get(), ResourceLocation.withDefaultNamespace("blocking"),
                        (stack, level, entity, seed) -> entity != null && entity.isUsingItem() && entity.getUseItem() == stack ? 1 : 0)));
    }

    /// Shared by all canopy materials and recreated only on first use.
    private @Nullable PufferfishUmbrellaRenderer umbrellaRenderer;

    /// Defers construction until the client dispatchers exist.
    private PufferfishUmbrellaRenderer umbrellaRenderer() {
        if (umbrellaRenderer == null) umbrellaRenderer = new PufferfishUmbrellaRenderer();
        return umbrellaRenderer;
    }

    /// Creates the flail renderer on demand after the client dispatchers are initialized.
    private PufferfishFlailItemRenderer flailRenderer() {
        if (flailRenderer == null) flailRenderer = new PufferfishFlailItemRenderer();
        return flailRenderer;
    }

    /// Binds client renderers after the entity and block entity registries have frozen.
    private void registerRenderers(EntityRenderersEvent.RegisterRenderers event) {
        PufferfishMobs.VARIANTS.values().forEach(variant -> event.registerEntityRenderer(variant.entity().get(),
                org.glavo.mcmod.pufferfish.client.MaterialPufferfishRenderer::new));
        PufferfishBoats.VARIANTS.values().forEach(variant -> event.registerEntityRenderer(variant.entity().get(),
                org.glavo.mcmod.pufferfish.client.PufferfishBoatRenderer::new));
        event.registerEntityRenderer(PufferfishPlease.THROWN_PUFFERFISH.get(), ThrownItemRenderer::new);
        event.registerEntityRenderer(PufferfishPlease.FLAIL_HEAD.get(), PufferfishFlailHeadRenderer::new);
        event.registerEntityRenderer(PufferfishChariots.ENTITY.get(), org.glavo.mcmod.pufferfish.client.PufferfishChariotRenderer::new);
        event.registerEntityRenderer(PufferfishBalloons.ENTITY.get(), org.glavo.mcmod.pufferfish.client.PufferfishBalloonRenderer::new);
        event.registerEntityRenderer(org.glavo.mcmod.pufferfish.weather.PufferfishWeather.RAIN_PUFFERFISH.get(),
                org.glavo.mcmod.pufferfish.client.RainPufferfishRenderer::new);
        event.registerEntityRenderer(SovereignBlocks.LEVIATHAN.get(), PelagicLeviathanRenderer::new);
        event.registerBlockEntityRenderer(PufferfishBlocks.CONDUIT_ENTITY.get(), PufferfishConduitRenderer::new);
        event.registerBlockEntityRenderer(PufferfishBlocks.ANCIENT_PRISMARINE_ENTITY.get(),
                net.minecraft.client.renderer.blockentity.BrushableBlockRenderer::new);
        event.registerBlockEntityRenderer(PufferfishBlocks.PUMP_ENTITY.get(), org.glavo.mcmod.pufferfish.client.PufferfishPumpBlockRenderer::new);
        event.registerBlockEntityRenderer(PufferfishBlocks.PROCESSING_TABLE_ENTITY.get(), org.glavo.mcmod.pufferfish.client.FishProcessingTableRenderer::new);
        event.registerBlockEntityRenderer(PufferfishBlocks.PLACED_FISH_ENTITY.get(), org.glavo.mcmod.pufferfish.client.PlacedPufferfishRenderer::new);
    }

    /// Returns the shared lamp item renderer.
    private PufferfishLampItemRenderer lampRenderer() {
        if (lampRenderer == null) lampRenderer = new PufferfishLampItemRenderer();
        return lampRenderer;
    }

    /// Binds item extensions to their registered variants.
    private void registerItemExtensions(RegisterClientExtensionsEvent event) {
        registerItemRenderer(event, deflatedFishRenderer(), net.minecraft.core.registries.BuiltInRegistries.ITEM.stream()
                .filter(item -> PufferfishItems.isPufferfish(item.getDefaultInstance()))
                .toArray(net.minecraft.world.item.Item[]::new));
        registerItemRenderer(event, new org.glavo.mcmod.pufferfish.client.PufferfishPumpRenderer(), PufferfishItems.PUMP.get());
        registerItemRenderer(event, lampRenderer(), PufferfishLamps.VARIANTS.values().stream()
                .map(variant -> variant.block().get().asItem()).toArray(net.minecraft.world.item.Item[]::new));
        registerItemRenderer(event, new org.glavo.mcmod.pufferfish.client.PufferfishChariotItemRenderer(), PufferfishChariots.ITEM.get());
        registerItemRenderer(event, boatRenderer(), PufferfishBoats.VARIANTS.values().stream().map(variant -> variant.item().get()).toArray(net.minecraft.world.item.Item[]::new));
        registerItemRenderer(event, PufferfishConduitRenderer.itemExtensions(), PufferfishBlocks.CONDUIT.get().asItem(),
                PufferfishBlocks.ANCIENT_CONDUIT.get().asItem());
        registerItemRenderer(event, shieldRenderer(), PufferfishShields.VARIANTS.values().stream().map(holder -> holder.get()).toArray(net.minecraft.world.item.Item[]::new));
        registerItemRenderer(event, umbrellaRenderer(), PufferfishUmbrellas.VARIANTS.values().stream()
                .map(item -> item.get()).toArray(net.minecraft.world.item.Item[]::new));
        registerItemRenderer(event, flailRenderer(), PufferfishItems.FLAIL_VARIANTS.stream().map(item -> item.get()).toArray(net.minecraft.world.item.Item[]::new));
    }

    /// Preserves item extensions already supplied by another mod.
    private static void registerItemRenderer(RegisterClientExtensionsEvent event,
            net.neoforged.neoforge.client.extensions.common.IClientItemExtensions extensions, net.minecraft.world.item.Item... items) {
        for (var item : items) {
            if (!event.isItemRegistered(item)) event.registerItem(extensions, item);
        }
    }

    /// Returns the shared item renderer for worn fish.
    private DeflatedPufferfishItemRenderer deflatedFishRenderer() {
        if (deflatedFishRenderer == null) deflatedFishRenderer = new DeflatedPufferfishItemRenderer();
        return deflatedFishRenderer;
    }

    /// Registers the atlas sources for generated sprites.
    private void registerSprites(RegisterSpriteSourceTypesEvent event) {
        event.register(PufferfishPlease.id("ancient_prismarine"), org.glavo.mcmod.pufferfish.client.AncientPrismarineSpriteSource.TYPE);
        event.register(PufferfishPlease.id("dyed_pufferfish"), PufferfishSpriteSource.TYPE);
        event.register(PufferfishPlease.id("pufferfish_effects"), org.glavo.mcmod.pufferfish.client.PufferfishEffectSpriteSource.TYPE);
    }

    /// Includes standalone steamer and dyed fish models in the next bake.
    private void registerModels(ModelEvent.RegisterAdditional event) {
        event.register(ModelResourceLocation.standalone(PufferfishPlease.id("item/raw_pufferfish_baozi_steamer")));
        event.register(ModelResourceLocation.standalone(PufferfishPlease.id("item/pufferfish_baozi_steamer")));
        for (DyeColor color : DyeColor.values()) {
            event.register(ModelResourceLocation.standalone(PufferfishTextures.item(color, false)));
            event.register(ModelResourceLocation.standalone(PufferfishTextures.item(color, true)));
        }
    }

    /// Refreshes render resources and discards stale animation samples on reload.
    private void registerReloadListeners(RegisterClientReloadListenersEvent event) {
        event.registerReloadListener(deflatedFishRenderer());
        event.registerReloadListener(boatRenderer());
        event.registerReloadListener(new PufferfishTextures());
        event.registerReloadListener(new org.glavo.mcmod.pufferfish.client.PufferfishBoatTextures());
        event.registerReloadListener(new org.glavo.mcmod.pufferfish.client.PufferfishArmorTextures());
        event.registerReloadListener(flailRenderer());
        event.registerReloadListener(umbrellaRenderer());
        event.registerReloadListener(lampRenderer());
        event.registerReloadListener(shieldRenderer());
        event.registerReloadListener((net.minecraft.server.packs.resources.ResourceManagerReloadListener) manager -> {
            PufferfishGloveRenderer.reset();
            PelagicShoalEffects.resetResources();
        });
    }

    /// Wraps baked inventory models for dye and wear variants.
    private void wrapModels(ModelEvent.ModifyBakingResult event) {
        for (boolean bucket : new boolean[] {false, true}) {
            var id = new ModelResourceLocation(ResourceLocation.withDefaultNamespace(bucket ? "pufferfish_bucket" : "pufferfish"), "inventory");
            var models = new EnumMap<DyeColor, BakedModel>(DyeColor.class);
            for (DyeColor color : DyeColor.values()) {
                models.put(color, event.getModels().get(ModelResourceLocation.standalone(PufferfishTextures.item(color, bucket))));
            }
            event.getModels().computeIfPresent(id, (key, original) -> new PufferfishItemModel(original, models));
        }
        net.minecraft.core.registries.BuiltInRegistries.ITEM.forEach(item -> {
            if (!PufferfishItems.isPufferfish(item.getDefaultInstance())) return;
            var id = new ModelResourceLocation(net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(item), "inventory");
            event.getModels().computeIfPresent(id, (key, original) -> new org.glavo.mcmod.pufferfish.client.PufferfishWearModel(original));
        });
    }
}
