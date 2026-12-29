// Copyright (c) 2026 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish;

import java.util.List;
import java.util.Optional;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.biome.MultiNoiseBiomeSource;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.FlatLevelSource;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.flat.FlatLayerInfo;
import net.minecraft.world.level.levelgen.flat.FlatLevelGeneratorSettings;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceSerializationContext;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadStructurePlacement;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import org.glavo.mcmod.pufferfish.worldgen.AncientPufferfishTemplePiece;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;

/// Checks temple placement and persistence independently of the smaller ruin variants.
@NotNullByDefault
@GameTestHolder(PufferfishPlease.MODID)
@PrefixGameTestTemplate(false)
public final class AncientPufferfishTempleStructureGameTests {
    /// Fixed seed for the placement grid, terrain, and saved start.
    private static final long SEED = 74392L;

    /// Only static GameTests are registered.
    private AncientPufferfishTempleStructureGameTests() {}

    /// Resolves the structure through the loaded data pack.
    private static Structure temple(GameTestHelper helper) {
        return helper.getLevel().registryAccess().registryOrThrow(Registries.STRUCTURE)
                .getOrThrow(ResourceKey.create(Registries.STRUCTURE, PufferfishPlease.id("ancient_pufferfish_temple")));
    }

    /// Generates a candidate over a level seabed with a known water depth.
    private static StructureStart generate(GameTestHelper helper, ResourceKey<Biome> biome, int depth) {
        var level = helper.getLevel();
        var settings = new FlatLevelGeneratorSettings(Optional.empty(),
                level.registryAccess().registryOrThrow(Registries.BIOME).getHolderOrThrow(biome), List.of());
        settings.getLayersInfo().add(new FlatLayerInfo(80, Blocks.STONE));
        if (depth > 0) settings.getLayersInfo().add(new FlatLayerInfo(depth, Blocks.WATER));
        settings.updateLayers();
        var generator = new FlatLevelSource(settings);
        var temple = temple(helper);
        return temple.generate(level.registryAccess(), generator, generator.getBiomeSource(), level.getChunkSource().randomState(),
                level.getServer().getStructureManager(), SEED, new ChunkPos(-2, 1), 0, level, temple.biomes()::contains);
    }

    /// Requires a deep ocean with water above the roof and preserves the start after saving.
    @GameTest(template = "empty")
    public static void templeRequiresDeepWaterAndSurvivesReload(GameTestHelper helper) {
        int height = AncientPufferfishTemplePiece.HEIGHT;
        var start = generate(helper, Biomes.DEEP_OCEAN, height + 1);
        helper.assertTrue(start.isValid() && start.getPieces().size() == 1
                && start.getPieces().getFirst() instanceof AncientPufferfishTemplePiece, "Deep water rejected the temple");
        var recessed = generate(helper, Biomes.DEEP_OCEAN, height - 3);
        helper.assertTrue(recessed.isValid() && recessed.getBoundingBox().maxY() == start.getBoundingBox().maxY() - 4,
                "Temple did not adapt to a higher ocean floor");
        helper.assertTrue(!generate(helper, Biomes.DEEP_OCEAN, height - 4).isValid(), "Temple buried the entrance");
        helper.assertTrue(!generate(helper, Biomes.DEEP_OCEAN, 0).isValid(), "Dry seabed accepted a temple");
        helper.assertTrue(!generate(helper, Biomes.OCEAN, height + 1).isValid(), "Ordinary ocean accepted a temple");

        var context = StructurePieceSerializationContext.fromLevel(helper.getLevel());
        var saved = start.createTag(context, start.getChunkPos());
        @Nullable var restored = StructureStart.loadStaticStart(context, saved, SEED);
        helper.assertTrue(restored != null && restored.isValid()
                && restored.getPieces().getFirst().createTag(context).equals(start.getPieces().getFirst().createTag(context)),
                "Temple piece data changed after loading");
        helper.succeed();
    }

    /// Verifies at least one actual grid candidate fits a seeded vanilla ocean.
    @GameTest(template = "empty", timeoutTicks = 200)
    public static void overworldTerrainProducesNaturalTempleStarts(GameTestHelper helper) {
        var level = helper.getLevel();
        var registries = level.registryAccess();
        var preset = ResourceKey.create(Registries.MULTI_NOISE_BIOME_SOURCE_PARAMETER_LIST, ResourceLocation.withDefaultNamespace("overworld"));
        var biomes = MultiNoiseBiomeSource.createFromPreset(registries.lookupOrThrow(Registries.MULTI_NOISE_BIOME_SOURCE_PARAMETER_LIST).getOrThrow(preset));
        var settings = registries.lookupOrThrow(Registries.NOISE_SETTINGS).getOrThrow(NoiseGeneratorSettings.OVERWORLD);
        var generator = new NoiseBasedChunkGenerator(biomes, settings);
        var noise = RandomState.create(settings.value(), registries.lookupOrThrow(Registries.NOISE), SEED);
        var state = generator.createState(registries.lookupOrThrow(Registries.STRUCTURE_SET), noise, SEED);
        var set = registries.registryOrThrow(Registries.STRUCTURE_SET)
                .getOrThrow(ResourceKey.create(Registries.STRUCTURE_SET, PufferfishPlease.id("ancient_pufferfish_temples")));
        var placement = (RandomSpreadStructurePlacement) set.placement();
        var temple = temple(helper);
        for (int x = -8; x <= 8; x++) for (int z = -8; z <= 8; z++) {
            var chunk = placement.getPotentialStructureChunk(SEED, x * placement.spacing(), z * placement.spacing());
            if (!placement.isStructureChunk(state, chunk.x, chunk.z)) continue;
            var start = temple.generate(registries, generator, biomes, noise, level.getServer().getStructureManager(),
                    SEED, chunk, 0, level, temple.biomes()::contains);
            if (!start.isValid()) continue;
            helper.assertTrue(start.getBoundingBox().maxY() < generator.getSeaLevel() - 1, "Temple crown breached the ocean surface");
            helper.succeed();
            return;
        }
        helper.fail("No natural temple start found in the seeded ocean sample");
    }
}
