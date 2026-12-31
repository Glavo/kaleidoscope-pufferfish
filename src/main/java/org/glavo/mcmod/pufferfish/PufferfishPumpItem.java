// Copyright (c) 2026 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish;

import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;

/// A reusable foot pump that retains its item metadata when placed and recovered.
public final class PufferfishPumpItem extends BlockItem {

    public PufferfishPumpItem(Properties properties) { super(PufferfishBlocks.PUMP.get(), properties); }

    /// Accepts whole fish and the irreplaceable void flail head without dismantling its chain.
    public static boolean accepts(ItemStack stack) {
        return PufferfishItems.isPufferfish(stack) || stack.is(PufferfishItems.VOID_FLAIL.get());
    }

    /// Only a single damaged relic or fish can be repaired.
    public static boolean canInflate(ItemStack fish) {
        return accepts(fish) && fish.getCount() == 1 && fish.isDamaged();
    }
}
