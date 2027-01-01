// Copyright (c) 2027 Glavo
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
import net.minecraft.world.level.block.Block;
import org.jetbrains.annotations.NotNullByDefault;

/// Preserves the skin block used in the shaped chassis recipe.
@NotNullByDefault
public final class PufferfishChariotRecipe extends ShapedRecipe {
    /// Keeps the recipe book entry and pattern supplied by the data pack.
    private PufferfishChariotRecipe(ShapedRecipe recipe) {
        super(recipe.getGroup(), recipe.category(), recipe.pattern, recipe.getResultItem(null), recipe.showNotification());
    }

    /// Copies only the skin identity, leaving the chassis free of ingredient upgrades and names.
    @Override
    public ItemStack assemble(CraftingInput input, HolderLookup.Provider registries) {
        if (!pattern.matches(input)) return ItemStack.EMPTY;
        var chassis = super.assemble(input, registries);
        for (var stack : input.items()) {
            if (Block.byItem(stack.getItem()) instanceof PufferfishSkinBlock skin) {
                PufferfishChariotItem.setSkin(chassis, skin);
                break;
            }
        }
        return chassis;
    }

    /// Selects the same skin-aware recipe on the client and server.
    @Override
    public RecipeSerializer<?> getSerializer() {
        return PufferfishPlease.CHARIOT_RECIPE.get();
    }

    /// Uses vanilla shaped-recipe fields for data packs and synchronization.
    @NotNullByDefault
    public static final class Serializer implements RecipeSerializer<PufferfishChariotRecipe> {
        /// Data-pack representation.
        private static final MapCodec<PufferfishChariotRecipe> CODEC = ShapedRecipe.Serializer.CODEC
                .xmap(PufferfishChariotRecipe::new, recipe -> recipe);
        /// Network representation.
        private static final StreamCodec<RegistryFriendlyByteBuf, PufferfishChariotRecipe> STREAM_CODEC =
                ShapedRecipe.Serializer.STREAM_CODEC.map(PufferfishChariotRecipe::new, recipe -> recipe);

        /// Returns the data-pack codec.
        @Override public MapCodec<PufferfishChariotRecipe> codec() { return CODEC; }

        /// Returns the network codec.
        @Override public StreamCodec<RegistryFriendlyByteBuf, PufferfishChariotRecipe> streamCodec() { return STREAM_CODEC; }
    }
}
