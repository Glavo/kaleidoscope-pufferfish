// Copyright (c) 2026 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish.umbrella;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.ShapedRecipe;
import org.glavo.mcmod.pufferfish.PufferfishPlease;
import org.glavo.mcmod.pufferfish.PufferfishSkinBlock;
import org.glavo.mcmod.pufferfish.genetics.PufferfishGeneEffects;
import org.glavo.mcmod.pufferfish.genetics.PufferfishGenes;
import org.glavo.mcmod.pufferfish.genetics.PufferfishTrait;
import org.jetbrains.annotations.NotNullByDefault;

/// Inherits the strongest skin tier and thick hide independently.
@NotNullByDefault
public final class PufferfishUmbrellaRecipe extends ShapedRecipe {
    /// Preserves the vanilla pattern and unlock settings.
    private PufferfishUmbrellaRecipe(ShapedRecipe recipe) {
        super(recipe.getGroup(), recipe.category(), recipe.pattern, recipe.getResultItem(null), recipe.showNotification());
    }

    /// Each tier adds one percent durability before the thick hide multiplier.
    @Override
    public ItemStack assemble(CraftingInput input, HolderLookup.Provider registries) {
        if (!pattern.matches(input)) return ItemStack.EMPTY;
        var result = super.assemble(input, registries);
        int thick = 0;
        for (var skin : input.items()) {
            if (!PufferfishSkinBlock.isSkin(skin)) continue;
            var tier = skin.getOrDefault(PufferfishPlease.SKIN_LEVEL.get(), org.glavo.mcmod.pufferfish.PufferfishLevel.LEVEL_0);
            if (tier.number() > PufferfishUmbrellaItem.tier(result)) result.set(PufferfishPlease.SKIN_LEVEL.get(), tier);
            int grade = PufferfishGenes.traitGrade(skin, PufferfishTrait.THICK_SKINNED);
            if (grade > thick) {
                thick = grade;
                PufferfishGenes.set(result, PufferfishGenes.of(skin).forSkin());
            }
        }
        int tier = PufferfishUmbrellaItem.tier(result);
        if (tier > 0) result.set(DataComponents.MAX_DAMAGE, (int) Math.round(result.getMaxDamage() * (1.0 + tier * 0.01)));
        PufferfishGeneEffects.applyThickSkinBonus(result, thick);
        return result;
    }

    /// Uses the umbrella serializer for recipe synchronization.
    @Override
    public RecipeSerializer<?> getSerializer() {
        return PufferfishPlease.UMBRELLA_RECIPE.get();
    }

    /// Vanilla shaped recipe format with custom assembly.
    @NotNullByDefault
    public static final class Serializer implements RecipeSerializer<PufferfishUmbrellaRecipe> {
        /// Data pack format.
        @Override
        public MapCodec<PufferfishUmbrellaRecipe> codec() {
            return ShapedRecipe.Serializer.CODEC.xmap(PufferfishUmbrellaRecipe::new, recipe -> recipe);
        }

        /// Recipe book synchronization.
        @Override
        public StreamCodec<RegistryFriendlyByteBuf, PufferfishUmbrellaRecipe> streamCodec() {
            return ShapedRecipe.Serializer.STREAM_CODEC.map(PufferfishUmbrellaRecipe::new, recipe -> recipe);
        }
    }
}
