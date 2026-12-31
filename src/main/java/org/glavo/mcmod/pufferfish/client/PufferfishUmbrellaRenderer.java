// Copyright (c) 2026 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.BlockEntityWithoutLevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.client.extensions.common.IClientItemExtensions;
import org.glavo.mcmod.pufferfish.PufferfishMaterial;
import org.glavo.mcmod.pufferfish.umbrella.PufferfishUmbrellaItem;
import org.jetbrains.annotations.NotNullByDefault;

/// Renders a folding umbrella in either hand, inventory slots and world displays.
@NotNullByDefault
public final class PufferfishUmbrellaRenderer extends BlockEntityWithoutLevelRenderer implements IClientItemExtensions {
    /// Uses the active client dispatchers.
    public PufferfishUmbrellaRenderer() {
        super(Minecraft.getInstance().getBlockEntityRenderDispatcher(), Minecraft.getInstance().getEntityModels());
    }

    /// Routes all variants through the shared procedural renderer.
    @Override
    public BlockEntityWithoutLevelRenderer getCustomRenderer() {
        return this;
    }

    /// Drives a straight thrust with the folded spear and a broad swat with the open canopy.
    @Override
    public boolean applyForgeHandTransform(PoseStack pose, LocalPlayer player, HumanoidArm arm, ItemStack stack,
                                            float partial, float equip, float swing) {
        float open = PufferfishUmbrellaPose.sample(player, arm, stack, partial);
        float side = arm == HumanoidArm.RIGHT ? 1 : -1;
        float strike = PufferfishUmbrellaPose.thrust(swing);
        float reach = strike * (1 - open);
        float swat = strike * open;
        float lower = player.isUsingItem() || swing > 0 ? 0 : equip * 0.28F;
        pose.translate(side * (0.48F - 0.23F * reach - 0.39F * swat),
                -0.4F + 0.20F * reach + 0.19F * open - lower, -0.58F - 0.48F * reach - 0.17F * swat);
        pose.mulPose(Axis.YP.rotationDegrees(side * (12 * (1 - open) + swat * 28)));
        pose.mulPose(Axis.XP.rotationDegrees(-33 * reach - 36 * swat));
        pose.mulPose(Axis.ZP.rotationDegrees(side * 20 * swat));
        return true;
    }

    /// Discards old hand samples when resources change.
    @Override
    public void onResourceManagerReload(ResourceManager manager) {
        PufferfishUmbrellaPose.reset();
    }

    /// Uses the holder's current pose only for hand displays.
    @Override
    public void renderByItem(ItemStack stack, ItemDisplayContext context, PoseStack pose, MultiBufferSource buffers,
                             int light, int overlay) {
        boolean held = context.firstPerson() || context == ItemDisplayContext.THIRD_PERSON_LEFT_HAND
                || context == ItemDisplayContext.THIRD_PERSON_RIGHT_HAND;
        render(stack, context, pose, buffers, light, overlay, PufferfishUmbrellaPose.progress(stack, held));
    }

    /// Renders a normalized animation sample without leaking transforms into subsequent draws.
    public void render(ItemStack stack, ItemDisplayContext context, PoseStack pose, MultiBufferSource buffers,
                       int light, int overlay, float open) {
        if (!(stack.getItem() instanceof PufferfishUmbrellaItem item)) return;
        pose.pushPose();
        try {
            pose.translate(0.5, 0.5, 0.5);
            if (context.firstPerson()) {
                pose.mulPose(Axis.XP.rotationDegrees(Mth.lerp(open, -48, -5)));
            } else if (context == ItemDisplayContext.THIRD_PERSON_LEFT_HAND || context == ItemDisplayContext.THIRD_PERSON_RIGHT_HAND) {
                // The item layer already flips the hand around Y and rotates it by -90 degrees.
            float reach = PufferfishUmbrellaPose.strike(stack);
            pose.translate(0, 0, -0.35F * reach);
            pose.mulPose(Axis.XP.rotationDegrees(Mth.lerp(open, -28, 7) - 62 * reach));
            } else {
                boolean gui = context == ItemDisplayContext.GUI;
                float scale = (gui ? 1.0F : 0.76F) * Mth.lerp(open, 0.76F, 0.57F);
                pose.scale(scale, scale, scale);
                pose.mulPose(Axis.ZP.rotationDegrees(Mth.lerp(open, -44, -24)));
                pose.mulPose(Axis.XP.rotationDegrees(12 + 19 * open));
                pose.mulPose(Axis.YP.rotationDegrees(18));
                pose.translate(-0.08 * open, -0.53, 0);
            }
            PufferfishUmbrellaModel.render(pose, buffers, light, overlay, item.variant, stack.hasFoil(), open);
            if (item.variant.material() == PufferfishMaterial.RADIANT || item.variant.material() == PufferfishMaterial.VOID) {
                pose.translate(0, 1.29 - 0.1 * open, 0);
                float scale = 0.16F + 0.28F * open;
                pose.scale(scale, scale, scale);
                PufferfishVisualOverlays.renderCentered(stack, pose, buffers, overlay);
            }
        } finally {
            pose.popPose();
        }
    }
}
