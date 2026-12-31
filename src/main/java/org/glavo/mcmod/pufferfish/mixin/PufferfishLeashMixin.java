// Copyright (c) 2026 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.world.entity.animal.AbstractFish;
import net.minecraft.world.entity.animal.Pufferfish;
import org.glavo.mcmod.pufferfish.walking.PufferfishWalking;
import org.jetbrains.annotations.NotNullByDefault;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/// Suppresses vanilla ground-flopping on leashed pufferfish while keeping WaterAnimal.aiStep intact.
@NotNullByDefault
@Mixin(AbstractFish.class)
public abstract class PufferfishLeashMixin {
    /// Skips dry-land flopping when a pufferfish is leashed or within its release grace period.
    @WrapOperation(
            method = "aiStep",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/animal/AbstractFish;onGround()Z")
    )
    private boolean pufferfishPlease$suppressFlop(AbstractFish instance, Operation<Boolean> original) {
        if (instance instanceof Pufferfish fish && PufferfishWalking.suppressFlop(fish)) {
            return false;
        }
        return original.call(instance);
    }
}
