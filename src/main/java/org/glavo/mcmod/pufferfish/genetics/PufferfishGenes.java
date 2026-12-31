// Copyright (c) 2026 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish.genetics;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.item.ItemStack;
import org.glavo.mcmod.pufferfish.PufferfishPlease;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/// Immutable sparse genome storing body size, canonically ordered non-conflicting traits,
/// one optional recessive carrier trait, and ancient-pearl appraisal/locking flags.
@NotNullByDefault
public record PufferfishGenes(
        PufferfishBodyGene body,
        @Unmodifiable List<TraitAllele> traits,
        @Nullable PufferfishTrait recessive,
        boolean recessiveRevealed,
        boolean lineageLocked
) {
    /// Default pure genome; never stored as a DataComponent so vanilla stacking stays intact.
    public static final PufferfishGenes DEFAULT =
            new PufferfishGenes(PufferfishBodyGene.NORMAL, List.of(), null, false, false);

    /// Persistent codec storing the canonical traits list format strictly and returning DataResult errors on invariant violations.
    public static final Codec<PufferfishGenes> CODEC = RecordCodecBuilder.<RawGenes>create(instance -> instance.group(
            PufferfishBodyGene.CODEC.optionalFieldOf("body", PufferfishBodyGene.NORMAL).forGetter(RawGenes::body),
            TraitAllele.CODEC.listOf().optionalFieldOf("traits", List.of()).forGetter(RawGenes::traits),
            PufferfishTrait.CODEC.optionalFieldOf("recessive").forGetter(RawGenes::recessive),
            Codec.BOOL.optionalFieldOf("recessive_revealed", false).forGetter(RawGenes::recessiveRevealed),
            Codec.BOOL.optionalFieldOf("lineage_locked", false).forGetter(RawGenes::lineageLocked)
    ).apply(instance, RawGenes::new)).comapFlatMap(
            raw -> {
                try {
                    return DataResult.success(new PufferfishGenes(
                            raw.body(), raw.traits(), raw.recessive().orElse(null),
                            raw.recessiveRevealed(), raw.lineageLocked()));
                } catch (IllegalArgumentException exception) {
                    return DataResult.error(() -> exception.getMessage() == null
                            ? "Invalid pufferfish genes" : exception.getMessage());
                }
            },
            genes -> new RawGenes(genes.body(), genes.traits(), Optional.ofNullable(genes.recessive()),
                    genes.recessiveRevealed(), genes.lineageLocked())
    );

    /// Unvalidated intermediate record used to convert constructor invariant failures into DataResult errors.
    private record RawGenes(
            PufferfishBodyGene body,
            @Unmodifiable List<TraitAllele> traits,
            Optional<PufferfishTrait> recessive,
            boolean recessiveRevealed,
            boolean lineageLocked
    ) {}

    /// Network stream codec synchronizing genomes across client and server.
    public static final StreamCodec<ByteBuf, PufferfishGenes> STREAM_CODEC = StreamCodec.composite(
            PufferfishBodyGene.STREAM_CODEC, PufferfishGenes::body,
            TraitAllele.STREAM_CODEC.apply(ByteBufCodecs.list()), PufferfishGenes::traits,
            ByteBufCodecs.optional(PufferfishTrait.STREAM_CODEC), genes -> Optional.ofNullable(genes.recessive),
            ByteBufCodecs.BOOL, PufferfishGenes::recessiveRevealed,
            ByteBufCodecs.BOOL, PufferfishGenes::lineageLocked,
            (body, traits, recessive, revealed, locked) ->
                    new PufferfishGenes(body, traits, recessive.orElse(null), revealed, locked)
    );

    /// Validates uniqueness and mutual-exclusion invariants and sorts traits canonically by enum ordinal.
    public PufferfishGenes {
        var sorted = new ArrayList<>(traits);
        sorted.sort(Comparator.comparingInt(allele -> allele.trait().ordinal()));
        var seen = EnumSet.noneOf(PufferfishTrait.class);
        for (int i = 0; i < sorted.size(); i++) {
            var current = sorted.get(i).trait();
            if (!seen.add(current)) {
                throw new IllegalArgumentException("Duplicate dominant trait: " + current);
            }
            for (int j = 0; j < i; j++) {
                var existing = sorted.get(j).trait();
                if (existing.conflictsWith(current)) {
                    throw new IllegalArgumentException("Conflicting dominant traits: " + existing + " and " + current);
                }
            }
        }
        if (recessive != null && seen.contains(recessive)) {
            throw new IllegalArgumentException("Recessive trait duplicates dominant trait: " + recessive);
        }
        if (recessive == null) {
            recessiveRevealed = false;
        }
        traits = List.copyOf(sorted);
    }

    /// Returns whether this genome contains no non-default body, trait or breeding lock.
    public boolean isDefault() {
        return body == PufferfishBodyGene.NORMAL
                && traits.isEmpty()
                && recessive == null
                && !lineageLocked;
    }

    /// Returns the expressed grade (1 or 2) of the requested trait, or 0 when absent or recessive.
    public int traitGrade(PufferfishTrait trait) {
        for (var allele : traits) {
            if (allele.trait() == trait) return allele.grade();
        }
        return 0;
    }

    /// Returns whether the requested trait is expressed in the dominant trait list.
    public boolean hasTrait(PufferfishTrait trait) {
        return traitGrade(trait) > 0;
    }

    /// Returns the dominant trait currently conflicting with the candidate, or null if compatible.
    @Nullable
    public PufferfishTrait conflictingTrait(PufferfishTrait candidate) {
        for (var allele : traits) {
            if (allele.trait().conflictsWith(candidate)) {
                return allele.trait();
            }
        }
        return null;
    }

    /// Returns whether the candidate trait may be added without conflicting with existing dominant traits.
    public boolean canAddTrait(PufferfishTrait candidate) {
        return conflictingTrait(candidate) == null;
    }

    /// Returns the highest-grade dominant trait (breaking ties by enum ordinal) for lineage locking.
    @Nullable
    public TraitAllele highestPriorityTrait() {
        @Nullable TraitAllele best = null;
        for (var allele : traits) {
            if (best == null || allele.grade() > best.grade()) {
                best = allele;
            }
        }
        return best;
    }

    /// Returns a copy with an updated body gene while preserving traits and breeding flags.
    public PufferfishGenes withBody(PufferfishBodyGene nextBody) {
        return new PufferfishGenes(nextBody, traits, recessive, recessiveRevealed, lineageLocked);
    }

    /// Inserts or updates a trait, replacing any mutually exclusive dominant rival and clearing duplicate recessive.
    public PufferfishGenes withTrait(PufferfishTrait trait, int grade) {
        int clamped = Math.max(1, Math.min(2, grade));
        var next = new ArrayList<TraitAllele>(traits.size() + 1);
        for (var allele : traits) {
            if (allele.trait() == trait || allele.trait().conflictsWith(trait)) continue;
            next.add(allele);
        }
        next.add(new TraitAllele(trait, clamped));
        @Nullable var nextRecessive = recessive == trait ? null : recessive;
        boolean nextRevealed = nextRecessive != null && recessiveRevealed;
        return new PufferfishGenes(body, next, nextRecessive, nextRevealed, lineageLocked);
    }

    /// Inserts or updates a trait only when no mutually exclusive dominant rival is present.
    @Nullable
    public PufferfishGenes tryAddTrait(PufferfishTrait trait, int grade) {
        return conflictingTrait(trait) != null ? null : withTrait(trait, grade);
    }

    /// Returns a copy with the specified dominant trait removed.
    public PufferfishGenes withoutTrait(PufferfishTrait trait) {
        if (!hasTrait(trait)) return this;
        var next = new ArrayList<TraitAllele>(traits.size() - 1);
        for (var allele : traits) {
            if (allele.trait() != trait) next.add(allele);
        }
        return new PufferfishGenes(body, next, recessive, recessiveRevealed, lineageLocked);
    }

    /// Returns a copy assigning the recessive slot if it does not duplicate an expressed dominant trait.
    /// Carrying a rival of an expressed dominant trait in the recessive slot is allowed.
    public PufferfishGenes withRecessive(@Nullable PufferfishTrait nextRecessive, boolean revealed) {
        if (nextRecessive != null && hasTrait(nextRecessive)) {
            return this;
        }
        return new PufferfishGenes(body, traits, nextRecessive, nextRecessive != null && revealed, lineageLocked);
    }

    /// Returns a copy with any hidden recessive gene revealed.
    public PufferfishGenes revealed() {
        return recessive == null || recessiveRevealed
                ? this
                : new PufferfishGenes(body, traits, recessive, true, lineageLocked);
    }

    /// Returns a copy with the ancient-pearl lineage lock toggled.
    public PufferfishGenes withLineageLocked(boolean locked) {
        return lineageLocked == locked
                ? this
                : new PufferfishGenes(body, traits, recessive, recessiveRevealed, locked);
    }

    /// Extracts all edible expressed flavor traits for carrying onto cut pufferfish sashimi.
    public PufferfishGenes forFood() {
        var edible = new ArrayList<TraitAllele>();
        for (var allele : traits) {
            if (allele.trait().isEdible()) edible.add(allele);
        }
        return edible.isEmpty()
                ? DEFAULT
                : new PufferfishGenes(PufferfishBodyGene.NORMAL, edible, null, false, false);
    }

    /// Extracts only thick-skinned heritage for carrying onto stripped pufferfish skins.
    public PufferfishGenes forSkin() {
        int grade = traitGrade(PufferfishTrait.THICK_SKINNED);
        return grade > 0
                ? new PufferfishGenes(PufferfishBodyGene.NORMAL,
                        List.of(new TraitAllele(PufferfishTrait.THICK_SKINNED, grade)), null, false, false)
                : DEFAULT;
    }

    /// Reads the stored genome on a stack, returning DEFAULT when absent.
    public static PufferfishGenes of(ItemStack stack) {
        @Nullable var genes = stack.get(PufferfishPlease.GENES.get());
        return genes == null ? DEFAULT : genes;
    }

    /// Stores a non-default genome on a stack, or removes the component when pure DEFAULT.
    public static void set(ItemStack stack, PufferfishGenes genes) {
        if (genes.isDefault()) {
            stack.remove(PufferfishPlease.GENES.get());
        } else {
            stack.set(PufferfishPlease.GENES.get(), genes);
        }
    }

    /// Reads the body gene of a stack without allocating.
    public static PufferfishBodyGene body(ItemStack stack) {
        return of(stack).body();
    }

    /// Reads the expressed grade of a trait on a stack (0, 1 or 2).
    public static int traitGrade(ItemStack stack, PufferfishTrait trait) {
        return of(stack).traitGrade(trait);
    }

    /// Returns whether a stack expresses the requested trait in the dominant list.
    public static boolean hasTrait(ItemStack stack, PufferfishTrait trait) {
        return traitGrade(stack, trait) > 0;
    }

    /// One expressed trait entry paired with its breeding grade (1 = wild, 2 = purebred).
    public record TraitAllele(PufferfishTrait trait, int grade) {
        /// Persistent codec validating grade bounds.
        public static final Codec<TraitAllele> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                PufferfishTrait.CODEC.fieldOf("trait").forGetter(TraitAllele::trait),
                Codec.intRange(1, 2).fieldOf("grade").forGetter(TraitAllele::grade)
        ).apply(instance, TraitAllele::new));

        /// Network codec encoding trait ordinal and grade.
        public static final StreamCodec<ByteBuf, TraitAllele> STREAM_CODEC = StreamCodec.composite(
                PufferfishTrait.STREAM_CODEC, TraitAllele::trait,
                ByteBufCodecs.VAR_INT, TraitAllele::grade,
                TraitAllele::new
        );

        /// Validates that grade is 1 or 2.
        public TraitAllele {
            if (grade < 1 || grade > 2) {
                throw new IllegalArgumentException("Trait grade must be 1 or 2, got " + grade);
            }
        }
    }
}
