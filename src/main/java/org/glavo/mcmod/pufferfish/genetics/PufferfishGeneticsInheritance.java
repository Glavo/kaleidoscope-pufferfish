// Copyright (c) 2026 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish.genetics;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import org.glavo.mcmod.pufferfish.weather.PufferfishWeather;
import org.glavo.mcmod.pufferfish.weather.PufferfishWeatherType;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;

/// Pure inheritance, exclusion arbitration, grade purification, and mutation logic for pufferfish breeding.
@NotNullByDefault
final class PufferfishGeneticsInheritance {
    /// Static inheritance calculator only.
    private PufferfishGeneticsInheritance() {}

    /// Computes child body size, resolved exclusion pairs, unlimited independent trait inheritance,
    /// homozygous grade-II purification, and heterozygous recessive/mutation assignment.
    static PufferfishGenes inheritGenes(PufferfishGenes a, PufferfishGenes b, boolean gourmet,
                                        RandomSource random, Level level, BlockPos pos) {
        var body = inheritBody(a, b, random);
        var poolA = buildPool(a);
        var poolB = buildPool(b);
        var combinedWeights = new EnumMap<PufferfishTrait, Integer>(PufferfishTrait.class);
        for (var entry : poolA.entrySet()) combinedWeights.merge(entry.getKey(), entry.getValue(), Integer::sum);
        for (var entry : poolB.entrySet()) combinedWeights.merge(entry.getKey(), entry.getValue(), Integer::sum);

        @Nullable PufferfishTrait lockA = a.lineageLocked() && a.highestPriorityTrait() != null
                ? a.highestPriorityTrait().trait() : null;
        @Nullable PufferfishTrait lockB = b.lineageLocked() && b.highestPriorityTrait() != null
                ? b.highestPriorityTrait().trait() : null;

        List<PufferfishTrait> displacedRivals = new ArrayList<>();
        // If two lineage-locked cores belong to the same exclusion group, break the tie 50/50 first.
        if (lockA != null && lockB != null && lockA.conflictsWith(lockB)) {
            if (random.nextBoolean()) {
                displacedRivals.add(lockB);
                lockB = null;
            } else {
                displacedRivals.add(lockA);
                lockA = null;
            }
        }

        // Resolve each mutually exclusive pair so opposing traits never co-express dominantly.
        List<PufferfishTrait> candidates = new ArrayList<>();
        for (var group : PufferfishTrait.ExclusionGroup.values()) {
            if (group == PufferfishTrait.ExclusionGroup.NONE) {
                for (var trait : PufferfishTrait.values()) {
                    if (trait.exclusionGroup() == PufferfishTrait.ExclusionGroup.NONE && combinedWeights.containsKey(trait)) {
                        candidates.add(trait);
                    }
                }
                continue;
            }
            @Nullable PufferfishTrait first = null;
            @Nullable PufferfishTrait second = null;
            for (var trait : PufferfishTrait.values()) {
                if (trait.exclusionGroup() != group) continue;
                if (first == null) first = trait;
                else second = trait;
            }
            boolean hasFirst = first != null && combinedWeights.containsKey(first);
            boolean hasSecond = second != null && combinedWeights.containsKey(second);
            if (!hasFirst && !hasSecond) continue;
            if (hasFirst && !hasSecond) {
                if (!displacedRivals.contains(first)) candidates.add(first);
                continue;
            }
            if (!hasFirst) {
                if (!displacedRivals.contains(second)) candidates.add(second);
                continue;
            }
            if (displacedRivals.contains(first)) {
                candidates.add(second);
            } else if (displacedRivals.contains(second)) {
                candidates.add(first);
            } else if (first == lockA || first == lockB) {
                candidates.add(first);
                displacedRivals.add(second);
            } else if (second == lockA || second == lockB) {
                candidates.add(second);
                displacedRivals.add(first);
            } else {
                int wFirst = competitionWeight(first, a, b, poolA, poolB, lockA, lockB);
                int wSecond = competitionWeight(second, a, b, poolA, poolB, lockA, lockB);
                if (random.nextInt(wFirst + wSecond) < wFirst) {
                    candidates.add(first);
                    displacedRivals.add(second);
                } else {
                    candidates.add(second);
                    displacedRivals.add(first);
                }
            }
        }

        var result = PufferfishGenes.DEFAULT.withBody(body);
        double purifyChance = gourmet
                ? Math.min(0.95, 0.65 + PufferfishGeneticsConfig.value(PufferfishGeneticsConfig.GOURMET_BONUS_CHANCE))
                : 0.65;
        List<PufferfishTrait> expressed = new ArrayList<>();
        List<PufferfishTrait> unexpressed = new ArrayList<>();
        for (var trait : candidates) {
            boolean inA = poolA.containsKey(trait);
            boolean inB = poolB.containsKey(trait);
            boolean shared = inA && inB;
            int gradeA = a.traitGrade(trait);
            int gradeB = b.traitGrade(trait);
            boolean dominantInA = gradeA > 0;
            boolean dominantInB = gradeB > 0;
            boolean lockedCore = trait == lockA || trait == lockB;

            double expressChance;
            if (lockedCore) {
                expressChance = 1.0;
            } else if (shared) {
                expressChance = (gourmet || a.lineageLocked() || b.lineageLocked()) ? 0.92 : 0.85;
            } else if (dominantInA || dominantInB) {
                double lockBonus = (dominantInA && a.lineageLocked()) || (dominantInB && b.lineageLocked()) ? 0.20 : 0.0;
                expressChance = Math.min(0.85, 0.50 + (gourmet ? 0.12 : 0.0) + lockBonus);
            } else {
                expressChance = 0.25 + (gourmet ? 0.10 : 0.0);
            }

            if (random.nextDouble() < expressChance) {
                int grade = resolveInheritedGrade(shared, gradeA, gradeB, purifyChance, random);
                result = result.withTrait(trait, grade);
                expressed.add(trait);
            } else {
                unexpressed.add(trait);
            }
        }

        // Prevent rare all-miss streaks when at least one parent carried a dominant trait.
        if (expressed.isEmpty() && (!a.traits().isEmpty() || !b.traits().isEmpty()) && !candidates.isEmpty()) {
            var best = candidates.getFirst();
            int bestWeight = competitionWeight(best, a, b, poolA, poolB, lockA, lockB);
            for (int i = 1; i < candidates.size(); i++) {
                var candidate = candidates.get(i);
                int weight = competitionWeight(candidate, a, b, poolA, poolB, lockA, lockB);
                if (weight > bestWeight) {
                    best = candidate;
                    bestWeight = weight;
                }
            }
            boolean shared = poolA.containsKey(best) && poolB.containsKey(best);
            int grade = resolveInheritedGrade(shared, a.traitGrade(best), b.traitGrade(best), purifyChance, random);
            result = result.withTrait(best, grade);
            expressed.add(best);
            unexpressed.remove(best);
        }

        boolean recessiveAssigned = false;
        if (!displacedRivals.isEmpty() && random.nextDouble() < 0.65) {
            @Nullable var rival = pickWeightedFrom(displacedRivals, combinedWeights, expressed, random);
            if (rival != null) {
                result = result.withRecessive(rival, false);
                recessiveAssigned = true;
            }
        }
        if (!recessiveAssigned && !unexpressed.isEmpty() && random.nextDouble() < 0.50) {
            @Nullable var carrier = pickWeightedFrom(unexpressed, combinedWeights, expressed, random);
            if (carrier != null) {
                result = result.withRecessive(carrier, false);
                recessiveAssigned = true;
            }
        }
        if (!recessiveAssigned) {
            double mutationChance = PufferfishGeneticsConfig.value(PufferfishGeneticsConfig.MUTATION_CHANCE)
                    + (gourmet ? PufferfishGeneticsConfig.value(PufferfishGeneticsConfig.GOURMET_BONUS_CHANCE) : 0.0)
                    + (PufferfishWeather.activeType(level) != PufferfishWeatherType.NONE ? 0.08 : 0.0);
            if (random.nextDouble() < mutationChance) {
                @Nullable var mutated = PufferfishWildGenetics.rollTraitForEnvironment(level, pos, random, expressed);
                if (mutated != null) {
                    result = result.withRecessive(mutated, false);
                }
            }
        }
        return result;
    }

