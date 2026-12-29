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
