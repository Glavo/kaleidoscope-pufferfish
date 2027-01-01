// Copyright (c) 2027 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish.mixin;

import net.minecraft.client.Minecraft;
import org.glavo.mcmod.pufferfish.client.PufferfishUmbrellaClientEvents;
import org.jetbrains.annotations.NotNullByDefault;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/// Releases an active umbrella spin when left-clicking, before vanilla consumes attack clicks.
@NotNullByDefault
@Mixin(Minecraft.class)
public abstract class PufferfishUmbrellaInputMixin {
    /// Keep the normal attack path, including interaction hooks and vanilla cooldowns.
    @Inject(method = "handleKeybinds", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/player/LocalPlayer;isUsingItem()Z", ordinal = 0))
    private void pufferfishPlease$beforeAttack(CallbackInfo callback) {
        PufferfishUmbrellaClientEvents.beforeAttack();
    }
}
