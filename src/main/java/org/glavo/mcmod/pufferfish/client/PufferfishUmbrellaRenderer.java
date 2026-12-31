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
import org.glavo.mcmod.pufferfish.umbrella.PufferfishUmbrellaStyle;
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
        grip(pose, frame, side, lower, breath);
        return true;
    }

    /// Exact hand transform shared by the first-person model and its trailing arc.
    static void grip(PoseStack pose, UmbrellaMotionSample frame, float side, float lower, float breath) {
        float reach = frame.reach();
        float arc = frame.sweep() * (frame.sweep() > 0 ? 0.82F : 1);
        float guard = frame.guard();
        float open = frame.open();
        boolean heavy = frame.style() == PufferfishUmbrellaStyle.TITAN;
        float windup = frame.windup();
        float strike = frame.strike();
        float lift = frame.lift();
        float rest = open * (1 - strike);
        // A folded blade crosses the aim line. A raised canopy skims the top edge of the view.
        float x = Mth.lerp(open, 0.50F - 0.21F * reach + 0.32F * arc + 0.32F * frame.flashOpen(),
                0.4F - 0.10F * reach + 0.15F * arc);
        float y = Mth.lerp(open, -0.42F - 0.16F * reach + 0.17F * lift - 0.27F * frame.flashOpen(),
                -0.23F - 0.05F * strike + 0.06F * windup - 0.05F * arc);
        float z = Mth.lerp(open, -0.58F - 0.52F * reach, -0.52F - 0.17F * reach);
        float yaw = Mth.lerp(open, 7 + 8 * reach - 40 * arc - 10 * frame.flashOpen(), -15 * arc);
        float pitch = Mth.lerp(open, -42 - 19 * reach + 12 * lift + 0.54F * frame.wrist() - 11 * frame.flashOpen(),
                -4 - (heavy ? 15 : 12) * strike + 5 * lift);
        float roll = Mth.lerp(open, 8 * (1 - reach) + 0.28F * frame.wrist() - 8 * arc, 6 - 15 * arc);
        pose.translate(side * Mth.lerp(guard, x, heavy ? 0.46F : 0.52F),
                Mth.lerp(guard, y - lower + rest * breath, (heavy ? -0.36F : -0.26F) + breath),
                Mth.lerp(guard, z, -0.76F));
        pose.mulPose(Axis.YP.rotationDegrees(side * Mth.lerp(guard, yaw, -17)));
        pose.mulPose(Axis.XP.rotationDegrees(Mth.lerp(guard, pitch, heavy ? -82 : -72)));
        pose.mulPose(Axis.ZP.rotationDegrees(side * Mth.lerp(guard, roll, -7)));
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
                // Foreshorten the raised guard in the camera view so its rim clears the reticle.
                float width = 1 - 0.35F * frame.guard() - 0.44F * frame.flashOpen();
                pose.scale(width, 1, width);
            } else if (context == ItemDisplayContext.THIRD_PERSON_LEFT_HAND || context == ItemDisplayContext.THIRD_PERSON_RIGHT_HAND) {
                // The item layer has already positioned the grip in the palm and mirrored the arm.
                float side = context == ItemDisplayContext.THIRD_PERSON_RIGHT_HAND ? 1 : -1;
                pose.mulPose(Axis.XP.rotation(frame.shaftPitch()));
                pose.mulPose(Axis.ZP.rotation(frame.shaftRoll(side)));
            } else {
                boolean gui = context == ItemDisplayContext.GUI;
                float scale = (gui ? 1.0F : 0.76F) * Mth.lerp(open, 0.76F, 0.41F);
                pose.scale(scale, scale, scale);
                pose.mulPose(Axis.ZP.rotationDegrees(Mth.lerp(open, -44, -24)));
                pose.mulPose(Axis.XP.rotationDegrees(12 + 19 * open));
                pose.mulPose(Axis.YP.rotationDegrees(18));
                pose.translate(-0.08 * open, -0.53, 0);
            }
            if (context.firstPerson() || context == ItemDisplayContext.THIRD_PERSON_RIGHT_HAND
                    || context == ItemDisplayContext.THIRD_PERSON_LEFT_HAND) {
                float side = context == ItemDisplayContext.FIRST_PERSON_RIGHT_HAND
                        || context == ItemDisplayContext.THIRD_PERSON_RIGHT_HAND ? 1 : -1;
                UmbrellaTrail.draw(pose, buffers, frame, item.variant.material(), side, context.firstPerson());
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
