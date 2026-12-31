// Copyright (c) 2026 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish.entity;

import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.Level;
import org.glavo.mcmod.pufferfish.PufferfishCultivation;
import org.glavo.mcmod.pufferfish.PufferfishDurability;
import org.glavo.mcmod.pufferfish.PufferfishEnchantments;
import org.glavo.mcmod.pufferfish.PufferfishItems;
import org.glavo.mcmod.pufferfish.PufferfishMaterial;
import org.glavo.mcmod.pufferfish.PufferfishPlease;
import org.glavo.mcmod.pufferfish.PufferfishPoison;
import org.glavo.mcmod.pufferfish.PufferfishSize;
import org.glavo.mcmod.pufferfish.PufferfishVariant;
import org.glavo.mcmod.pufferfish.shoal.PelagicShoal;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;

/// Immutable flight, ceiling, durability and trait specification derived from a balloon's pufferfish envelope.
@NotNullByDefault
public record BalloonSpecs(
        boolean equipped,
        double horizontalSpeed,
        double climbSpeed,
        double underwaterHorizontalSpeed,
        double underwaterClimbSpeed,
        int ceilingAboveSea,
        double blocksPerDamage,
        int deflationStage,
        int rankIndex,
        int windBurstLevel,
        int channelingLevel,
        float visualScale,
        float entityHeight,
        boolean iron,
        boolean sturdy,
        boolean netherite,
        boolean radiant,
        boolean heavy,
        boolean fireResistant,
        boolean windStable,
        boolean unwaxedCopper,
        @Nullable PufferfishPoison poison
) {
    /// Empty basket specifications when no pufferfish envelope is installed.
    public static final BalloonSpecs EMPTY = new BalloonSpecs(
            false, 0.0, 0.0, 0.0, 0.0, 0, 0.0, 0, 0, 0, 0,
            1.0F, 2.2F, false, false, false, false, false, false, false, false, null
    );

    /// Per-material raw flight performance table before rank, deflation and weather modifiers.
    @NotNullByDefault
    private record Profile(double speed, double climb, int ceiling, double wear,
                           boolean iron, boolean sturdy, boolean netherite, boolean radiant, boolean heavy) {}

    /// Profile for normal and 16 dyed pufferfish envelopes.
    private static final Profile NORMAL = new Profile(0.24, 0.15, 110, 180.0, false, false, false, false, false);
    /// Profile for unwaxed copper envelopes, which oxidize faster in rain and Pufferfish Rain.
    private static final Profile COPPER_UNWAXED = new Profile(0.23, 0.14, 115, 220.0, false, false, false, false, false);
    /// Profile for waxed copper envelopes with extended touring durability.
    private static final Profile COPPER_WAXED = new Profile(0.25, 0.15, 120, 320.0, false, false, false, false, false);
    /// Profile for iron envelopes that halve incoming projectile damage.
    private static final Profile IRON = new Profile(0.22, 0.13, 110, 340.0, true, false, false, false, false);
    /// Profile for golden racing envelopes with rapid air loss.
    private static final Profile GOLDEN = new Profile(0.36, 0.24, 135, 70.0, false, false, false, false, false);
    /// Profile for diamond high-altitude touring envelopes.
    private static final Profile DIAMOND = new Profile(0.30, 0.19, 165, 460.0, false, false, false, false, false);
    /// Profile for sturdy obsidian armored envelopes.
    private static final Profile STURDY = new Profile(0.22, 0.13, 125, 480.0, false, true, false, false, false);
    /// Profile for redstone signal envelopes with steady hovering.
    private static final Profile REDSTONE = new Profile(0.26, 0.16, 130, 260.0, false, false, false, false, false);
    /// Profile for amethyst resonant envelopes.
    private static final Profile AMETHYST = new Profile(0.28, 0.18, 150, 340.0, false, false, false, false, false);
    /// Profile for sculk deep-sea sonar envelopes.
    private static final Profile SCULK = new Profile(0.30, 0.19, 175, 460.0, false, false, false, false, false);
    /// Profile for netherite thermal-lift envelopes immune to fire.
    private static final Profile NETHERITE = new Profile(0.31, 0.20, 175, 560.0, false, false, true, false, false);
    /// Dragon egg relic profile.
    private static final Profile VOID = new Profile(0.36, 0.24, 240, 600.0, false, false, false, false, false);
    /// Profile for radiant starlight envelopes reaching the sky ceiling.
    private static final Profile RADIANT = new Profile(0.35, 0.23, 230, 560.0, false, false, false, true, false);
    /// Profile for the heavy bathyscaphe easter egg: grounded in air, agile underwater.
    private static final Profile HEAVY = new Profile(0.06, 0.0, 0, 600.0, false, false, false, false, true);

    /// Returns the effectiveness multiplier corresponding to a deflation stage (0..3).
    public static float deflationFactor(int stage) {
        return switch (Mth.clamp(stage, 0, 3)) {
            case 1 -> 0.90F;
            case 2 -> 0.72F;
            case 3 -> 0.45F;
            default -> 1.00F;
        };
    }

    /// Computes baseline sea level for the supplied dimension.
    public static int baseSeaLevel(Level level) {
        var dim = level.dimension();
        if (dim == PelagicShoal.LEVEL) return PelagicShoal.SEA_LEVEL;
        if (dim == Level.NETHER) return 32;
        if (dim == Level.END) return 64;
        return 63;
    }

    /// Computes the capped world-space flight ceiling for this balloon in the given level.
    public int maxAltitude(Level level, int configOffset) {
        if (!equipped || heavy) return level.getMinBuildHeight();
        int raw = baseSeaLevel(level) + ceilingAboveSea + configOffset;
        return Math.min(level.getMaxBuildHeight() - 8, raw);
    }

    /// Resolves specifications from the equipped balloon pufferfish stack.
    public static BalloonSpecs compute(ItemStack stack) {
        if (!PufferfishItems.isPufferfish(stack)) return EMPTY;
        var variant = PufferfishVariant.of(stack);
        if (variant == null) return EMPTY;
        var profile = switch (variant.material()) {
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
        int stage = PufferfishDurability.deflationStage(stack);
        float effectiveness = deflationFactor(stage);
        @Nullable PufferfishCultivation cultivation = stack.get(PufferfishPlease.CULTIVATION.get());
        int rank = cultivation == null ? 0 : cultivation.level().ordinal();
        double rankClimbMult = 1.0 + 0.04 * rank;
        int windBurst = PufferfishEnchantments.storedLevel(stack, Enchantments.WIND_BURST);
        int channeling = PufferfishEnchantments.storedLevel(stack, Enchantments.CHANNELING);
        var genes = org.glavo.mcmod.pufferfish.genetics.PufferfishGenes.of(stack);
        var body = genes.body();
        int buoyant = genes.traitGrade(org.glavo.mcmod.pufferfish.genetics.PufferfishTrait.BUOYANT);
        int swift = genes.traitGrade(org.glavo.mcmod.pufferfish.genetics.PufferfishTrait.SWIFT);
        int plump = genes.traitGrade(org.glavo.mcmod.pufferfish.genetics.PufferfishTrait.PLUMP);
        int vol = genes.traitGrade(org.glavo.mcmod.pufferfish.genetics.PufferfishTrait.VOLATILE);
        double geneClimb = (buoyant == 2 ? 1.38 : buoyant == 1 ? 1.20 : 1.0) * (vol == 2 ? 1.50 : vol == 1 ? 1.25 : 1.0);
        double geneSpeed = body.balloonSpeedMultiplier()
                * (buoyant == 2 ? 1.28 : buoyant == 1 ? 1.15 : 1.0)
                * (swift == 2 ? 1.22 : swift == 1 ? 1.12 : 1.0)
                * (plump == 2 ? 0.85 : plump == 1 ? 0.92 : 1.0);
        double climb = profile.heavy() ? 0.0 : profile.climb() * rankClimbMult * effectiveness * (1.0 + 0.15 * windBurst) * geneClimb;
        if (stage >= 3) climb = 0.0;
        double speed = profile.speed() * effectiveness * geneSpeed;
        int ceiling = profile.heavy() ? 0 : Math.max(10,
                Math.round((profile.ceiling() + rank * 14 + body.balloonCeilingBonus()) * (stage == 1 ? 0.90F : stage >= 2 ? 0.65F : 1.0F)));
        double wear = profile.wear() * org.glavo.mcmod.pufferfish.genetics.PufferfishGeneEffects.wearDistanceMultiplier(stack);
        float sizeScale = PufferfishSize.balloonVisualScale(stack);
        float height = Mth.clamp(2.2F + 2.4F * sizeScale, 4.2F, 6.6F);
        boolean fireResistant = variant.material().fireResistant();
        boolean windStable = profile == VOID || profile.sturdy() || profile.netherite() || profile.radiant() || profile.heavy()
                || body == org.glavo.mcmod.pufferfish.genetics.PufferfishBodyGene.COLOSSAL;
        boolean unwaxedCopper = variant.material() == PufferfishMaterial.COPPER && !variant.waxed();

        return new BalloonSpecs(
                true, speed, climb,
                profile.heavy() ? 0.26 : speed * 0.45,
                profile.heavy() ? 0.16 : 0.0,
                ceiling, wear, stage, rank, windBurst, channeling,
                sizeScale, height,
                profile.iron(), profile.sturdy(), profile.netherite(), profile.radiant(), profile.heavy(),
                fireResistant, windStable, unwaxedCopper, PufferfishPoison.of(stack)
        );
    }
}
