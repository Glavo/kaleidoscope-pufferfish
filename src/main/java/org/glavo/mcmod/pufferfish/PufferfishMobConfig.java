// Copyright (c) 2026 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish;

import java.util.EnumMap;
import java.util.Map;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.AbstractFish;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.common.ModConfigSpec;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/// Living fish attributes are independent of item weapon balance.
@NotNullByDefault
public final class PufferfishMobConfig {

    public static final ModConfigSpec SPEC;
    public static final ModConfigSpec.DoubleValue ZOMBIE_HEADGEAR_CHANCE;
    public static final Map<PufferfishZombieHeadgear.Variant, ModConfigSpec.IntValue> ZOMBIE_HEADGEAR_WEIGHTS;
    public static final ModConfigSpec.DoubleValue GOLEM_HEADGEAR_CHANCE;
    public static final ModConfigSpec.IntValue GOLEM_MAX_STACK_SIZE;
    public static final ModConfigSpec.IntValue GOLEM_SINGLE_WEIGHT;
    public static final ModConfigSpec.IntValue GOLEM_SMALL_WEIGHT;
    public static final ModConfigSpec.IntValue GOLEM_SMALL_MIN_COUNT;
    public static final ModConfigSpec.IntValue GOLEM_SMALL_MAX_COUNT;
    public static final ModConfigSpec.IntValue GOLEM_LARGE_WEIGHT;
    public static final ModConfigSpec.IntValue GOLEM_LARGE_MIN_COUNT;
    public static final ModConfigSpec.IntValue GOLEM_LARGE_MAX_COUNT;
    public static final ModConfigSpec.DoubleValue REINFORCEMENT_CHANCE;
    public static final ModConfigSpec.IntValue REINFORCEMENT_COOLDOWN;
    public static final ModConfigSpec.IntValue REINFORCEMENT_MAX_CALLS;
    public static final ModConfigSpec.IntValue REINFORCEMENT_NEARBY_LIMIT;
    public static final ModConfigSpec.IntValue REINFORCEMENT_RADIUS;
    /// Per-material spawn weights when elites call for reinforcements.
    public static final @Unmodifiable Map<PufferfishMaterial, ModConfigSpec.IntValue> REINFORCEMENT_WEIGHTS;
    /// Attribute and capture settings keyed by living pufferfish material.
    private static final Map<PufferfishMaterial, Settings> SETTINGS = new EnumMap<>(PufferfishMaterial.class);

