// Copyright (c) 2026 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish.mixin;

import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.Pufferfish;
import net.minecraft.world.entity.player.Player;
import org.glavo.mcmod.pufferfish.entity.MaterialPufferfish;
import org.glavo.mcmod.pufferfish.walking.PufferfishWalking;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Pufferfish.class)
public abstract class MaterialPufferfishMixin {
    @Shadow int inflateCounter;
    @Shadow int deflateTimer;

    /// Combat and floating walking control inflation without repeated inflation sounds or premature deflation.
    @Inject(method = "tick", at = @At("HEAD"))
    private void pufferfishPlease$combatInflation(CallbackInfo callback) {
        var self = (Pufferfish) (Object) this;
        if (self instanceof MaterialPufferfish fish && fish.attackPhase() != MaterialPufferfish.IDLE
                || PufferfishWalking.isFloating(self)) {
            inflateCounter = 0;
            deflateTimer = 0;
        }
    }

    /// Prevents leashed pufferfish from stinging their handler or allies and delegates material stings.
    @Inject(method = "touch", at = @At("HEAD"), cancellable = true)
    private void pufferfishPlease$sting(Mob target, CallbackInfo callback) {
        var self = (Pufferfish) (Object) this;
        if (PufferfishWalking.protects(self, target)) {
            callback.cancel();
            return;
        }
        if (self instanceof MaterialPufferfish fish) {
            fish.sting(target);
            callback.cancel();
        }
    }

    /// Prevents ordinary leashed pufferfish from pricking their handler or allies on contact.
    @Inject(method = "playerTouch", at = @At("HEAD"), cancellable = true)
    private void pufferfishPlease$protectHandler(Player player, CallbackInfo callback) {
        if (PufferfishWalking.protects((Pufferfish) (Object) this, player)) {
            callback.cancel();
        }
    }
}
