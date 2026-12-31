// Copyright (c) 2026 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish.entity;

import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantments;
import org.glavo.mcmod.pufferfish.PufferfishDurability;
import org.glavo.mcmod.pufferfish.PufferfishEnchantments;
import org.glavo.mcmod.pufferfish.PufferfishItems;
import org.glavo.mcmod.pufferfish.PufferfishMaterial;
import org.glavo.mcmod.pufferfish.PufferfishPoison;
import org.glavo.mcmod.pufferfish.PufferfishSize;
import org.glavo.mcmod.pufferfish.PufferfishVariant;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/// Immutable aggregate of performance and trait parameters derived from a chariot's four wheel slots.
@NotNullByDefault
public record ChariotSpecs(
        int wheelCount,
        int sturdyCount,
        int heavyCount,
        int radiantCount,
        int fireResistantCount,
        int crushCapableCount,
        int maxPunchLevel,
        int colossalCount,
        int maxVolatileGrade,
        int @Unmodifiable [] mergedTraitGrades,
        double maxSpeed,
        double downhillMaxSpeed,
        double accel,
        double avgRamDamage,
        double avgDensityBonus,
        float avgScale,
        float stepHeight,
        float chassisHeight,
        float targetRoll,
        float steeringBias,
        boolean sinksInWater,
        boolean lavaProof,
        boolean canCrushWeakBlocks,
        boolean hasRadiant,
        @Nullable PufferfishPoison strongestPoison,
        double @Unmodifiable [] wheelWearDistances,
        float @Unmodifiable [] wheelEffectiveness
) {
    /// Wheel slot count on every chariot chassis.
    public static final int SLOT_COUNT = 4;

    /// Empty chassis specifications used before any wheel is equipped.
    public static final ChariotSpecs EMPTY = new ChariotSpecs(
            0, 0, 0, 0, 0, 0, 0, 0, 0,
            new int[org.glavo.mcmod.pufferfish.genetics.PufferfishTrait.values().length],
            0.0, 0.0, 0.0, 0.0, 0.0,
            1.0F, 0.6F, 1.50F, 0.0F, 0.0F,
            false, false, false, false,
            null,
            new double[] {0.0, 0.0, 0.0, 0.0},
            new float[] {0.0F, 0.0F, 0.0F, 0.0F}
    );

    /// Per-material performance table for a single equipped pufferfish wheel.
    public record WheelProfile(
            double maxSpeed,
            double downhillMaxSpeed,
            double accel,
            double blocksPerDamage,
            double ramDamage,
            boolean crushCapable,
            boolean fireResistant,
            boolean sinksInWater,
            boolean sturdy,
            boolean heavy,
            boolean radiant
    ) {}

    /// Speed, acceleration, durability, and combat profile for normal and dyed pufferfish wheels.
    private static final WheelProfile NORMAL = new WheelProfile(0.36, 0.42, 1.00, 120.0, 3.0, false, false, false, false, false, false);
    /// Profile for unwaxed copper wheels, which oxidize while driving, raining, or wading.
    private static final WheelProfile COPPER_UNWAXED = new WheelProfile(0.38, 0.44, 1.00, 150.0, 4.0, false, false, false, false, false, false);
    /// Profile for waxed copper wheels, trading oxidation for higher durability and acceleration.
    private static final WheelProfile COPPER_WAXED = new WheelProfile(0.39, 0.45, 1.05, 200.0, 4.0, false, false, false, false, false, false);
    /// Profile for iron wheels with weak-block crushing capability.
    private static final WheelProfile IRON = new WheelProfile(0.40, 0.46, 0.95, 260.0, 5.5, true, false, false, false, false, false);
    /// Profile for golden wheels: fastest soft racing tires with rapid air loss.
    private static final WheelProfile GOLDEN = new WheelProfile(0.56, 0.62, 1.45, 55.0, 3.5, false, false, false, false, false, false);
    /// Profile for diamond wheels balancing speed, durability, and ramming power.
    private static final WheelProfile DIAMOND = new WheelProfile(0.46, 0.52, 1.15, 360.0, 7.0, true, false, false, false, false, false);
    /// Profile for sturdy obsidian wheels providing explosion resistance to chassis and riders.
    private static final WheelProfile STURDY = new WheelProfile(0.38, 0.44, 0.90, 380.0, 6.5, true, false, false, true, false, false);
    /// Profile for redstone wheels that energize powered rails and lamps while rolling.
    private static final WheelProfile REDSTONE = new WheelProfile(0.43, 0.49, 1.15, 240.0, 5.0, false, false, false, false, false, false);
    /// Profile for amethyst wheels releasing resonant chime shockwaves on boost or ram impact.
    private static final WheelProfile AMETHYST = new WheelProfile(0.44, 0.50, 1.15, 310.0, 6.5, false, false, false, false, false, false);
    /// Profile for sculk wheels emitting sonar pulses and devouring nearby soul experience.
    private static final WheelProfile SCULK = new WheelProfile(0.45, 0.51, 1.10, 400.0, 8.0, true, false, false, false, false, false);
    /// Profile for netherite wheels with fire resistance and high ramming damage.
    private static final WheelProfile NETHERITE = new WheelProfile(0.48, 0.54, 1.15, 460.0, 8.5, true, true, false, false, false, false);
    /// Profile for heavy wheels that sink in water, accelerate downhill, and trigger falling smashes.
    private static final WheelProfile HEAVY = new WheelProfile(0.34, 0.62, 0.75, 520.0, 11.0, true, true, true, false, true, false);
    /// Dragon egg relic profile.
    private static final WheelProfile VOID = new WheelProfile(0.54, 0.60, 1.35, 500.0, 9.5, true, true, false, false, false, false);
    /// Profile for radiant wheels with high speed, fire resistance, and wither/glowing ram effects.
    private static final WheelProfile RADIANT = new WheelProfile(0.52, 0.58, 1.30, 460.0, 9.0, false, true, false, false, false, true);

    /// Resolves the wheel profile for a single stack, returning null when the stack is not a pufferfish.
    public static @Nullable WheelProfile profile(ItemStack stack) {
        if (!PufferfishItems.isPufferfish(stack)) return null;
        var variant = PufferfishVariant.of(stack);
        if (variant == null) return null;
        return switch (variant.material()) {
            case NORMAL -> NORMAL;
            case COPPER -> variant.waxed() ? COPPER_WAXED : COPPER_UNWAXED;
            case IRON -> IRON;
            case GOLDEN -> GOLDEN;
            case DIAMOND -> DIAMOND;
            case STURDY -> STURDY;
            case REDSTONE -> REDSTONE;
            case AMETHYST -> AMETHYST;
            case SCULK -> SCULK;
            case NETHERITE -> NETHERITE;
            case HEAVY -> HEAVY;
            case RADIANT -> RADIANT;
            case VOID -> VOID;
        };
    }

    /// Returns the effectiveness multiplier for a given wheel deflation stage (0..3).
    public static float deflationFactor(int stage) {
        return switch (Mth.clamp(stage, 0, 3)) {
            case 1 -> 0.88F;
            case 2 -> 0.72F;
            case 3 -> 0.50F;
            default -> 1.00F;
        };
    }

    /// Returns the speed multiplier imposed when fewer than four wheels are installed.
    public static double missingWheelFactor(int count) {
        return switch (Mth.clamp(count, 0, SLOT_COUNT)) {
            case 0 -> 0.0;
            case 1 -> 0.20;
            case 2 -> 0.50;
            case 3 -> 0.75;
            default -> 1.00;
        };
    }

    /// Computes aggregate chariot performance from the current four wheel stacks.
    public static ChariotSpecs compute(ItemStack @Unmodifiable [] wheels) {
        int count = 0;
        int sturdy = 0;
        int heavy = 0;
        int radiant = 0;
        int fireResistant = 0;
        int crushCapable = 0;
        int maxPunch = 0;
        int colossal = 0;
        int maxVolatile = 0;
        var mergedTraits = new int[org.glavo.mcmod.pufferfish.genetics.PufferfishTrait.values().length];
        double sumSpeed = 0.0;
        double sumDownhill = 0.0;
        double sumAccel = 0.0;
        double sumRam = 0.0;
        double sumDensity = 0.0;
        float sumScale = 0.0F;
        float sumEffect = 0.0F;
        @Nullable PufferfishPoison poison = null;
        double[] wear = new double[SLOT_COUNT];
        float[] effect = new float[SLOT_COUNT];

        for (int i = 0; i < SLOT_COUNT; i++) {
            var stack = wheels[i];
            var profile = profile(stack);
            if (profile == null) continue;
            count++;
            float effectiveness = deflationFactor(PufferfishDurability.deflationStage(stack));
            effect[i] = effectiveness;
            var genes = org.glavo.mcmod.pufferfish.genetics.PufferfishGenes.of(stack);
            var body = genes.body();
            org.glavo.mcmod.pufferfish.genetics.PufferfishGeneEffects.mergeTraitGrades(mergedTraits, genes);
            if (body == org.glavo.mcmod.pufferfish.genetics.PufferfishBodyGene.COLOSSAL) colossal++;
            int vol = genes.traitGrade(org.glavo.mcmod.pufferfish.genetics.PufferfishTrait.VOLATILE);
            maxVolatile = Math.max(maxVolatile, vol);
            int swift = genes.traitGrade(org.glavo.mcmod.pufferfish.genetics.PufferfishTrait.SWIFT);
            int plump = genes.traitGrade(org.glavo.mcmod.pufferfish.genetics.PufferfishTrait.PLUMP);
            int buoyant = genes.traitGrade(org.glavo.mcmod.pufferfish.genetics.PufferfishTrait.BUOYANT);
            double speedGene = body.chariotSpeedMultiplier()
                    * (swift == 2 ? 1.24 : swift == 1 ? 1.12 : 1.0)
                    * (plump == 2 ? 0.85 : plump == 1 ? 0.92 : 1.0);
            double downhillGene = speedGene * (buoyant == 2 ? 0.75 : buoyant == 1 ? 0.85 : 1.0);
            double accelGene = body.chariotAccelMultiplier() * (swift == 2 ? 1.30 : swift == 1 ? 1.15 : 1.0);
            wear[i] = profile.blocksPerDamage()
                    * org.glavo.mcmod.pufferfish.genetics.PufferfishGeneEffects.wearDistanceMultiplier(stack);
            sumEffect += effectiveness;
            sumSpeed += profile.maxSpeed() * effectiveness * speedGene;
            sumDownhill += profile.downhillMaxSpeed() * effectiveness * downhillGene;
            sumAccel += profile.accel() * effectiveness * accelGene;
            sumRam += profile.ramDamage() * body.chariotRamMultiplier();
            int density = PufferfishEnchantments.storedLevel(stack, Enchantments.DENSITY);
            if (density > 0) sumDensity += 0.5 + 0.5 * density;
            maxPunch = Math.max(maxPunch, PufferfishEnchantments.storedLevel(stack, Enchantments.PUNCH));
            sumScale += PufferfishSize.chariotWheelScale(stack);
            if (profile.sturdy()) sturdy++;
            if (profile.heavy()) heavy++;
            if (profile.radiant()) radiant++;
            if (profile.fireResistant()) fireResistant++;
            if (profile.crushCapable()) crushCapable++;
            poison = PufferfishPoison.strongest(poison, PufferfishPoison.of(stack));
        }

        if (count == 0) return EMPTY;

        double missingFactor = missingWheelFactor(count);
        double maxSpeed = (sumSpeed / count) * missingFactor;
        double downhill = (sumDownhill / count) * missingFactor;
        double accel = (sumAccel / count) * missingFactor;
        double avgRam = sumRam / count;
        double avgDensity = sumDensity / count;
        float avgScale = sumScale / count;
        // Every drivable chassis clears a full block. Larger wheels retain clearance up to 1.1 blocks.
        float stepHeight = 1.0F + 0.1F * Mth.clamp((avgScale - 1.0F) / 0.5F, 0.0F, 1.0F);
        float chassisHeight = Mth.clamp(1.50F + (avgScale - 1.0F) * 0.55F, 1.50F, 2.10F);

        // Compare left (slots 0, 2) vs right (slots 1, 3) wheel effectiveness for lean and gentle pull.
        float leftPower = effect[0] * (wheels[0].isEmpty() ? 0.0F : PufferfishSize.chariotWheelScale(wheels[0]))
                + effect[2] * (wheels[2].isEmpty() ? 0.0F : PufferfishSize.chariotWheelScale(wheels[2]));
        float rightPower = effect[1] * (wheels[1].isEmpty() ? 0.0F : PufferfishSize.chariotWheelScale(wheels[1]))
                + effect[3] * (wheels[3].isEmpty() ? 0.0F : PufferfishSize.chariotWheelScale(wheels[3]));
        float imbalance = leftPower - rightPower;
        float targetRoll = Mth.clamp(imbalance * 8.0F, -14.0F, 14.0F);
        // Pull gently toward the weaker side; a lone wheel pulls more noticeably.
        float steeringBias = count == 1 ? Mth.clamp(imbalance * 2.4F, -3.0F, 3.0F)
                : Mth.clamp(imbalance * 0.75F, -1.6F, 1.6F);

        boolean sinks = heavy * 2 >= count;
        boolean lavaProof = count == SLOT_COUNT && fireResistant == SLOT_COUNT;
        boolean canCrush = crushCapable > 0 || colossal >= 2;

        return new ChariotSpecs(
                count, sturdy, heavy, radiant, fireResistant, crushCapable, maxPunch, colossal, maxVolatile, mergedTraits.clone(),
                maxSpeed, downhill, accel, avgRam, avgDensity,
                avgScale, stepHeight, chassisHeight, targetRoll, steeringBias,
                sinks, lavaProof, canCrush, radiant > 0,
                poison, wear, effect
        );
    }

    /// Returns the strongest expressed grade (0, 1 or 2) of the requested trait across all equipped wheels.
    public int traitGrade(org.glavo.mcmod.pufferfish.genetics.PufferfishTrait trait) {
        return mergedTraitGrades[trait.ordinal()];
    }

    /// Returns whether any equipped wheel expresses at least one functional gene trait.
    public boolean hasAnyTrait() {
        for (int grade : mergedTraitGrades) {
            if (grade > 0) return true;
        }
        return false;
    }

    /// Returns whether the chariot carries enough sturdy wheels to resist all explosions.
    public boolean blastProofChassis() {
        return sturdyCount >= SLOT_COUNT;
    }

    /// Returns the explosion damage multiplier for the chariot chassis itself.
    public float chassisExplosionMultiplier() {
        return Math.max(0.0F, 1.0F - 0.20F * sturdyCount);
    }

    /// Returns the explosion damage multiplier for entities riding this chariot.
    public float riderExplosionMultiplier() {
        return Math.max(0.0F, 1.0F - 0.15F * sturdyCount);
    }

    /// Returns true when the given stack's material is resistant to lava and fire.
    public static boolean isFireResistant(ItemStack stack) {
        var variant = PufferfishVariant.of(stack);
        return variant != null && variant.material().fireResistant();
    }

    /// Returns true when the given stack is a heavy pufferfish wheel.
    public static boolean isHeavyWheel(ItemStack stack) {
        var variant = PufferfishVariant.of(stack);
        return variant != null && variant.material() == PufferfishMaterial.HEAVY;
    }
}
