// Copyright (c) 2026 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish.genetics;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import java.util.Optional;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.item.ItemStack;
import org.glavo.mcmod.pufferfish.PufferfishPlease;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;

/// Immutable sparse genome attached to non-default pufferfish items, skins and sashimi.
@NotNullByDefault
public record PufferfishGenes(
        PufferfishBodyGene body,
        @Nullable TraitAllele primary,
        @Nullable TraitAllele secondary,
        @Nullable PufferfishTrait recessive,
        boolean recessiveRevealed,
        boolean lineageLocked
) {
    /// Default pure genome; never stored as a DataComponent so vanilla stacking stays intact.
    public static final PufferfishGenes DEFAULT =
            new PufferfishGenes(PufferfishBodyGene.NORMAL, null, null, null, false, false);

    /// Persistent codec for item components and world saves.
    public static final Codec<PufferfishGenes> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            PufferfishBodyGene.CODEC.optionalFieldOf("body", PufferfishBodyGene.NORMAL).forGetter(PufferfishGenes::body),
            TraitAllele.CODEC.optionalFieldOf("primary").forGetter(genes -> Optional.ofNullable(genes.primary)),
            TraitAllele.CODEC.optionalFieldOf("secondary").forGetter(genes -> Optional.ofNullable(genes.secondary)),
            PufferfishTrait.CODEC.optionalFieldOf("recessive").forGetter(genes -> Optional.ofNullable(genes.recessive)),
            Codec.BOOL.optionalFieldOf("recessive_revealed", false).forGetter(PufferfishGenes::recessiveRevealed),
            Codec.BOOL.optionalFieldOf("lineage_locked", false).forGetter(PufferfishGenes::lineageLocked)
    ).apply(instance, (body, primary, secondary, recessive, revealed, locked) ->
            new PufferfishGenes(body, primary.orElse(null), secondary.orElse(null), recessive.orElse(null), revealed, locked)));

    /// Network stream codec synchronizing genomes across client and server.
    public static final StreamCodec<ByteBuf, PufferfishGenes> STREAM_CODEC = StreamCodec.composite(
            PufferfishBodyGene.STREAM_CODEC, PufferfishGenes::body,
            ByteBufCodecs.optional(TraitAllele.STREAM_CODEC), genes -> Optional.ofNullable(genes.primary),
            ByteBufCodecs.optional(TraitAllele.STREAM_CODEC), genes -> Optional.ofNullable(genes.secondary),
            ByteBufCodecs.optional(PufferfishTrait.STREAM_CODEC), genes -> Optional.ofNullable(genes.recessive),
            ByteBufCodecs.BOOL, PufferfishGenes::recessiveRevealed,
            ByteBufCodecs.BOOL, PufferfishGenes::lineageLocked,
            (body, primary, secondary, recessive, revealed, locked) ->
                    new PufferfishGenes(body, primary.orElse(null), secondary.orElse(null), recessive.orElse(null), revealed, locked)
    );

    /// Validates slot ordering and uniqueness invariants across dominant and recessive slots.
    public PufferfishGenes {
        if (secondary != null) {
            if (primary == null) {
                throw new IllegalArgumentException("Secondary trait requires a primary trait");
            }
            if (secondary.trait() == primary.trait()) {
                throw new IllegalArgumentException("Duplicate dominant trait: " + primary.trait());
            }
        }
        if (recessive != null) {
            if (primary != null && primary.trait() == recessive) {
                throw new IllegalArgumentException("Recessive trait conflicts with primary trait: " + recessive);
            }
            if (secondary != null && secondary.trait() == recessive) {
                throw new IllegalArgumentException("Recessive trait conflicts with secondary trait: " + recessive);
            }
        }
        if (recessive == null) {
            recessiveRevealed = false;
        }
    }

    /// Returns whether this genome contains no non-default body, trait or breeding lock.
    public boolean isDefault() {
        return body == PufferfishBodyGene.NORMAL
                && primary == null
                && secondary == null
                && recessive == null
                && !lineageLocked;
    }

    /// Returns the expressed grade (1 or 2) of the requested trait, or 0 when absent or recessive.
    public int traitGrade(PufferfishTrait trait) {
        if (primary != null && primary.trait() == trait) return primary.grade();
        if (secondary != null && secondary.trait() == trait) return secondary.grade();
        return 0;
    }

    /// Returns whether the requested trait is expressed in either dominant slot.
    public boolean hasTrait(PufferfishTrait trait) {
        return traitGrade(trait) > 0;
    }

    /// Returns a copy with an updated body gene while preserving traits and breeding flags.
    public PufferfishGenes withBody(PufferfishBodyGene nextBody) {
        return new PufferfishGenes(nextBody, primary, secondary, recessive, recessiveRevealed, lineageLocked);
    }

    /// Returns a copy with the trait inserted or upgraded inside the dominant slots, clearing any recessive conflict.
    public PufferfishGenes withTrait(PufferfishTrait trait, int grade) {
        int clamped = Math.max(1, Math.min(2, grade));
        var allele = new TraitAllele(trait, clamped);
        @Nullable var nextRecessive = recessive == trait ? null : recessive;
        boolean nextRevealed = nextRecessive != null && recessiveRevealed;
        if (primary == null || primary.trait() == trait) {
            return new PufferfishGenes(body, allele, secondary, nextRecessive, nextRevealed, lineageLocked);
        }
        if (secondary == null || secondary.trait() == trait) {
            return new PufferfishGenes(body, primary, allele, nextRecessive, nextRevealed, lineageLocked);
        }
        return new PufferfishGenes(body, primary, allele, nextRecessive, nextRevealed, lineageLocked);
    }

    /// Returns a copy assigning the recessive slot if it does not conflict with dominant traits.
    public PufferfishGenes withRecessive(@Nullable PufferfishTrait nextRecessive, boolean revealed) {
        if (nextRecessive != null && hasTrait(nextRecessive)) {
            return this;
        }
        return new PufferfishGenes(body, primary, secondary, nextRecessive, nextRecessive != null && revealed, lineageLocked);
    }

    /// Returns a copy with any hidden recessive gene revealed.
    public PufferfishGenes revealed() {
        return recessive == null || recessiveRevealed
                ? this
                : new PufferfishGenes(body, primary, secondary, recessive, true, lineageLocked);
    }

    /// Returns a copy with the ancient-pearl lineage lock toggled.
    public PufferfishGenes withLineageLocked(boolean locked) {
        return lineageLocked == locked
                ? this
                : new PufferfishGenes(body, primary, secondary, recessive, recessiveRevealed, locked);
    }

    /// Extracts only edible flavor traits for carrying onto cut pufferfish sashimi.
    public PufferfishGenes forFood() {
        @Nullable TraitAllele foodPrimary = primary != null && primary.trait().isEdible() ? primary : null;
        @Nullable TraitAllele foodSecondary = secondary != null && secondary.trait().isEdible() ? secondary : null;
        if (foodPrimary == null && foodSecondary != null) {
            foodPrimary = foodSecondary;
            foodSecondary = null;
        }
        return new PufferfishGenes(PufferfishBodyGene.NORMAL, foodPrimary, foodSecondary, null, false, false);
    }

    /// Extracts only thick-skinned heritage for carrying onto stripped pufferfish skins.
    public PufferfishGenes forSkin() {
        int grade = traitGrade(PufferfishTrait.THICK_SKINNED);
        return grade > 0
                ? new PufferfishGenes(PufferfishBodyGene.NORMAL, new TraitAllele(PufferfishTrait.THICK_SKINNED, grade), null, null, false, false)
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

    /// Returns whether a stack expresses the requested trait in a dominant slot.
    public static boolean hasTrait(ItemStack stack, PufferfishTrait trait) {
        return traitGrade(stack, trait) > 0;
    }

    /// Combines the strongest expressed grade of every trait across two genomes (used for riders/equipment).
    public static PufferfishGenes mergeMax(PufferfishGenes first, PufferfishGenes second) {
        var result = DEFAULT;
        for (var trait : PufferfishTrait.values()) {
            int grade = Math.max(first.traitGrade(trait), second.traitGrade(trait));
            if (grade > 0) result = result.withTrait(trait, grade);
        }
        return result;
    }

    /// One expressed trait slot paired with its breeding grade (1 = wild, 2 = purebred).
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
