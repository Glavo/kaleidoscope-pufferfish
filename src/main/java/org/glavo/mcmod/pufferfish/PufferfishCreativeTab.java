// Copyright (c) 2026 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish;

import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.registries.DeferredRegister;
import org.glavo.mcmod.pufferfish.compat.cookery.CookeryFoodIntegration;
import org.glavo.mcmod.pufferfish.compat.create.CreateIntegration;
import org.glavo.mcmod.pufferfish.duel.PufferfishDuelRegistry;
import org.glavo.mcmod.pufferfish.shoal.SovereignBlocks;
import org.glavo.mcmod.pufferfish.shoal.TidalBlocks;
import org.glavo.mcmod.pufferfish.umbrella.PufferfishUmbrellas;
import org.jetbrains.annotations.NotNullByDefault;

/// Creative mode tab registration and vanilla Spawn Eggs tab population.
@NotNullByDefault
final class PufferfishCreativeTab {
    /// Deferred register owning the mod's creative mode tab.
    private static final DeferredRegister<CreativeModeTab> TABS =
            DeferredRegister.create(Registries.CREATIVE_MODE_TAB, PufferfishPlease.MODID);

    static {
        TABS.register("pufferfish", () -> CreativeModeTab.builder()
                .title(Component.translatable("itemGroup.pufferfish_please"))
                .icon(() -> new ItemStack(Items.PUFFERFISH))
                .displayItems((parameters, output) -> {
                    PufferfishVariant.ALL.stream().filter(variant -> variant != PufferfishVariant.NORMAL)
                            .forEach(variant -> output.accept(variant.fish()));
                    for (var color : PufferfishVariant.DYED.keySet()) {
                        output.accept(PufferfishColors.dye(new ItemStack(Items.PUFFERFISH_BUCKET), color));
                    }
                    PufferfishMobs.VARIANTS.values().forEach(variant -> output.accept(variant.bucket()));
                    PufferfishMobs.VARIANTS.values().forEach(variant -> output.accept(variant.egg()));
                    for (var color : PufferfishVariant.DYED.keySet()) {
                        output.accept(PufferfishMobs.dyedEgg(color));
                    }

                    output.accept(PufferfishItems.SASHIMI);
                    output.accept(PufferfishItems.RAW_BAOZI);
                    output.accept(PufferfishItems.BAOZI);
                    output.accept(PufferfishItems.BRAISED);
                    output.accept(PufferfishItems.BRAISED_RICE_BOWL);
                    output.accept(PufferfishItems.ZOSUI);
                    if (ModList.get().isLoaded("kaleidoscope_cookery")) {
                        output.accept(CookeryFoodIntegration.STARGAZY_PIE_ITEM);
                        if (ModList.get().isLoaded("kaleidoscope_chinesefood")) {
                            output.accept(PufferfishItems.SKIN_BROTH);
                            output.accept(CookeryFoodIntegration.ASPIC_ITEM);
                        }
                    }
                    output.accept(PufferfishItems.PUMP);
                    output.accept(PufferfishBlocks.PROCESSING_TABLE);
                    output.accept(PufferfishItems.UPGRADE_TEMPLATE);
                    output.accept(PufferfishItems.ANCIENT_PEARL);

                    output.accept(PufferfishItems.FLAIL);
                    for (var color : PufferfishVariant.DYED.keySet()) {
                        var flail = new ItemStack(PufferfishItems.FLAIL.get());
                        flail.set(PufferfishPlease.COLOR.get(), color);
                        output.accept(flail);
                    }
                    PufferfishItems.FLAIL_VARIANTS.stream().skip(1).forEach(output::accept);

                    PufferfishVariant.ALL.forEach(variant -> output.accept(variant.skin()));
                    PufferfishShields.VARIANTS.values().forEach(output::accept);
                    PufferfishUmbrellas.VARIANTS.values().forEach(output::accept);
                    PufferfishArmor.VARIANTS.values().forEach(output::accept);
                    PufferfishCatArmor.VARIANTS.values().forEach(output::accept);
                    PufferfishBoats.VARIANTS.values().forEach(variant -> output.accept(variant.item()));
                    output.accept(PufferfishChariots.ITEM);
                    output.accept(PufferfishBalloons.ITEM);
                    output.accept(PufferfishDuelRegistry.DUEL_FLAG);
                    output.accept(PufferfishDuelRegistry.DUEL_BELL_ITEM);

                    PufferfishLamps.VARIANTS.values().forEach(variant -> output.accept(variant.block().get()));
                    if (ModList.get().isLoaded("create")) {
                        output.accept(CreateIntegration.ENGINE_ITEM.get());
                    }
                    output.accept(PufferfishBlocks.CONDUIT);
                    output.accept(PufferfishBlocks.ANCIENT_CONDUIT);
                    output.accept(PufferfishBlocks.ANCIENT_PRISMARINE);
                    output.accept(PufferfishBlocks.SUSPICIOUS_ANCIENT_PRISMARINE);
                    output.accept(TidalBlocks.TIDE_FAN_CORAL);
                    output.accept(TidalBlocks.GILL_PLATE);
                    output.accept(TidalBlocks.TIDAL_GILL_BRICKS);
                    output.accept(SovereignBlocks.TROPHY);
                    output.accept(SovereignBlocks.PATTERN);
                }).build());
    }

    /// Static creative tab registration utility only.
    private PufferfishCreativeTab() {}

    /// Registers the mod creative tab and vanilla Spawn Eggs tab listener on the mod event bus.
    static void register(IEventBus bus) {
        TABS.register(bus);
        bus.addListener(PufferfishCreativeTab::addCreativeTabContents);
    }

    /// Appends all material pufferfish spawn eggs to the vanilla Spawn Eggs creative tab.
    private static void addCreativeTabContents(BuildCreativeModeTabContentsEvent event) {
        if (event.getTabKey() == CreativeModeTabs.SPAWN_EGGS) {
            PufferfishMobs.VARIANTS.values().forEach(variant -> event.accept(variant.egg()));
        }
    }
}
