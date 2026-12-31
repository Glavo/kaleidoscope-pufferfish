// Copyright (c) 2026 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish.genetics;

import com.mojang.serialization.Codec;
import io.netty.buffer.ByteBuf;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.util.StringRepresentable;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;

/// Five discrete body-size genes with cross-form visual scaling and trade-off multipliers.
@NotNullByDefault
public enum PufferfishBodyGene implements StringRepresentable {
    /// Miniature agile variant trading durability and damage for speed.
    PYGMY("pygmy", 0, 0.68F, ChatFormatting.AQUA,
            0.70, 0.85, 1.20, 0.75, 1.15, 0.75,
            1.25, 1.14, 1.20, 0.75, 0.0,
            1.15, -18, 1.06, 0.0, 1.15, 0.75,
            0.0, 0.0, 0.0),
    /// Slightly smaller variant favoring agility over bulk.
    SMALL("small", 1, 0.84F, ChatFormatting.BLUE,
            0.85, 0.93, 1.10, 0.88, 1.07, 0.88,
            1.12, 1.07, 1.10, 0.88, 0.0,
            1.07, -8, 1.03, 0.0, 1.07, 0.88,
            0.0, 0.0, 0.0),
    /// Balanced baseline body size (never written as a standalone component).
    NORMAL("normal", 2, 1.00F, ChatFormatting.GRAY,
            1.00, 1.00, 1.00, 1.00, 1.00, 1.00,
            1.00, 1.00, 1.00, 1.00, 0.0,
            1.00, 0, 1.00, 0.0, 1.00, 1.00,
            0.0, 0.0, 0.0),
    /// Oversized sturdy variant boosting health, impact, capacity and cutting yield.
    LARGE("large", 3, 1.32F, ChatFormatting.GOLD,
            1.45, 1.12, 0.90, 1.15, 0.91, 1.25,
            0.90, 0.94, 0.92, 1.25, 0.2,
            0.94, 24, 0.96, 0.12, 0.94, 1.25,
            0.35, 0.0, 0.35),
    /// Colossal powerhouse with double cut yield, crushing mass and wind-stable balloon lift.
    COLOSSAL("colossal", 4, 1.72F, ChatFormatting.LIGHT_PURPLE,
            2.10, 1.25, 0.78, 1.35, 0.82, 1.60,
            0.78, 0.86, 0.82, 1.55, 0.2,
            0.88, 55, 0.92, 0.25, 0.88, 1.60,
            0.85, 0.25, 1.00);

    /// Data-pack and NBT codec keyed by serialized name.
    public static final Codec<PufferfishBodyGene> CODEC = StringRepresentable.fromEnum(PufferfishBodyGene::values);
    /// Compact network codec encoding the body index.
    public static final StreamCodec<ByteBuf, PufferfishBodyGene> STREAM_CODEC =
            ByteBufCodecs.idMapper(PufferfishBodyGene::byIndex, PufferfishBodyGene::index);

    /// Serialized lowercase identifier.
    private final String id;
    /// Stable ordinal index in 0..4 used for breeding interpolation and caches.
    private final int index;
    /// Base visual and physics scale multiplier before cultivation clamping.
    private final float scale;
    /// Tooltip accent color.
    private final ChatFormatting color;
    /// Live fish maximum health multiplier.
    private final double healthMultiplier;
    /// Weapon melee and thrown base damage multiplier.
    private final double weaponDamageMultiplier;
    /// Weapon melee attack speed multiplier.
    private final double attackSpeedMultiplier;
    /// Shared fish throw cooldown multiplier.
    private final double throwCooldownMultiplier;
    /// Thrown fish launch speed multiplier.
    private final double throwSpeedMultiplier;
    /// Fish weapon durability cap multiplier.
    private final double durabilityMultiplier;
    /// Live fish swimming speed multiplier.
    private final double swimSpeedMultiplier;
    /// Chariot top speed multiplier.
    private final double chariotSpeedMultiplier;
    /// Chariot acceleration multiplier.
    private final double chariotAccelMultiplier;
    /// Chariot ramming damage multiplier.
    private final double chariotRamMultiplier;
    /// Additional chariot step height in blocks.
    private final double chariotStepBonus;
    /// Balloon horizontal speed multiplier.
    private final double balloonSpeedMultiplier;
    /// Additive balloon altitude ceiling offset in blocks.
    private final int balloonCeilingBonus;
    /// Player movement speed multiplier when worn on the head.
    private final double headSpeedMultiplier;
    /// Additive knockback resistance when worn on the head.
    private final double headKnockbackResistance;
    /// Create pufferfish engine RPM output multiplier.
    private final double engineSpeedMultiplier;
    /// Create pufferfish engine stress capacity multiplier.
    private final double engineCapacityMultiplier;
    /// Extra horizontal knockback bonus on melee, thrown and flail hits.
    private final double weaponKnockbackBonus;
    /// Extra flail head hit radius in blocks.
    private final double flailHitRadiusBonus;
    /// Probability of gaining an extra cut item on the processing table (1.0 = guaranteed double).
    private final double extraCutChance;

