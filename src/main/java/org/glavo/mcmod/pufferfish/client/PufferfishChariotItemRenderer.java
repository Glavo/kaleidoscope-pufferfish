// Copyright (c) 2027 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.BlockEntityWithoutLevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.client.extensions.common.IClientItemExtensions;
import org.glavo.mcmod.pufferfish.PufferfishChariotItem;
import org.glavo.mcmod.pufferfish.entity.PufferfishChariot;
import org.jetbrains.annotations.NotNullByDefault;

/// Previews the crafted hide on an empty chassis, including in the crafting output slot.
@NotNullByDefault
public final class PufferfishChariotItemRenderer extends BlockEntityWithoutLevelRenderer implements IClientItemExtensions {
    /// The geometry retains no sprites or model layers across resource reloads.
    private final PufferfishChariotModel model = new PufferfishChariotModel();

    /// Uses the current client dispatchers without creating a temporary vehicle.
    public PufferfishChariotItemRenderer() {
        super(Minecraft.getInstance().getBlockEntityRenderDispatcher(), Minecraft.getInstance().getEntityModels());
    }

    /// Handles every chariot stack with the same renderer.
    @Override
    public BlockEntityWithoutLevelRenderer getCustomRenderer() {
        return this;
    }

    /// Frames the empty axles and the folded front shield in a three-quarter view.
    @Override
    public void renderByItem(ItemStack stack, ItemDisplayContext context, PoseStack pose, MultiBufferSource buffers,
                             int light, int overlay) {
        var type = RenderType.entityCutoutNoCull(PufferfishChariotRenderer.TEXTURE);
        var buffer = ItemRenderer.getFoilBufferDirect(buffers, type, true, stack.hasFoil());
        pose.pushPose();
        pose.translate(0.5, 0.5, 0.5);
        pose.mulPose(Axis.XP.rotationDegrees(29));
        pose.mulPose(Axis.YP.rotationDegrees(34));
        pose.scale(0.262F, 0.262F, 0.262F);
        pose.translate(0, -0.9, 0);
        model.render(pose, buffer, light, overlay, PufferfishChariotItem.skin(stack), null);
        pose.popPose();
    }
}
