// Copyright (c) 2026 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish.shoal;

import com.mojang.serialization.MapCodec;
import net.minecraft.ChatFormatting;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.ItemTooltipEvent;
import net.neoforged.neoforge.registries.DeferredRegister;
import org.glavo.mcmod.pufferfish.PufferfishItems;
import org.glavo.mcmod.pufferfish.PufferfishPlease;
import org.jetbrains.annotations.NotNullByDefault;

/// Registers the Pelagic Shoal and keeps its currents and transplanted corals in phase.
@NotNullByDefault
public final class PelagicShoal {
    /// The shared destination of all restored moon gates.
    public static final ResourceKey<Level> LEVEL = ResourceKey.create(Registries.DIMENSION, PufferfishPlease.id("pelagic_shoal"));
    /// First dry level above the lower ocean.
    public static final int SEA_LEVEL = 128;
    /// Total vertical build height of the Pelagic Shoal.
    public static final int WORLD_HEIGHT = 384;
    /// Elevation of the high cloud deck above the main sky basin.
    public static final float CLOUD_HEIGHT = 272.0F;
    /// World X coordinate of the grand arrival halo center.
    public static final int HALO_CENTER_X = 8;
    /// World Y coordinate of the grand arrival halo center.
    public static final int HALO_CENTER_Y = 114;
    /// World Z coordinate of the grand arrival halo center.
    public static final int HALO_CENTER_Z = 45;
    /// Nominal radius of the grand arrival bronze halo in blocks.
    public static final int HALO_RADIUS = 60;
    /// World X center of the main sky basin waterfall impact zone.
    public static final int WATERFALL_X = 56;
    /// World Z center of the main sky basin waterfall impact zone.
    public static final int WATERFALL_Z = 33;
    /// World Y elevation of the main sky basin water surface.
    public static final int SKY_POOL_SURFACE = 231;
    /// World X center of the giant bubble plume flanking the Crown Reef.
    public static final int PLUME_X = 42;
    /// World Z center of the giant bubble plume flanking the Crown Reef.
    public static final int PLUME_Z = 16;

    /// Registers the dimension codecs, interactions, and blocks before the registries freeze.
    public static void register(IEventBus bus) {
        DeferredRegister<MapCodec<? extends ChunkGenerator>> generators =
                DeferredRegister.create(Registries.CHUNK_GENERATOR, PufferfishPlease.MODID);
        DeferredRegister<MapCodec<? extends BiomeSource>> sources =
                DeferredRegister.create(Registries.BIOME_SOURCE, PufferfishPlease.MODID);
        generators.register("pelagic_shoal", () -> ShoalGenerator.MAP_CODEC);
        sources.register("pelagic_shoal", () -> ShoalBiomes.MAP_CODEC);
        generators.register(bus);
        sources.register(bus);
        TidalBlocks.register(bus);
        SovereignBlocks.register(bus);
        ShoalGate.register(bus);
        NeoForge.EVENT_BUS.addListener(ShoalCurrents::tick);
        NeoForge.EVENT_BUS.addListener(PelagicShoal::pearlHint);
    }

    /// Returns -1 for descent, 1 for ascent, and 0 during either six-second pause.
    public static int tide(long gameTime) {
        int phase = Math.floorMod(gameTime, 1200);
        if (phase < 480) return -1;
        if (phase < 600 || phase >= 1080) return 0;
        return 1;
    }

    /// Explains the key at the point where the player excavates it.
    private static void pearlHint(ItemTooltipEvent event) {
        if (event.getItemStack().is(PufferfishItems.ANCIENT_PEARL)) {
            event.getToolTip().add(Component.translatable("item.pufferfish_please.ancient_pufferfish_pearl.hint")
                    .withStyle(ChatFormatting.AQUA));
        }
    }

    /// Static entry points only.
    private PelagicShoal() {}
}