    /// Constructs a body-gene constant with all balanced cross-form modifiers.
    PufferfishBodyGene(
            String id, int index, float scale, ChatFormatting color,
            double healthMultiplier, double weaponDamageMultiplier, double attackSpeedMultiplier,
            double throwCooldownMultiplier, double throwSpeedMultiplier, double durabilityMultiplier,
            double swimSpeedMultiplier, double chariotSpeedMultiplier, double chariotAccelMultiplier,
            double chariotRamMultiplier, double chariotStepBonus,
            double balloonSpeedMultiplier, int balloonCeilingBonus,
            double headSpeedMultiplier, double headKnockbackResistance,
            double engineSpeedMultiplier, double engineCapacityMultiplier,
            double weaponKnockbackBonus, double flailHitRadiusBonus, double extraCutChance
    ) {
        this.id = id;
        this.index = index;
        this.scale = scale;
        this.color = color;
        this.healthMultiplier = healthMultiplier;
        this.weaponDamageMultiplier = weaponDamageMultiplier;
        this.attackSpeedMultiplier = attackSpeedMultiplier;
        this.throwCooldownMultiplier = throwCooldownMultiplier;
        this.throwSpeedMultiplier = throwSpeedMultiplier;
        this.durabilityMultiplier = durabilityMultiplier;
        this.swimSpeedMultiplier = swimSpeedMultiplier;
        this.chariotSpeedMultiplier = chariotSpeedMultiplier;
        this.chariotAccelMultiplier = chariotAccelMultiplier;
        this.chariotRamMultiplier = chariotRamMultiplier;
        this.chariotStepBonus = chariotStepBonus;
        this.balloonSpeedMultiplier = balloonSpeedMultiplier;
        this.balloonCeilingBonus = balloonCeilingBonus;
        this.headSpeedMultiplier = headSpeedMultiplier;
        this.headKnockbackResistance = headKnockbackResistance;
        this.engineSpeedMultiplier = engineSpeedMultiplier;
        this.engineCapacityMultiplier = engineCapacityMultiplier;
        this.weaponKnockbackBonus = weaponKnockbackBonus;
        this.flailHitRadiusBonus = flailHitRadiusBonus;
        this.extraCutChance = extraCutChance;
    }

    @Override
    public String getSerializedName() {
        return id;
    }

    /// Returns the stable index in range 0..4.
    public int index() {
        return index;
    }

    /// Returns the base visual and physical scale multiplier.
    public float scale() {
        return scale;
    }

    /// Returns the tooltip highlight color for this body gene.
    public ChatFormatting color() {
        return color;
    }

    /// Returns the live fish maximum health multiplier.
    public double healthMultiplier() {
        return healthMultiplier;
    }

    /// Returns the weapon melee and thrown damage multiplier.
    public double weaponDamageMultiplier() {
        return weaponDamageMultiplier;
    }

    /// Returns the weapon melee attack speed multiplier.
    public double attackSpeedMultiplier() {
        return attackSpeedMultiplier;
    }

    /// Returns the fish throw cooldown multiplier.
    public double throwCooldownMultiplier() {
        return throwCooldownMultiplier;
    }

    /// Returns the thrown fish launch velocity multiplier.
    public double throwSpeedMultiplier() {
        return throwSpeedMultiplier;
    }

    /// Returns the weapon durability cap multiplier.
    public double durabilityMultiplier() {
        return durabilityMultiplier;
    }

    /// Returns the live fish swim speed multiplier.
    public double swimSpeedMultiplier() {
        return swimSpeedMultiplier;
    }

    /// Returns the chariot top speed multiplier.
    public double chariotSpeedMultiplier() {
        return chariotSpeedMultiplier;
    }

    /// Returns the chariot acceleration multiplier.
    public double chariotAccelMultiplier() {
        return chariotAccelMultiplier;
    }

    /// Returns the chariot ramming damage multiplier.
    public double chariotRamMultiplier() {
        return chariotRamMultiplier;
    }

    /// Returns additional chariot step height in blocks.
    public double chariotStepBonus() {
        return chariotStepBonus;
    }

    /// Returns the balloon horizontal speed multiplier.
    public double balloonSpeedMultiplier() {
        return balloonSpeedMultiplier;
    }

    /// Returns the additive balloon ceiling offset in blocks.
    public int balloonCeilingBonus() {
        return balloonCeilingBonus;
    }

    /// Returns the headgear movement speed multiplier.
    public double headSpeedMultiplier() {
        return headSpeedMultiplier;
    }

    /// Returns the additive headgear knockback resistance.
    public double headKnockbackResistance() {
        return headKnockbackResistance;
    }

    /// Returns the Create engine RPM output multiplier.
    public double engineSpeedMultiplier() {
        return engineSpeedMultiplier;
    }

    /// Returns the Create engine stress capacity multiplier.
    public double engineCapacityMultiplier() {
        return engineCapacityMultiplier;
    }

    /// Returns the extra horizontal knockback applied on weapon hits.
    public double weaponKnockbackBonus() {
        return weaponKnockbackBonus;
    }

    /// Returns the extra flail head hit radius in blocks.
    public double flailHitRadiusBonus() {
        return flailHitRadiusBonus;
    }

    /// Returns the probability of yielding an extra sashimi or skin output when cut.
    public double extraCutChance() {
        return extraCutChance;
    }

    /// Returns the localized display name of this body gene.
    public Component displayName() {
        return Component.translatable("gene.pufferfish_please.body." + id).withStyle(color);
    }

    /// Returns the translation key summarizing this body gene's pros and trade-offs.
    public String summaryKey() {
        return "gene.pufferfish_please.body." + id + ".desc";
    }

    /// Looks up a body gene by ordinal index, clamping out-of-range values into 0..4.
    public static PufferfishBodyGene byIndex(int index) {
        var values = values();
        return values[Math.max(0, Math.min(values.length - 1, index))];
    }

    /// Looks up a body gene by serialized lowercase name, returning null when unknown.
    @Nullable
    public static PufferfishBodyGene byName(String name) {
        for (var value : values()) {
            if (value.id.equalsIgnoreCase(name)) return value;
        }
        return null;
    }
}
