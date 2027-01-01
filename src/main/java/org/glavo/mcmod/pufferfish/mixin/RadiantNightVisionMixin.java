// Copyright (c) 2027 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish.mixin;

import net.minecraft.world.effect.MobEffectInstance;
import org.glavo.mcmod.pufferfish.RadiantNightVision;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/// Keeps night vision acquired during radiant use in vanilla's ticking, serialized effect chain.
@NotNullByDefault
@Mixin(MobEffectInstance.class)
public abstract class RadiantNightVisionMixin implements RadiantNightVision.Layer {
    /// Next effect in vanilla's chain, which may already have expired under an infinite effect.
    @Shadow private @Nullable MobEffectInstance hiddenEffect;

    /// Skip expired entries so a weaker, longer potion can still resume.
    @Override
    public @Nullable MobEffectInstance pufferfishPlease$remainingVision() {
        return hiddenEffect == null || !hiddenEffect.endsWithin(0)
                ? hiddenEffect : ((RadiantNightVision.Layer) hiddenEffect).pufferfishPlease$remainingVision();
    }

    /// Vanilla would discard a shorter potion of the same strength when the active effect is infinite.
    @Inject(method = "update", at = @At("HEAD"), cancellable = true)
    private void pufferfishPlease$mergeVision(MobEffectInstance incoming, CallbackInfoReturnable<Boolean> callback) {
        if (!RadiantNightVision.owns((MobEffectInstance) (Object) this)) return;
        if (RadiantNightVision.owns(incoming)) {
            callback.setReturnValue(false);
            return;
        }
        hiddenEffect = pufferfishPlease$remainingVision();
        if (hiddenEffect == null) {
            hiddenEffect = new MobEffectInstance(incoming);
            callback.setReturnValue(true);
        } else {
            callback.setReturnValue(hiddenEffect.update(incoming));
        }
    }
}
