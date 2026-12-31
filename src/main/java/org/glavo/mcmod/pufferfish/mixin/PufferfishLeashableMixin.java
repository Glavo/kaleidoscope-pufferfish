// Copyright (c) 2026 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish.mixin;

import net.minecraft.world.entity.animal.Pufferfish;
import net.minecraft.world.entity.animal.WaterAnimal;
import org.glavo.mcmod.pufferfish.walking.PufferfishWalking;
import org.jetbrains.annotations.NotNullByDefault;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/// Enables vanilla lead attachment for pufferfish while leaving other water animals unchanged.
@NotNullByDefault
@Mixin(WaterAnimal.class)
public abstract class PufferfishLeashableMixin {
    /// Permits leashing pufferfish whenever the walking feature is enabled.
    @Inject(method = "canBeLeashed", at = @At("HEAD"), cancellable = true)
    private void pufferfishPlease$allowLeash(CallbackInfoReturnable<Boolean> callback) {
        if ((Object) this instanceof Pufferfish fish) {
            callback.setReturnValue(PufferfishWalking.canBeLeashed(fish));
        }
    }
}
