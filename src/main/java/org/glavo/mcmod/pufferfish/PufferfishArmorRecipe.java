// Copyright (c) 2026 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.HolderLookup;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.ShapedRecipe;
import org.glavo.mcmod.pufferfish.genetics.PufferfishGeneEffects;
import org.glavo.mcmod.pufferfish.genetics.PufferfishGenes;
import org.glavo.mcmod.pufferfish.genetics.PufferfishTrait;
import org.jetbrains.annotations.NotNullByDefault;

/// Shaped pufferfish skin armor recipe that transfers thick-skinned durability during assembly.
@NotNullByDefault
public final class PufferfishArmorRecipe extends ShapedRecipe {
    /// Wraps a vanilla shaped recipe definition while keeping its unlock and group settings.
    private PufferfishArmorRecipe(ShapedRecipe recipe) {
        super(recipe.getGroup(), recipe.category(), recipe.pattern, recipe.getResultItem(null), recipe.showNotification());
    }

    /// Applies the strongest thick-skinned trait among the skin ingredients directly during crafting assembly.
    @Override
    public ItemStack assemble(CraftingInput input, HolderLookup.Provider registries) {
        if (!pattern.matches(input)) return ItemStack.EMPTY;
        var result = super.assemble(input, registries);
        int bestThick = 0;
        for (var ingredient : input.items()) {
            if (!PufferfishSkinBlock.isSkin(ingredient)) continue;
            bestThick = Math.max(bestThick, PufferfishGenes.traitGrade(ingredient, PufferfishTrait.THICK_SKINNED));
        }
        if (bestThick > 0) {
            PufferfishGeneEffects.applyThickSkinBonus(result, bestThick);
        }
        return result;
    }

    /// Returns the registered serializer for pufferfish skin armor recipes.
    @Override
    public RecipeSerializer<?> getSerializer() {
        return PufferfishPlease.ARMOR_RECIPE.get();
    }

    /// Serializer reusing vanilla shaped recipe JSON and network codecs.
    @NotNullByDefault
    public static final class Serializer implements RecipeSerializer<PufferfishArmorRecipe> {
        /// Data-pack codec wrapping vanilla shaped recipe fields.
        @Override
        public MapCodec<PufferfishArmorRecipe> codec() {
            return ShapedRecipe.Serializer.CODEC.xmap(PufferfishArmorRecipe::new, recipe -> recipe);
        }

        /// Network codec synchronizing skin armor recipes.
        @Override
        public StreamCodec<RegistryFriendlyByteBuf, PufferfishArmorRecipe> streamCodec() {
            return ShapedRecipe.Serializer.STREAM_CODEC.map(PufferfishArmorRecipe::new, recipe -> recipe);
        }
    }
}