    static {
        var builder = new ModConfigSpec.Builder();
        builder.comment("Living pufferfish balance. Reload the world after editing; existing fish update when loaded.");
        add(builder, PufferfishMaterial.COPPER, 16, 4, 2, 1, 0, 0.3, 24, 1);
        add(builder, PufferfishMaterial.IRON, 20, 5, 4, 0.85, 0, 0.3, 30, 1);
        add(builder, PufferfishMaterial.GOLDEN, 30, 3, 2, 1, 0, 0.3, 30, 1);
        add(builder, PufferfishMaterial.DIAMOND, 40, 8, 8, 1, 0, 0.5, 30, 0.5);
        add(builder, PufferfishMaterial.STURDY, 20, 8, 8, 0.85, 0, 0.3, 30, 1);
        add(builder, PufferfishMaterial.REDSTONE, 22, 5, 4, 0.9, 0, 0.3, 26, 1);
        add(builder, PufferfishMaterial.AMETHYST, 28, 6, 6, 0.95, 0, 0.4, 28, 0.75);
        add(builder, PufferfishMaterial.SCULK, 45, 9, 8, 0.95, 0.25, 0.5, 26, 0.5);
        add(builder, PufferfishMaterial.NETHERITE, 60, 10, 12, 0.9, 0, 0.75, 26, 0.25);
        add(builder, PufferfishMaterial.HEAVY, 80, 12, 16, 0.5, 0.75, 1, 50, 0.25);
        add(builder, PufferfishMaterial.RADIANT, 60, 8, 8, 0.9, 0, 0.5, 30, 0.25);
        add(builder, PufferfishMaterial.VOID, 80, 12, 12, 1.05, 0, 0.5, 26, 0.50);
        builder.push("reinforcements");
        REINFORCEMENT_CHANCE = builder.comment("Chance per successful hit against a living heavy or radiant fish; 0 disables reinforcements.")
                .defineInRange("chance", 0.25, 0, 1);
        REINFORCEMENT_COOLDOWN = builder.comment("Ticks between successful calls.").defineInRange("cooldownTicks", 400, 1, 72000);
        REINFORCEMENT_MAX_CALLS = builder.comment("Lifetime successful calls per elite, preserved through saving and bucket capture.")
                .defineInRange("maxCalls", 3, 0, 100);
        REINFORCEMENT_NEARBY_LIMIT = builder.comment("Maximum nearby living material fish, excluding the caller.")
                .defineInRange("nearbyLimit", 8, 1, 100);
        REINFORCEMENT_RADIUS = builder.comment("Horizontal search radius in blocks; spawn positions must be at least two blocks from the caller.")
                .defineInRange("radius", 8, 2, 32);
        builder.push("weights");
        var weights = new EnumMap<PufferfishMaterial, ModConfigSpec.IntValue>(PufferfishMaterial.class);
        weights.put(PufferfishMaterial.COPPER, builder.defineInRange("copper", 40, 0, 10000));
        weights.put(PufferfishMaterial.IRON, builder.defineInRange("iron", 30, 0, 10000));
        weights.put(PufferfishMaterial.GOLDEN, builder.defineInRange("golden", 15, 0, 10000));
        weights.put(PufferfishMaterial.DIAMOND, builder.defineInRange("diamond", 12, 0, 10000));
        weights.put(PufferfishMaterial.NETHERITE, builder.defineInRange("netherite", 3, 0, 10000));
        REINFORCEMENT_WEIGHTS = java.util.Collections.unmodifiableMap(weights);
        builder.pop(2);
        builder.push("zombieHeadgear");
        ZOMBIE_HEADGEAR_CHANCE = builder.comment("Chance for a naturally spawned ordinary zombie with an empty head slot to wear a pufferfish; 0 disables this.")
                .defineInRange("chance", 0.05, 0, 1);
        builder.comment("Relative headgear weights after the chance roll. Zero excludes a variant; all zero disables headgear.")
                .push("weights");
        var headgearWeights = new EnumMap<PufferfishZombieHeadgear.Variant, ModConfigSpec.IntValue>(PufferfishZombieHeadgear.Variant.class);
        headgearWeights.put(PufferfishZombieHeadgear.Variant.NORMAL, builder.defineInRange("normal", 80, 0, 10000));
        headgearWeights.put(PufferfishZombieHeadgear.Variant.COPPER,
                builder.comment("Shared weight for all eight copper variants, selected uniformly.").defineInRange("copper", 10, 0, 10000));
        headgearWeights.put(PufferfishZombieHeadgear.Variant.IRON, builder.defineInRange("iron", 5, 0, 10000));
        headgearWeights.put(PufferfishZombieHeadgear.Variant.GOLDEN, builder.defineInRange("golden", 4, 0, 10000));
        headgearWeights.put(PufferfishZombieHeadgear.Variant.DIAMOND, builder.defineInRange("diamond", 1, 0, 10000));
        ZOMBIE_HEADGEAR_WEIGHTS = java.util.Collections.unmodifiableMap(headgearWeights);
        builder.pop(2);
        builder.push("golemHeadgear");
        GOLEM_HEADGEAR_CHANCE = builder.comment("Chance for natural or villager-summoned iron golems to wear fish; 0 disables natural headgear.")
                .defineInRange("chance", 0.1, 0, 1);
        GOLEM_MAX_STACK_SIZE = builder.comment("Maximum fish added manually or at spawn. Lowering this does not remove existing fish or prevent retrieval.")
                .defineInRange("maxStackSize", 256, 1, PufferfishGolemStack.MAX_SUPPORTED_COUNT);
        GOLEM_SINGLE_WEIGHT = builder.comment("Relative weight for one fish. All three weights at zero disable natural headgear.")
                .defineInRange("singleWeight", 90, 0, 10000);
        GOLEM_SMALL_WEIGHT = builder.comment("Relative weight for a small tower.").defineInRange("smallWeight", 9, 0, 10000);
        GOLEM_SMALL_MIN_COUNT = builder.comment("Inclusive small-tower range. Reversed endpoints are swapped; results are capped by maxStackSize.")
                .defineInRange("smallMinCount", 2, 1, PufferfishGolemStack.MAX_SUPPORTED_COUNT);
        GOLEM_SMALL_MAX_COUNT = builder.defineInRange("smallMaxCount", 4, 1, PufferfishGolemStack.MAX_SUPPORTED_COUNT);
        GOLEM_LARGE_WEIGHT = builder.comment("Relative weight for a large tower.").defineInRange("largeWeight", 1, 0, 10000);
        GOLEM_LARGE_MIN_COUNT = builder.comment("Inclusive large-tower range. Reversed endpoints are swapped; results are capped by maxStackSize.")
                .defineInRange("largeMinCount", 5, 1, PufferfishGolemStack.MAX_SUPPORTED_COUNT);
        GOLEM_LARGE_MAX_COUNT = builder.defineInRange("largeMaxCount", 16, 1, PufferfishGolemStack.MAX_SUPPORTED_COUNT);
        builder.pop();
        SPEC = builder.build();
    }