    /// Resolves the expressed grade for an inherited trait, purifying shared alleles toward grade II.
    private static int resolveInheritedGrade(boolean shared, int gradeA, int gradeB,
                                             double purifyChance, RandomSource random) {
        if (!shared) return Math.max(1, Math.max(gradeA, gradeB));
        if (gradeA == 2 && gradeB == 2) return random.nextDouble() < 0.95 ? 2 : 1;
        return random.nextDouble() < purifyChance ? 2 : 1;
    }

    /// Computes competition weight used to arbitrate exclusion-group conflicts and empty-roll fallback.
    private static int competitionWeight(PufferfishTrait trait, PufferfishGenes a, PufferfishGenes b,
                                         Map<PufferfishTrait, Integer> poolA, Map<PufferfishTrait, Integer> poolB,
                                         @Nullable PufferfishTrait lockA, @Nullable PufferfishTrait lockB) {
        int weight = 0;
        if (trait == lockA || trait == lockB) weight += 100;
        boolean inA = poolA.containsKey(trait);
        boolean inB = poolB.containsKey(trait);
        if (inA && inB) weight += 6;
        int gradeA = a.traitGrade(trait);
        int gradeB = b.traitGrade(trait);
        int bestGrade = Math.max(gradeA, gradeB);
        if (bestGrade == 2) weight += 4;
        else if (bestGrade == 1) weight += 3;
        else weight += 1;
        return weight;
    }

