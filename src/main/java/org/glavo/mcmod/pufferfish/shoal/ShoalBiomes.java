// Copyright (c) 2026 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish.shoal;

import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.Map;
import java.util.stream.Stream;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderGetter;
import net.minecraft.core.QuartPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.RegistryOps;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.levelgen.RandomState;
import org.glavo.mcmod.pufferfish.PufferfishPlease;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/// Samples the same seeded shelves as the terrain, with a separate biome for the sky pools.
@NotNullByDefault
public final class ShoalBiomes extends BiomeSource {
    /// Resolves the required biome holders in the world's data pack registry.
    static final MapCodec<ShoalBiomes> MAP_CODEC = RecordCodecBuilder.mapCodec(instance ->
            instance.group(RegistryOps.retrieveGetter(Registries.BIOME)).apply(instance, ShoalBiomes::new));

    /// Biome path constants shared across terrain, ecology, rendering and genetics.
    public static final String LUMINOUS_SHOALS = "luminous_shoals";
    /// Emerald kelp forest region path.
    public static final String EMERALD_KELP_FOREST = "emerald_kelp_forest";
    /// Crushing abyss region path.
    public static final String CRUSHING_ABYSS = "crushing_abyss";
    /// Ossuary region path.
    public static final String OSSUARY = "ossuary";
    /// Obsidian vents region path.
    public static final String OBSIDIAN_VENTS = "obsidian_vents";
    /// High-altitude Starlight Pelagia region path.
    public static final String STARLIGHT_PELAGIA = "starlight_pelagia";
    /// Mirror Sea region path.
    public static final String MIRROR_SEA = "mirror_sea";
    /// Silent Trench region path.
    public static final String SILENT_TRENCH = "silent_trench";

    /// Biomes keyed by resource path, including all possible locate targets.
    private final @Unmodifiable Map<String, Holder<Biome>> regions;

    /// Bound by the owning generator before the first chunk request.
    private volatile @Nullable RandomState random;

    /// Resolves each region once per world.
    private ShoalBiomes(HolderGetter<Biome> registry) {
        regions = Stream.of(LUMINOUS_SHOALS, EMERALD_KELP_FOREST, CRUSHING_ABYSS, OSSUARY,
                OBSIDIAN_VENTS, STARLIGHT_PELAGIA, MIRROR_SEA, SILENT_TRENCH).collect(java.util.stream.Collectors.toUnmodifiableMap(
                name -> name, name -> registry.getOrThrow(ResourceKey.create(Registries.BIOME, PufferfishPlease.id(name)))));
    }

    /// Non-noise generators receive an empty climate sampler, so use the level's noise cache directly.
    void bind(RandomState random) {
        this.random = random;
    }

    /// Returns the registered biome source codec.
    @Override
    protected MapCodec<ShoalBiomes> codec() {
        return MAP_CODEC;
    }

    /// Includes all biomes even before the generator receives the world seed.
    @Override
    protected Stream<Holder<Biome>> collectPossibleBiomes() {
        return regions.values().stream();
    }

    /// Converts quart coordinates to blocks before testing the reefs and the upper sea.
    @Override
    public Holder<Biome> getNoiseBiome(int x, int y, int z, Climate.Sampler sampler) {
        int bx = QuartPos.toBlock(x), by = QuartPos.toBlock(y), bz = QuartPos.toBlock(z);
        if (by >= 196 && SkyArchipelago.contains(ShoalTerrain.site(bx, bz), bx, bz)) return regions.get(STARLIGHT_PELAGIA);
        if (SovereignCitadel.reserved(bx, bz)) return regions.get(SILENT_TRENCH);
        @Nullable RandomState state = random;
        if (state == null) return regions.get(LUMINOUS_SHOALS);
        if (ShoalTerrain.reserved(bx, bz)) return regions.get(by < 96 ? CRUSHING_ABYSS : LUMINOUS_SHOALS);
        return regions.get(ShoalTerrain.region(state, bx, bz));
    }
}