    private PufferfishMobConfig() {}

    /// Defines one non-normal material fish balance section in the mod config spec.
    private static void add(ModConfigSpec.Builder builder, PufferfishMaterial material, double health, double damage, double armor,
            double speed, double resistance, double inflatedResistance, int cooldown, double capture) {
        builder.push(material.name().toLowerCase(java.util.Locale.ROOT));
        SETTINGS.put(material, new Settings(
                builder.worldRestart().defineInRange("health", health, 1, 1024),
                builder.worldRestart().defineInRange("attackDamage", damage, 0, 1024),
                builder.worldRestart().defineInRange("armor", armor, 0, 30),
                builder.worldRestart().defineInRange("movementSpeed", speed, 0.05, 2),
                builder.comment("Knockback resistance while deflated.").worldRestart().defineInRange("knockbackResistance", resistance, 0, 1),
                builder.comment("Total knockback resistance while partially or fully inflated.").worldRestart()
                        .defineInRange("inflatedKnockbackResistance", inflatedResistance, 0, 1),
                builder.comment("Shared contact and attack cooldown, in ticks.").worldRestart().defineInRange("attackCooldownTicks", cooldown, 1, 1200),
                builder.comment("Maximum health fraction for bucket capture, inclusive; 1 allows capture at full health.")
                        .worldRestart().defineInRange("captureHealthFraction", capture, 0.01, 1)));
        builder.pop();
    }

    /// Resolves the living mob config material for a fish item, falling back to copper for normal or unknown items.
    public static PufferfishMaterial material(ItemStack fish) {
        @Nullable var variant = PufferfishVariant.of(fish);
        if (variant == null || variant.material() == PufferfishMaterial.NORMAL) return PufferfishMaterial.COPPER;
        return variant.material();
    }

    /// Returns the living mob settings associated with the given fish item.
    public static Settings settings(ItemStack fish) { return SETTINGS.get(material(fish)); }

    public static <T> T value(ModConfigSpec.ConfigValue<T> value) { return SPEC.isLoaded() ? value.get() : value.getDefault(); }

    public static AttributeSupplier attributes(ItemStack fish) {
        var config = settings(fish);
        return AbstractFish.createAttributes()
                .add(Attributes.MAX_HEALTH, value(config.health()))
                .add(Attributes.ATTACK_DAMAGE, value(config.damage()))
                .add(Attributes.ARMOR, value(config.armor()))
                .add(Attributes.MOVEMENT_SPEED, value(config.speed()))
                .add(Attributes.KNOCKBACK_RESISTANCE, value(config.resistance()))
                .add(Attributes.FOLLOW_RANGE, 12).build();
    }

    public record Settings(ModConfigSpec.DoubleValue health, ModConfigSpec.DoubleValue damage, ModConfigSpec.DoubleValue armor,
            ModConfigSpec.DoubleValue speed, ModConfigSpec.DoubleValue resistance, ModConfigSpec.DoubleValue inflatedResistance, ModConfigSpec.IntValue cooldown,
            ModConfigSpec.DoubleValue capture) {}
}