    /// Samples one weighted trait strictly from the given subset while excluding already expressed traits.
    @Nullable
    private static PufferfishTrait pickWeightedFrom(List<PufferfishTrait> subset, Map<PufferfishTrait, Integer> weights,
                                                    List<PufferfishTrait> excluded, RandomSource random) {
        int total = 0;
        for (var trait : subset) {
            if (!excluded.contains(trait)) total += weights.getOrDefault(trait, 1);
        }
        if (total <= 0) return null;
        int roll = random.nextInt(total);
        for (var trait : subset) {
            if (excluded.contains(trait)) continue;
            roll -= weights.getOrDefault(trait, 1);
            if (roll < 0) return trait;
        }
        return null;
    }

    /// Selects child body index using locked bias, extreme-tier breakthrough odds or triangular cross-interpolation.
    private static PufferfishBodyGene inheritBody(PufferfishGenes a, PufferfishGenes b, RandomSource random) {
        if (a.lineageLocked() && b.lineageLocked()) {
            return random.nextBoolean() ? a.body() : b.body();
        }
        if (a.lineageLocked()) {
            return biasedToward(a.body().index(), b.body().index(), random);
        }
        if (b.lineageLocked()) {
            return biasedToward(b.body().index(), a.body().index(), random);
        }
        int idxA = a.body().index();
        int idxB = b.body().index();
        if (idxA == idxB) {
            double roll = random.nextDouble();
            return switch (idxA) {
                case 3 -> roll < 0.35 ? PufferfishBodyGene.COLOSSAL : roll < 0.85 ? PufferfishBodyGene.LARGE : PufferfishBodyGene.NORMAL;
                case 4 -> roll < 0.82 ? PufferfishBodyGene.COLOSSAL : PufferfishBodyGene.LARGE;
                case 1 -> roll < 0.35 ? PufferfishBodyGene.PYGMY : roll < 0.85 ? PufferfishBodyGene.SMALL : PufferfishBodyGene.NORMAL;
                case 0 -> roll < 0.82 ? PufferfishBodyGene.PYGMY : PufferfishBodyGene.SMALL;
                default -> roll < 0.09 ? PufferfishBodyGene.SMALL : roll < 0.18 ? PufferfishBodyGene.LARGE : PufferfishBodyGene.NORMAL;
            };
        }
        int min = Math.min(idxA, idxB);
        int max = Math.max(idxA, idxB);
        double t = (random.nextDouble() + random.nextDouble()) * 0.5;
        return PufferfishBodyGene.byIndex(min + (int) Math.round(t * (max - min)));
    }

    /// Biases body-size inheritance heavily toward the locked parent.
    private static PufferfishBodyGene biasedToward(int locked, int other, RandomSource random) {
        if (random.nextDouble() < 0.80) return PufferfishBodyGene.byIndex(locked);
        int step = Integer.compare(other, locked);
        return PufferfishBodyGene.byIndex(locked + step);
    }

    /// Builds a single parent's trait inheritance weight table across all dominant traits and its recessive carrier.
    private static Map<PufferfishTrait, Integer> buildPool(PufferfishGenes genes) {
        var pool = new EnumMap<PufferfishTrait, Integer>(PufferfishTrait.class);
        for (var allele : genes.traits()) {
            pool.merge(allele.trait(), allele.grade() == 2 ? 4 : 3, Integer::sum);
        }
        if (genes.recessive() != null) pool.merge(genes.recessive(), 2, Integer::sum);
        return pool;
    }
}
