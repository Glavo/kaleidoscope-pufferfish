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

/// Eight functional pufferfish gene traits conferring cross-form bonuses and trade-offs at grades I and II.
@NotNullByDefault
public enum PufferfishTrait implements StringRepresentable {
    /// Air-sac buoyancy: slow falling, low-gravity throws, balloon lift and jump aura.
    BUOYANT("buoyant", ChatFormatting.WHITE, true),
    /// Bioluminescent glow: night vision, lit displays, and blindness immunity.
    LUMINOUS("luminous", ChatFormatting.YELLOW, true),
    /// Hyper-toxic glands: poison immunity, higher lethal conversion, venom aura and strength food.
    VENOMOUS("venomous", ChatFormatting.DARK_GREEN, true),
    /// Reinforced hide: higher durability, armor/toughness, blast resistance and durable skin drops.
    THICK_SKINNED("thick_skinned", ChatFormatting.GRAY, false),
    /// Hydrodynamic fins: faster swimming, mining, vehicles, engine RPM and speed food.
    SWIFT("swift", ChatFormatting.AQUA, true),
    /// High-pressure temperament: extra thorns, stronger pump/boost thrust, splash blasts and lower burst cap.
    VOLATILE("volatile", ChatFormatting.RED, false),
    /// Rich plump flesh: faster cultivation, faster nearby breeding, extra sashimi and regeneration food.
    PLUMP("plump", ChatFormatting.LIGHT_PURPLE, true),
    /// Golden fortune: luck attribute, lucky aura, bonus mob XP and luck food.
    LUCKY("lucky", ChatFormatting.GOLD, true);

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

    /// Constructs a functional trait constant.
    PufferfishTrait(String id, ChatFormatting color, boolean edible) {
        this.id = id;
        this.color = color;
        this.edible = edible;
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
}
