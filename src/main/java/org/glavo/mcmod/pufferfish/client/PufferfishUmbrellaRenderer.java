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
import org.glavo.mcmod.pufferfish.umbrella.PufferfishUmbrellaMove;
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

    /// Positions the wrist before the item layer applies local shaft rotation.
    @Override
    public boolean applyForgeHandTransform(PoseStack pose, LocalPlayer player, HumanoidArm arm, ItemStack stack,
                                            float partial, float equip, float swing) {
        var frame = PufferfishUmbrellaPose.sample(player, arm, stack, partial, swing);
        float side = arm == HumanoidArm.RIGHT ? 1 : -1;
        // Vanilla lowers the main hand with attack recharge even when the item never changed.
        float lower = player.getItemInHand(arm == player.getMainArm() ? net.minecraft.world.InteractionHand.MAIN_HAND
                : net.minecraft.world.InteractionHand.OFF_HAND).is(stack.getItem()) ? 0 : equip * 0.28F;
        float breath = 0.012F * Mth.sin((player.tickCount + partial) * 0.23F);
        UmbrellaGrip.view(frame).apply(pose, side, lower, breath * frame.open() * (1 - frame.strike()));
        return true;
    }

    /// Discards old hand samples when resources change.
    @Override
    public void onResourceManagerReload(ResourceManager manager) {
        PufferfishUmbrellaPose.reset();
        UmbrellaSleeves.reset();
    }

    /// Uses the holder's current pose only for hand displays.
    @Override
    public void renderByItem(ItemStack stack, ItemDisplayContext context, PoseStack pose, MultiBufferSource buffers,
                             int light, int overlay) {
        boolean held = context.firstPerson() || context == ItemDisplayContext.THIRD_PERSON_LEFT_HAND
                || context == ItemDisplayContext.THIRD_PERSON_RIGHT_HAND;
        if (stack.getItem() instanceof PufferfishUmbrellaItem) {
            render(stack, context, pose, buffers, light, overlay, PufferfishUmbrellaPose.frame(stack, held));
        }
    }

    /// Renders a normalized animation sample without leaking transforms into subsequent draws.
    public void render(ItemStack stack, ItemDisplayContext context, PoseStack pose, MultiBufferSource buffers,
                       int light, int overlay, float open) {
        if (!(stack.getItem() instanceof PufferfishUmbrellaItem item)) return;
        render(stack, context, pose, buffers, light, overlay,
                UmbrellaMotionSample.frame(open, item.style(), PufferfishUmbrellaMove.LIGHT_POKE, 0, 0, 0));
    }

    /// Applies one sampled frame without sharing consumers across render types.
    public void render(ItemStack stack, ItemDisplayContext context, PoseStack pose, MultiBufferSource buffers,
                       int light, int overlay, UmbrellaMotionSample frame) {
        if (!(stack.getItem() instanceof PufferfishUmbrellaItem item)) return;
        float open = frame.open();
        pose.pushPose();
        try {
            pose.translate(0.5, 0.5, 0.5);
            if (context.firstPerson()) {
                float side = context == ItemDisplayContext.FIRST_PERSON_RIGHT_HAND ? 1 : -1;
                UmbrellaSleeves.draw(pose, buffers, light, frame, side);
                UmbrellaTrail.draw(pose, buffers, frame, item.variant.material(), side, true);
                // Foreshorten the raised guard in the camera view so its rim clears the reticle.
                float width = 1 - 0.35F * frame.guard() - 0.44F * frame.flashOpen();
                pose.scale(width, 1, width);
            } else if (context == ItemDisplayContext.THIRD_PERSON_LEFT_HAND || context == ItemDisplayContext.THIRD_PERSON_RIGHT_HAND) {
                // The item layer has already positioned the grip in the palm and mirrored the arm.
                float side = context == ItemDisplayContext.THIRD_PERSON_RIGHT_HAND ? 1 : -1;
                pose.mulPose(Axis.XP.rotation(frame.shaftPitch()));
                pose.mulPose(Axis.ZP.rotation(frame.shaftRoll(side)));
                UmbrellaTrail.draw(pose, buffers, frame, item.variant.material(), side, false);
            } else {
                boolean gui = context == ItemDisplayContext.GUI;
                float scale = (gui ? 1.0F : 0.76F) * Mth.lerp(open, 0.76F, 0.41F);
                pose.scale(scale, scale, scale);
                pose.mulPose(Axis.ZP.rotationDegrees(Mth.lerp(open, -44, -24)));
                pose.mulPose(Axis.XP.rotationDegrees(12 + 19 * open));
                pose.mulPose(Axis.YP.rotationDegrees(18));
                pose.translate(-0.08 * open, -0.53, 0);
            }
            PufferfishUmbrellaModel.render(pose, buffers, light, overlay, item.variant, stack.hasFoil(), frame.canopy(), frame.spinAngleDeg());
            if (item.variant.material() == PufferfishMaterial.RADIANT || item.variant.material() == PufferfishMaterial.VOID) {
                pose.translate(0, 1.18, 0);
                float scale = 0.16F + 0.28F * frame.canopy();
                pose.scale(scale, scale, scale);
                PufferfishVisualOverlays.renderCentered(stack, pose, buffers, overlay);
            }
        } finally {
            pose.popPose();
        }
    }
}
