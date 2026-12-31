// Copyright (c) 2026 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish.mixin;

import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.RepairItemRecipe;
import net.minecraft.world.level.Level;
import org.glavo.mcmod.pufferfish.PufferfishColors;
import org.glavo.mcmod.pufferfish.PufferfishDurability;
import org.glavo.mcmod.pufferfish.PufferfishItems;
import org.glavo.mcmod.pufferfish.PufferfishPlease;
import org.glavo.mcmod.pufferfish.duel.PufferfishDuelRecord;
import org.glavo.mcmod.pufferfish.genetics.PufferfishGenes;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/// Preserves cultivation, genes, duel records, managed durability and dye order-independently when repairing fish weapons.
@NotNullByDefault
@Mixin(RepairItemRecipe.class)
public abstract class PufferfishRepairRecipeMixin {
    /// Rejects combining two distinct individuals carrying conflicting cultivation, genes or duel records.
    @Unique
    private static boolean pufferfishPlease$hasConflictingIndividualData(CraftingInput input) {
        int cultivated = 0;
        int records = 0;
        @Nullable PufferfishGenes seenGenes = null;
        for (var stack : input.items()) {
            if (stack.isEmpty() || !PufferfishItems.isWeapon(stack)) continue;
            if (stack.has(PufferfishPlease.CULTIVATION.get()) && ++cultivated > 1) return true;
            if (!PufferfishDuelRecord.of(stack).isEmpty() && ++records > 1) return true;
            var genes = PufferfishGenes.of(stack);
            if (!genes.isDefault()) {
                if (seenGenes == null) seenGenes = genes;
                else if (!seenGenes.equals(genes)) return true;
            }
        }
        return false;
    }

    /// Prevents silent loss or overwriting when repairing two incompatible pufferfish individuals.
    @Inject(method = "matches(Lnet/minecraft/world/item/crafting/CraftingInput;Lnet/minecraft/world/level/Level;)Z",
            at = @At("RETURN"), cancellable = true)
    private void pufferfishPlease$checkCultivation(CraftingInput input, Level level, CallbackInfoReturnable<Boolean> callback) {
        if (callback.getReturnValueZ() && pufferfishPlease$hasConflictingIndividualData(input)) {
            callback.setReturnValue(false);
        }
    }

    /// Copies unique individual metadata, resolves dye order-independently, and keeps managed durability aligned.
    @Inject(method = "assemble(Lnet/minecraft/world/item/crafting/CraftingInput;Lnet/minecraft/core/HolderLookup$Provider;)Lnet/minecraft/world/item/ItemStack;",
            at = @At("RETURN"), cancellable = true)
    private void pufferfishPlease$repairFish(CraftingInput input, HolderLookup.Provider registries, CallbackInfoReturnable<ItemStack> callback) {
        var result = callback.getReturnValue();
        if (!PufferfishItems.isWeapon(result)) return;
        if (pufferfishPlease$hasConflictingIndividualData(input)) {
            callback.setReturnValue(ItemStack.EMPTY);
            return;
        }

        @Nullable PufferfishGenes mergedGenes = null;
        @Nullable PufferfishDuelRecord mergedRecord = null;
        @Nullable PufferfishDurability.State sharedManaged = null;
        boolean managedConsistent = true;
        boolean hasAnyIngredient = false;
        @Nullable DyeColor resolvedColor = null;
        boolean colorConflict = false;

        for (var ingredient : input.items()) {
            if (ingredient.isEmpty()) continue;
            hasAnyIngredient = true;

            @Nullable var cultivation = ingredient.get(PufferfishPlease.CULTIVATION.get());
            if (cultivation != null) {
                result.set(PufferfishPlease.CULTIVATION.get(), cultivation);
            }
            var genes = PufferfishGenes.of(ingredient);
            if (!genes.isDefault()) {
                mergedGenes = genes;
            }
            var record = PufferfishDuelRecord.of(ingredient);
            if (!record.isEmpty()) {
                mergedRecord = record;
            }

            @Nullable var state = ingredient.get(PufferfishPlease.MANAGED_DURABILITY.get());
            if (managedConsistent) {
                if (state == null || !state.matches(ingredient)) {
                    managedConsistent = false;
                    sharedManaged = null;
                } else if (sharedManaged == null) {
                    sharedManaged = state;
                } else if (!sharedManaged.equals(state)) {
                    managedConsistent = false;
                    sharedManaged = null;
                }
            }

            @Nullable var color = ingredient.get(PufferfishPlease.COLOR.get());
            if (color != null && !colorConflict) {
                if (resolvedColor == null) resolvedColor = color;
                else if (resolvedColor != color) {
                    resolvedColor = null;
                    colorConflict = true;
                }
            }
        }

        result.set(DataComponents.MAX_STACK_SIZE, 1);
        if (mergedGenes != null) {
            PufferfishGenes.set(result, mergedGenes);
            int expectedMax = PufferfishDurability.maximum(result);
            result.set(DataComponents.MAX_DAMAGE, expectedMax);
            result.set(PufferfishPlease.MANAGED_DURABILITY.get(), new PufferfishDurability.State(expectedMax));
        } else if (hasAnyIngredient && managedConsistent && sharedManaged != null && sharedManaged.matches(result)) {
            result.set(PufferfishPlease.MANAGED_DURABILITY.get(), sharedManaged);
        }
        if (mergedRecord != null) {
            PufferfishDuelRecord.set(result, mergedRecord);
        }
        if (!colorConflict && resolvedColor != null) {
            if (PufferfishItems.isFlail(result)) result.set(PufferfishPlease.COLOR.get(), resolvedColor);
            else PufferfishColors.dye(result, resolvedColor);
        }
    }
}
