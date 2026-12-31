// Copyright (c) 2027 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import org.glavo.mcmod.pufferfish.client.PufferfishUmbrellaGlide;
import org.glavo.mcmod.pufferfish.client.PufferfishUmbrellaPose;
import org.jetbrains.annotations.NotNullByDefault;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/// Moves the player, armor and held items together when leaning into an attack or gliding.
@NotNullByDefault
@Mixin(PlayerRenderer.class)
public abstract class PufferfishUmbrellaGlideMixin {
    /// Apply the tilt inside the renderer's existing model transform.
    @Inject(method = "setupRotations(Lnet/minecraft/client/player/AbstractClientPlayer;Lcom/mojang/blaze3d/vertex/PoseStack;FFFF)V",
            at = @At("TAIL"))
    private void pufferfishPlease$lean(AbstractClientPlayer player, PoseStack pose, float bob, float bodyYaw,
                                       float partial, float scale, CallbackInfo callback) {
        PufferfishUmbrellaGlide.lean(player, pose, bodyYaw, partial);
        PufferfishUmbrellaPose.stance(player, pose, partial);
    }
}
