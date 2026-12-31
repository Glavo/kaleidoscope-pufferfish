// Copyright (c) 2026 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish.genetics;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.BiomeTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import org.glavo.mcmod.pufferfish.shoal.PelagicShoal;
import org.glavo.mcmod.pufferfish.shoal.ShoalBiomes;
import org.glavo.mcmod.pufferfish.weather.PufferfishWeather;
import org.glavo.mcmod.pufferfish.weather.PufferfishWeatherType;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;

/// Biome- and weather-weighted natural gene sampling for wild pufferfish spawns and mutations.
@NotNullByDefault
final class PufferfishWildGenetics {
    /// Static wild genetics sampler only.
    private PufferfishWildGenetics() {}

    /// Samples sparse natural grade-I genes biased by dimension, biome and active custom weather.
    static PufferfishGenes rollNaturalGenes(Level level, BlockPos pos, RandomSource random) {
        double baseChance = level.dimension() == PelagicShoal.LEVEL
                ? PufferfishGeneticsConfig.value(PufferfishGeneticsConfig.NATURAL_GENE_CHANCE_PELAGIC)
                : PufferfishGeneticsConfig.value(PufferfishGeneticsConfig.NATURAL_GENE_CHANCE_OVERWORLD);
        double chance = Math.min(0.85, baseChance * PufferfishWeather.naturalTraitMultiplier(level));
        if (random.nextDouble() >= chance) return PufferfishGenes.DEFAULT;

        var body = rollNaturalBody(level, pos, random);
        var result = PufferfishGenes.DEFAULT.withBody(body);
        if (body == PufferfishBodyGene.NORMAL || random.nextDouble() < 0.70) {
            @Nullable var primary = rollTraitForEnvironment(level, pos, random, List.of());
            if (primary != null) {
                result = result.withTrait(primary, 1);
                if (random.nextDouble() < 0.35) {
                    @Nullable var recessive = rollTraitForEnvironment(level, pos, random, List.of(primary));
                    if (recessive != null) result = result.withRecessive(recessive, false);
                }
            }
        }
        return result;
    }

    /// Samples natural body size, keeping colossal fish very rare (~6% of mutated spawns).
    private static PufferfishBodyGene rollNaturalBody(Level level, BlockPos pos, RandomSource random) {
        var weather = PufferfishWeather.activeType(level);
        int stormBoost = (weather == PufferfishWeatherType.PUFFERFISH_RAIN || weather == PufferfishWeatherType.ABYSSAL_SQUALL) ? 2 : 1;
        var biomeKey = level.getBiome(pos).unwrapKey().map(k -> k.location().getPath()).orElse("");
        boolean deep = level.getBiome(pos).is(BiomeTags.IS_DEEP_OCEAN)
                || biomeKey.contains("trench") || biomeKey.contains("abyss") || biomeKey.contains("vent");
        int wColossal = (deep ? 10 : 6) * stormBoost;
        int wLarge = deep ? 32 : 24;
        int wSmall = deep ? 12 : 26;
        int wPygmy = deep ? 4 : 8;
        int wNormal = 36;
        int total = wColossal + wLarge + wSmall + wPygmy + wNormal;
        int roll = random.nextInt(total);
        if ((roll -= wColossal) < 0) return PufferfishBodyGene.COLOSSAL;
        if ((roll -= wLarge) < 0) return PufferfishBodyGene.LARGE;
        if ((roll -= wSmall) < 0) return PufferfishBodyGene.SMALL;
        if ((roll -= wPygmy) < 0) return PufferfishBodyGene.PYGMY;
        return PufferfishBodyGene.NORMAL;
    }

    /// Picks a single environmental trait weighted by biome and active custom weather.
    @Nullable
    static PufferfishTrait rollTraitForEnvironment(Level level, BlockPos pos, RandomSource random,
                                                   List<PufferfishTrait> excluded) {
        var weights = new EnumMap<PufferfishTrait, Integer>(PufferfishTrait.class);
        for (var trait : PufferfishTrait.values()) weights.put(trait, 1);
        var biome = level.getBiome(pos);
        String biomeName = biome.unwrapKey().map(k -> k.location().getPath()).orElse("");
        if (biomeName.equals(ShoalBiomes.MIRROR_SEA) || biomeName.equals(ShoalBiomes.STARLIGHT_PELAGIA)) {
            weights.merge(PufferfishTrait.BUOYANT, 3, Integer::sum);
            weights.merge(PufferfishTrait.LUMINOUS, 3, Integer::sum);
            weights.merge(PufferfishTrait.LUCKY, 2, Integer::sum);
        } else if (biomeName.contains("trench") || biomeName.contains("abyss") || biomeName.contains("vent")) {
            weights.merge(PufferfishTrait.LUMINOUS, 2, Integer::sum);
            weights.merge(PufferfishTrait.VENOMOUS, 3, Integer::sum);
            weights.merge(PufferfishTrait.THICK_SKINNED, 3, Integer::sum);
        } else if (biome.is(BiomeTags.IS_DEEP_OCEAN)) {
            weights.merge(PufferfishTrait.THICK_SKINNED, 3, Integer::sum);
            weights.merge(PufferfishTrait.LUMINOUS, 2, Integer::sum);
        } else {
            weights.merge(PufferfishTrait.SWIFT, 2, Integer::sum);
            weights.merge(PufferfishTrait.PLUMP, 2, Integer::sum);
            weights.merge(PufferfishTrait.LUCKY, 2, Integer::sum);
        }
        var weather = PufferfishWeather.activeType(level);
        if (weather == PufferfishWeatherType.PUFFERFISH_RAIN || weather == PufferfishWeatherType.ABYSSAL_SQUALL) {
            weights.computeIfPresent(PufferfishTrait.VOLATILE, (k, v) -> v * 2);
            weights.computeIfPresent(PufferfishTrait.BUOYANT, (k, v) -> v * 2);
        } else if (weather == PufferfishWeatherType.STARLIGHT_TIDE) {
            weights.computeIfPresent(PufferfishTrait.LUMINOUS, (k, v) -> v * 2);
            weights.computeIfPresent(PufferfishTrait.LUCKY, (k, v) -> v * 2);
        }
        return pickWeightedExcluding(weights, excluded, random);
    }

    /// Samples one weighted trait absent from the excluded list.
    @Nullable
    private static PufferfishTrait pickWeightedExcluding(Map<PufferfishTrait, Integer> pool,
                                                         List<PufferfishTrait> excluded, RandomSource random) {
        int total = 0;
        for (var entry : pool.entrySet()) {
            if (!excluded.contains(entry.getKey())) total += entry.getValue();
        }
        if (total <= 0) return null;
        int roll = random.nextInt(total);
        for (var entry : pool.entrySet()) {
            if (excluded.contains(entry.getKey())) continue;
            roll -= entry.getValue();
            if (roll < 0) return entry.getKey();
        }
        return null;
    }
}
