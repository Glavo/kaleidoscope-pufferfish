// Copyright (c) 2026 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.Util;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import org.glavo.mcmod.pufferfish.PufferfishItems;
import org.jetbrains.annotations.NotNullByDefault;

/// Orbiting obsidian motes with pulsing magenta cores, drawn after the opaque model.
@NotNullByDefault
public final class VoidPufferfishVisuals {
    /// Shared sprite for both layers of each spark.
    private static final ResourceLocation SPARK = ResourceLocation.withDefaultNamespace("textures/particle/flash.png");

    /// Static rendering helpers only.
    private VoidPufferfishVisuals() {}

    /// Positions the orbit at the fish model's body pivot.
    public static void render(ItemStack stack, PoseStack pose, MultiBufferSource buffers, int overlay) {
        if (!PufferfishItems.isVoid(stack)) return;
        pose.pushPose();
        pose.translate(0, 18.0 / 16, 0);
        renderCentered(pose, buffers, overlay);
        pose.popPose();
    }

    /// Uses one consumer for the complete pass so no nested buffer request can invalidate it.
    public static void renderCentered(PoseStack pose, MultiBufferSource buffers, int overlay) {
        double phase = Util.getMillis() * 0.0011;
        var stars = buffers.getBuffer(RenderType.entityTranslucentEmissive(SPARK));
        for (int i = 0; i < 16; i++) {
            double angle = i * 2.39996 + phase * (i % 2 == 0 ? 0.65 : -0.45);
            double pulse = 0.5 + 0.5 * Math.sin(i * 4.1 + phase * 2);
            double radius = 0.49 + 0.18 * pulse;
            float size = (float) (0.027 + 0.047 * pulse);
            pose.pushPose();
            pose.translate(Math.cos(angle) * radius, Math.sin(angle * 2 + i) * 0.38, Math.sin(angle) * radius);
            pose.mulPose(Axis.YP.rotation((float) -angle));
            pose.mulPose(Axis.ZP.rotation((float) (phase + i)));
            spark(stars, pose.last(), overlay, size, 0xD51C102B);
            spark(stars, pose.last(), overlay, size * 0.63F, i % 3 == 0 ? 0xFFE57DFF : 0xE8CC00FA);
            pose.popPose();
        }
    }

    /// Emits a single emissive, elongated glint in the local plane.
    private static void spark(VertexConsumer stars, PoseStack.Pose pose, int overlay, float size, int color) {
        for (int i = 0; i < 4; i++) {
            boolean right = i == 1 || i == 2;
            boolean top = i >= 2;
            stars.addVertex(pose, right ? size : -size, (top ? 1.45F : -1.45F) * size, 0)
                    .setColor(color).setUv(right ? 1 : 0, top ? 1 : 0)
                    .setUv1(overlay & 65535, overlay >>> 16).setUv2(240, 240).setNormal(pose, 0, 0, 1);
        }
    }
}
