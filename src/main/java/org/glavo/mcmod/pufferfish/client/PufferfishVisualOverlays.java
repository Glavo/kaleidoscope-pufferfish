// Copyright (c) 2026 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish.client;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.item.ItemStack;
import org.glavo.mcmod.pufferfish.PufferfishItems;
import org.jetbrains.annotations.NotNullByDefault;

/// Single dispatch point for radiant and void animated overlays across entity, block, and item renderers.
@NotNullByDefault
public final class PufferfishVisualOverlays {
    /// Static overlay dispatcher only.
    private PufferfishVisualOverlays() {}

    /// Renders any material-specific animated overlay positioned at the pufferfish model's body pivot.
    public static void render(ItemStack stack, PoseStack pose, MultiBufferSource buffers, int overlay) {
        RadiantPufferfishVisuals.render(stack, pose, buffers, overlay);
        VoidPufferfishVisuals.render(stack, pose, buffers, overlay);
    }

    /// Renders any material-specific animated overlay centered on the current pose origin.
    public static void renderCentered(ItemStack stack, PoseStack pose, MultiBufferSource buffers, int overlay) {
        if (PufferfishItems.isRadiant(stack)) {
            RadiantPufferfishVisuals.renderCentered(pose, buffers, overlay);
        } else if (PufferfishItems.isVoid(stack)) {
            VoidPufferfishVisuals.renderCentered(pose, buffers, overlay);
        }
    }
}
