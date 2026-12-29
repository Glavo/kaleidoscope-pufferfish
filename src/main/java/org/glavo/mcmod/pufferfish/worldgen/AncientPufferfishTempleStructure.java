// Copyright (c) 2026 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish.worldgen;

import static org.glavo.mcmod.pufferfish.worldgen.AncientPufferfishTemplePiece.FOUNDATION;
import static org.glavo.mcmod.pufferfish.worldgen.AncientPufferfishTemplePiece.HEIGHT;
import static org.glavo.mcmod.pufferfish.worldgen.AncientPufferfishTemplePiece.RADIUS;

import com.mojang.serialization.MapCodec;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.QuartPos;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureType;
import org.jetbrains.annotations.NotNullByDefault;

/// A deep ocean sanctuary with a submerged crown and a clear approach from one of four sides.
@NotNullByDefault
public final class AncientPufferfishTempleStructure extends Structure {
    /// Uses standard structure settings so data packs can select eligible biomes.
    public static final MapCodec<AncientPufferfishTempleStructure> CODEC = simpleCodec(AncientPufferfishTempleStructure::new);

    /// Maximum depth of the cut into the seabed beneath the side galleries.
    private static final int MAX_CUT = 9;

    /// The approach may be recessed, but must open onto the sea at the height of the main terrace.
    private static final int ENTRANCE_CUT = 4;

    /// Creates a temple from its data pack settings.
    private AncientPufferfishTempleStructure(StructureSettings settings) {
        super(settings);
    }

    /// Fits the foundation and roof into the common water column across a five-by-five grid.
    @Override
    protected Optional<GenerationStub> findGenerationPoint(GenerationContext context) {
        int x = context.chunkPos().getMiddleBlockX();
        int z = context.chunkPos().getMiddleBlockZ();
        var generator = context.chunkGenerator();
        var height = context.heightAccessor();
        // Most placement candidates are inland. Avoid sampling 25 terrain columns there.
        var biome = context.biomeSource().getNoiseBiome(QuartPos.fromBlock(x), QuartPos.fromBlock(generator.getSeaLevel()),
                QuartPos.fromBlock(z), context.randomState().sampler());
        if (!context.validBiome().test(biome)) return Optional.empty();

        int minFloor = height.getMinBuildHeight() + FOUNDATION;
        int maxFloor = height.getMaxBuildHeight() - HEIGHT - 2;
        int highestBed = height.getMinBuildHeight();
        long seed = context.random().nextLong();
        var entrance = new BlockPos(0, 0, -RADIUS).rotate(AncientPufferfishTemplePiece.orientation(seed));
        for (int dx = -RADIUS; dx <= RADIUS; dx += RADIUS / 2) {
            for (int dz = -RADIUS; dz <= RADIUS; dz += RADIUS / 2) {
                var column = generator.getBaseColumn(x + dx, z + dz, height, context.randomState());
                int y = height.getMaxBuildHeight() - 1;
                while (y >= height.getMinBuildHeight() && column.getBlock(y).isAir()) y--;
                // Leave a full water layer above the highest ornament, even in custom seas.
                maxFloor = Math.min(maxFloor, y - HEIGHT - 1);
                while (y >= height.getMinBuildHeight() && column.getBlock(y).getFluidState().is(FluidTags.WATER)) y--;
                if (y < height.getMinBuildHeight() || !Heightmap.Types.OCEAN_FLOOR_WG.isOpaque().test(column.getBlock(y))) {
                    return Optional.empty();
                }

                highestBed = Math.max(highestBed, y);
                int cut = dx == entrance.getX() && dz == entrance.getZ() ? ENTRANCE_CUT : MAX_CUT;
                minFloor = Math.max(minFloor, y - cut);
                maxFloor = Math.min(maxFloor, y + FOUNDATION);
                if (minFloor > maxFloor) return Optional.empty();
            }
        }

        var floor = new BlockPos(x, Math.clamp(highestBed, minFloor, maxFloor), z);
        return Optional.of(new GenerationStub(floor, builder -> builder.addPiece(new AncientPufferfishTemplePiece(floor, seed))));
    }

    /// Identifies the registered temple codec.
    @Override
    public StructureType<?> type() {
        return PufferfishRuins.TEMPLE_TYPE.get();
    }
}
