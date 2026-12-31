// Copyright (c) 2026 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish.genetics;

import net.neoforged.neoforge.common.ModConfigSpec;
import org.jetbrains.annotations.NotNullByDefault;

/// Server-authoritative tuning settings for pufferfish genetics, breeding and display auras.
@NotNullByDefault
public final class PufferfishGeneticsConfig {
    /// Server configuration specification synchronized to clients.
    public static final ModConfigSpec SPEC;
    /// Probability that a newly spawned Overworld pufferfish carries sparse natural genes.
    public static final ModConfigSpec.DoubleValue NATURAL_GENE_CHANCE_OVERWORLD;
    /// Probability that a newly spawned Pelagic Shoal pufferfish carries sparse natural genes.
    public static final ModConfigSpec.DoubleValue NATURAL_GENE_CHANCE_PELAGIC;
    /// Standard breeding cooldown in ticks for both parents (default 5 minutes).
    public static final ModConfigSpec.IntValue BREED_COOLDOWN_TICKS;
    /// Extended breeding cooldown in ticks for conduit-restricted rare materials (default 15 minutes).
    public static final ModConfigSpec.IntValue RARE_BREED_COOLDOWN_TICKS;
    /// Growth duration in ticks for newly bred juvenile pufferfish (default 3 minutes).
    public static final ModConfigSpec.IntValue JUVENILE_TICKS;
    /// Whether rare endgame materials may breed inside an active conduit range with gourmet food.
    public static final ModConfigSpec.BooleanValue RARE_CONDUIT_BREEDING_ENABLED;
    /// Whether placed pufferfish displays and lamps emit gene aura effects.
    public static final ModConfigSpec.BooleanValue DISPLAY_AURAS_ENABLED;
    /// Probability of inducing a mild mutation when a full-durability fish safely vents from pressure 4.
    public static final ModConfigSpec.DoubleValue PUMP_MUTATION_CHANCE;
    /// Baseline probability of an empty recessive slot gaining an environmental mutation during breeding.
    public static final ModConfigSpec.DoubleValue MUTATION_CHANCE;
    /// Additional mutation and purification chance granted by gourmet cooked pufferfish food.
    public static final ModConfigSpec.DoubleValue GOURMET_BONUS_CHANCE;

    static {
        var builder = new ModConfigSpec.Builder();
        builder.comment("Pufferfish genetics and breeding settings. Reload the world or server after editing.").push("genetics");
        NATURAL_GENE_CHANCE_OVERWORLD = builder.comment("Chance for naturally spawned Overworld pufferfish to carry sparse genes.")
                .defineInRange("naturalGeneChanceOverworld", 0.12, 0.0, 1.0);
        NATURAL_GENE_CHANCE_PELAGIC = builder.comment("Chance for naturally spawned Pelagic Shoal pufferfish to carry sparse genes.")
                .defineInRange("naturalGeneChancePelagic", 0.22, 0.0, 1.0);
        BREED_COOLDOWN_TICKS = builder.comment("Cooldown in ticks after ordinary pufferfish breeding.")
                .defineInRange("breedCooldownTicks", 6000, 100, 72000);
        RARE_BREED_COOLDOWN_TICKS = builder.comment("Cooldown in ticks after breeding rare conduit-restricted materials.")
                .defineInRange("rareBreedCooldownTicks", 18000, 200, 144000);
        JUVENILE_TICKS = builder.comment("Growth duration in ticks for newly bred juvenile pufferfish.")
                .defineInRange("juvenileTicks", 3600, 100, 72000);
        RARE_CONDUIT_BREEDING_ENABLED = builder.comment("Allow breeding rare endgame materials near an active pufferfish conduit with gourmet food.")
                .define("rareConduitBreedingEnabled", true);
        DISPLAY_AURAS_ENABLED = builder.comment("Allow placed pufferfish displays and lamps to emit passive gene aura effects.")
                .define("displayAurasEnabled", true);
        PUMP_MUTATION_CHANCE = builder.comment("Chance for a fish vented safely from pump pressure 4 to gain a mild mutation.")
                .defineInRange("pumpMutationChance", 0.12, 0.0, 1.0);
        MUTATION_CHANCE = builder.comment("Baseline chance for an empty recessive breeding slot to receive a biome mutation.")
                .defineInRange("mutationChance", 0.08, 0.0, 1.0);
        GOURMET_BONUS_CHANCE = builder.comment("Extra mutation and grade-II purification chance when fed gourmet cooked pufferfish food.")
                .defineInRange("gourmetBonusChance", 0.15, 0.0, 1.0);
        builder.pop();
        SPEC = builder.build();
    }

    /// Static configuration holder.
    private PufferfishGeneticsConfig() {}

    /// Returns the configured value, or its default before server configuration loads.
    public static <T> T value(ModConfigSpec.ConfigValue<T> value) {
        return SPEC.isLoaded() ? value.get() : value.getDefault();
    }
}
