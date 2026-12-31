// Copyright (c) 2027 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish.mixin;

import net.minecraft.client.KeyMapping;
import org.jetbrains.annotations.NotNullByDefault;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/// Lets an umbrella release its guard before vanilla drains the pending attack clicks.
@NotNullByDefault
@Mixin(KeyMapping.class)
public interface PufferfishKeyMappingAccessor {
    /// Counts discrete presses without consuming or replaying another binding on the same key.
    @Accessor("clickCount")
    int pufferfishPlease$clickCount();
}
