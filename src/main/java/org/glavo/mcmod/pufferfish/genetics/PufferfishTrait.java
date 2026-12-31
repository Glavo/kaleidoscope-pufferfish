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

/// Eight functional pufferfish gene traits organized with three mutually exclusive pairs.
@NotNullByDefault
public enum PufferfishTrait implements StringRepresentable {
    /// Air-sac buoyancy: slow falling, low-gravity throws, balloon lift and jump aura.
    BUOYANT("buoyant", ChatFormatting.WHITE, true, ExclusionGroup.INTERNAL_SAC),
    /// Bioluminescent glow: night vision, lit displays, and blindness immunity.
    LUMINOUS("luminous", ChatFormatting.YELLOW, true, ExclusionGroup.NONE),
    /// Hyper-toxic glands: poison immunity, higher lethal conversion, venom aura and strength food.
    VENOMOUS("venomous", ChatFormatting.DARK_GREEN, true, ExclusionGroup.INTERNAL_SAC),
    /// Reinforced hide: higher durability, armor/toughness, blast resistance and durable skin drops.
    THICK_SKINNED("thick_skinned", ChatFormatting.GRAY, false, ExclusionGroup.HIDE_MOBILITY),
    /// Hydrodynamic fins: faster swimming, mining, vehicles, engine RPM and speed food.
    SWIFT("swift", ChatFormatting.AQUA, true, ExclusionGroup.HIDE_MOBILITY),
    /// High-pressure temperament: extra thorns, stronger pump/boost thrust, splash blasts and lower burst cap.
    VOLATILE("volatile", ChatFormatting.RED, false, ExclusionGroup.TEMPERAMENT),
    /// Rich plump flesh: faster cultivation, faster nearby breeding, extra sashimi and regeneration food.
    PLUMP("plump", ChatFormatting.LIGHT_PURPLE, true, ExclusionGroup.TEMPERAMENT),
    /// Golden fortune: luck attribute, lucky aura, bonus mob XP and luck food.
    LUCKY("lucky", ChatFormatting.GOLD, true, ExclusionGroup.NONE);

    /// Data-pack and NBT codec keyed by serialized name.
    public static final Codec<PufferfishTrait> CODEC = StringRepresentable.fromEnum(PufferfishTrait::values);
    /// Compact network codec encoding the trait ordinal.
    public static final StreamCodec<ByteBuf, PufferfishTrait> STREAM_CODEC =
            ByteBufCodecs.idMapper(index -> values()[Math.max(0, Math.min(values().length - 1, index))], Enum::ordinal);

    /// Serialized lowercase identifier.
    private final String id;
    /// Tooltip accent color.
    private final ChatFormatting color;
    /// Whether this trait transfers onto cut sashimi as a culinary flavor buff.
    private final boolean edible;
    /// Mutually exclusive biological grouping preventing opposing traits from coexisting dominantly.
    private final ExclusionGroup exclusionGroup;

    /// Constructs a functional trait constant.
    PufferfishTrait(String id, ChatFormatting color, boolean edible, ExclusionGroup exclusionGroup) {
        this.id = id;
        this.color = color;
        this.edible = edible;
        this.exclusionGroup = exclusionGroup;
    }

    @Override
    public String getSerializedName() {
        return id;
    }

    /// Returns the tooltip highlight color.
    public ChatFormatting color() {
        return color;
    }

    /// Returns whether this trait carries over to cut pufferfish sashimi.
    public boolean isEdible() {
        return edible;
    }

    /// Returns the biological exclusion group governing conflicts with other traits.
    public ExclusionGroup exclusionGroup() {
        return exclusionGroup;
    }

    /// Returns whether this trait cannot coexist in the dominant list with the supplied trait.
    public boolean conflictsWith(PufferfishTrait other) {
        return other != this
                && exclusionGroup != ExclusionGroup.NONE
                && exclusionGroup == other.exclusionGroup;
    }

    /// Returns the opposing mutually exclusive trait, or null when this trait is freely stackable.
    @Nullable
    public PufferfishTrait rival() {
        if (exclusionGroup == ExclusionGroup.NONE) return null;
        for (var candidate : values()) {
            if (candidate != this && candidate.exclusionGroup == exclusionGroup) {
                return candidate;
            }
        }
        return null;
    }

    /// Returns the base localized name of this trait.
    public Component displayName() {
        return Component.translatable("gene.pufferfish_please.trait." + id).withStyle(color);
    }

    /// Returns the localized trait name suffixed with Roman numeral grade I or II.
    public Component displayName(int grade) {
        String numeral = grade >= 2 ? "II" : "I";
        return Component.translatable("gene.pufferfish_please.trait.graded",
                Component.translatable("gene.pufferfish_please.trait." + id), numeral).withStyle(color);
    }

    /// Returns the translation key summarizing this trait's benefits and trade-offs.
    public String summaryKey() {
        return "gene.pufferfish_please.trait." + id + ".desc";
    }

    /// Looks up a trait by serialized lowercase name, returning null when unknown.
    @Nullable
    public static PufferfishTrait byName(String name) {
        for (var value : values()) {
            if (value.id.equalsIgnoreCase(name)) return value;
        }
        return null;
    }

    /// Biological exclusion groupings limiting opposing dominant trait pairs.
    public enum ExclusionGroup {
        /// Freely combinable with any other trait.
        NONE,
        /// Thick hide versus hydrodynamic swift fins.
        HIDE_MOBILITY,
        /// Volatile pressurized temperament versus plump gentle constitution.
        TEMPERAMENT,
        /// Giant buoyancy air-sac versus dense venom glands.
        INTERNAL_SAC
    }
}
