// Copyright (c) 2026 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish.entity;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantments;
import org.glavo.mcmod.pufferfish.PufferfishCultivation;
import org.glavo.mcmod.pufferfish.PufferfishEnchantments;
import org.glavo.mcmod.pufferfish.PufferfishPlease;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;

/// Shared Mending repair and cultivation experience advancement for vehicle-mounted pufferfish items.
@NotNullByDefault
final class VehicleExperienceHelper {
    /// Static vehicle experience helper class only.
    private VehicleExperienceHelper() {}

    /// Applies Mending repair, cultivation experience, conduit promotion, and promotion announcement to one stack.
    static boolean apply(ServerPlayer player, ItemStack stack, int amount, boolean inConduitRange, int cultivationAward) {
        boolean changed = false;
        if (stack.isDamaged() && PufferfishEnchantments.storedLevel(stack, Enchantments.MENDING) > 0) {
            int repair = Math.min(stack.getDamageValue(), amount * 2);
            stack.setDamageValue(stack.getDamageValue() - repair);
            changed = true;
        }
        @Nullable var cultivation = stack.get(PufferfishPlease.CULTIVATION.get());
        if (cultivation != null) {
            var updated = cultivation.addExperience(cultivationAward);
            if (inConduitRange) updated = updated.advanceAtConduit();
            stack.set(PufferfishPlease.CULTIVATION.get(), updated);
            PufferfishCultivation.announcePromotion(player, stack, cultivation.level());
            changed = true;
        }
        return changed;
    }
}
