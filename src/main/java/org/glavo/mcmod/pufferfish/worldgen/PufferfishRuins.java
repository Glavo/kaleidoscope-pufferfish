// Copyright (c) 2026 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish.worldgen;

import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.levelgen.structure.StructureType;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceType;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureProcessorType;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import org.glavo.mcmod.pufferfish.PufferfishPlease;

public final class PufferfishRuins {
    /// Data-pack processors used by the submerged monuments.
    private static final DeferredRegister<StructureProcessorType<?>> PROCESSORS =
            DeferredRegister.create(Registries.STRUCTURE_PROCESSOR, PufferfishPlease.MODID);
    /// Applies deterministic patina and waterlogging when placing marine modules.
    static final DeferredHolder<StructureProcessorType<?>, StructureProcessorType<MarineWeatheringProcessor>> WEATHERING =
            PROCESSORS.register("marine_weathering", () -> () -> MarineWeatheringProcessor.CODEC);
    private static final DeferredRegister<StructureType<?>> STRUCTURES = DeferredRegister.create(Registries.STRUCTURE_TYPE, PufferfishPlease.MODID);
    private static final DeferredRegister<StructurePieceType> PIECES = DeferredRegister.create(Registries.STRUCTURE_PIECE, PufferfishPlease.MODID);
    public static final DeferredHolder<StructureType<?>, StructureType<PufferfishRuinStructure>> TYPE =
            STRUCTURES.register("pufferfish_ruin", () -> () -> PufferfishRuinStructure.CODEC);
    public static final DeferredHolder<StructurePieceType, StructurePieceType> PIECE =
            PIECES.register("pufferfish_ruin", () -> (StructurePieceType.ContextlessType) PufferfishRuinPiece::new);
    /// Deep ocean temple placement independent of the small altar variants.
    public static final DeferredHolder<StructureType<?>, StructureType<AncientPufferfishTempleStructure>> TEMPLE_TYPE =
            STRUCTURES.register("ancient_pufferfish_temple", () -> () -> AncientPufferfishTempleStructure.CODEC);
    /// Restores partially generated temples from their saved piece data.
    public static final DeferredHolder<StructurePieceType, StructurePieceType> TEMPLE_PIECE =
            PIECES.register("ancient_pufferfish_temple", () -> (StructurePieceType.ContextlessType) AncientPufferfishTemplePiece::new);

    private PufferfishRuins() {}

    public static void register(IEventBus bus) {
        STRUCTURES.register(bus);
        PIECES.register(bus);
        PROCESSORS.register(bus);
    }
}
