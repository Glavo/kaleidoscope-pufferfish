// Copyright (c) 2026 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish.shoal;

import com.mojang.serialization.MapCodec;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.NoiseColumn;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.biome.BiomeManager;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.chunk.ChunkGeneratorStructureState;
import net.minecraft.world.level.levelgen.GenerationStep;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.blending.Blender;
import net.minecraft.world.level.levelgen.structure.StructureSet;
import org.jetbrains.annotations.NotNullByDefault;

/// Builds the two water levels before adding reef life and the fixed arrival landmarks.
@NotNullByDefault
final class ShoalGenerator extends ChunkGenerator {
    /// Dimension generator settings saved with each world.
    static final MapCodec<ShoalGenerator> MAP_CODEC = BiomeSource.CODEC.fieldOf("biome_source")
            .xmap(ShoalGenerator::new, ShoalGenerator::getBiomeSource);

    /// Uses the supplied biome source for natural spawns and structure filtering.
    private ShoalGenerator(BiomeSource source) {
        super(source);
    }

    /// Binds the terrain sampler before any background generation starts.
    @Override
    public ChunkGeneratorStructureState createState(HolderLookup<StructureSet> sets, RandomState random, long seed) {
        if (biomeSource instanceof ShoalBiomes regions) regions.bind(random);
        return super.createState(sets, random, seed);
    }

    /// Returns the registered generator codec.
    @Override
    protected MapCodec<ShoalGenerator> codec() {
        return MAP_CODEC;
    }

    /// Fills only the requested chunk and publishes both world-generation heightmaps.
    @Override
    public CompletableFuture<ChunkAccess> fillFromNoise(Blender blender, RandomState random,
                                                       StructureManager structures, ChunkAccess chunk) {
        var ocean = chunk.getOrCreateHeightmapUnprimed(Heightmap.Types.OCEAN_FLOOR_WG);
        var surface = chunk.getOrCreateHeightmapUnprimed(Heightmap.Types.WORLD_SURFACE_WG);
        var pos = new BlockPos.MutableBlockPos();
        for (int dx = 0; dx < 16; dx++) for (int dz = 0; dz < 16; dz++) {
            int x = chunk.getPos().getBlockX(dx), z = chunk.getPos().getBlockZ(dz);
            var column = getBaseColumn(x, z, chunk, random);
            for (int y = 0; y < getGenDepth(); y++) {
                var state = column.getBlock(y);
                if (state.isAir()) continue;
                chunk.setBlockState(pos.set(x, y, z), state, false);
                ocean.update(dx, y, dz, state);
                surface.update(dx, y, dz, state);
            }
        }
        return CompletableFuture.completedFuture(chunk);
    }

    /// Keeps base-height queries consistent with sky pools as well as the seabed.
    @Override
    public int getBaseHeight(int x, int z, Heightmap.Types type, LevelHeightAccessor level, RandomState random) {
        var column = getBaseColumn(x, z, level, random);
        for (int y = getGenDepth() - 1; y >= 0; y--) {
            if (type.isOpaque().test(column.getBlock(y))) return y + 1;
        }
        return getMinY();
    }

    /// Samples a full undecorated terrain column.
    @Override
    public NoiseColumn getBaseColumn(int x, int z, LevelHeightAccessor height, RandomState random) {
        return ShoalTerrain.column(random, x, z);
    }

    /// Adds local geology and landmarks after the normal data pack feature pass.
    @Override
    public void applyBiomeDecoration(WorldGenLevel level, ChunkAccess chunk, StructureManager structures) {
        super.applyBiomeDecoration(level, chunk, structures);
        ShoalFeatures.decorate(level, chunk.getPos());
        CrownReef.decorate(level, chunk.getPos());
        SovereignCitadel.decorate(level, chunk.getPos());
        SkyArchipelago.decorate(level, chunk.getPos());
        ShoalMonuments.decorate(level, chunk.getPos());
    }

    /// Surface materials are already included in the base column.
    @Override
    public void buildSurface(WorldGenRegion level, StructureManager structures, RandomState random, ChunkAccess chunk) {}

    /// Leaves the enclosed air pockets and pool walls intact.
    @Override
    public void applyCarvers(WorldGenRegion region, long seed, RandomState random, BiomeManager manager,
                             StructureManager structures, ChunkAccess chunk, GenerationStep.Carving step) {}

    /// Populations follow the biome spawn lists at runtime.
    @Override
    public void spawnOriginalMobs(WorldGenRegion region) {}

    /// Height of the dimension in blocks.
    @Override
    public int getGenDepth() {
        return PelagicShoal.WORLD_HEIGHT;
    }

    /// First dry level of the lower ocean.
    @Override
    public int getSeaLevel() {
        return 128;
    }

    /// Elevation of the bedrock layer.
    @Override
    public int getMinY() {
        return 0;
    }

    /// Reports the seabed elevation in debug views.
    @Override
    public void addDebugScreenInfo(List<String> info, RandomState random, BlockPos pos) {
        info.add("Seabed: " + ShoalTerrain.floor(random, pos.getX(), pos.getZ()));
    }
}
