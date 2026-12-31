// Copyright (c) 2027 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish.client;

import static org.glavo.mcmod.pufferfish.client.VehicleParts.Finish.*;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import org.jetbrains.annotations.NotNullByDefault;

/// A woven gondola suspended from a fitted harness. Coordinates are Y-up, with the bow along +Z.
@NotNullByDefault
public final class PufferfishBalloonModel {
    /// The basket keeps the original four-pixel deck height and both seat locations.
    private final VehicleParts basket = new VehicleParts();
    /// The harness fits an envelope with a unit half-width of twelve model pixels.
    private final VehicleParts harness = new VehicleParts();
    /// One complete suspension line with bound ends, stretched between the actual anchors.
    private final VehicleParts line = new VehicleParts();
    /// Hanging brass lamp with a glass core.
    private final VehicleParts lamp = new VehicleParts();

    /// Bakes four matching wattle panels, wraparound copper bands and adjustable rigging.
    public PufferfishBalloonModel() {
        basket.box(DARK, 0, 1, 0, 20, 2, 20);
        basket.box(BEAM, 0, 2.5F, 0, 23, 2, 23);
        basket.box(WOOD, 0, 3.5F, 0, 21, 1, 21);
        for (int sign = -1; sign <= 1; sign += 2) {
            float edge = sign * 11;
            basket.box(WICKER, 0, 7, edge, 21, 7, 1.5F);
            basket.box(WICKER, edge, 7, 0, 1.5F, 7, 21);
            basket.box(COPPER, 0, 4, edge, 22, 1.3F, 2);
            basket.box(COPPER, edge, 4, 0, 2, 1.3F, 22);
            basket.box(BEAM, 0, 11, edge, 22, 1.6F, 2.5F);
            basket.box(BEAM, edge, 11, 0, 2.5F, 1.6F, 22);
            basket.box(TEAL, 0, 9.5F, edge, 22, 1.4F, 2);
            basket.box(TEAL, edge, 9.5F, 0, 2, 1.4F, 22);
            // A stepped brass compass rose in the middle of each fore and aft pennant.
            basket.box(DARK, 0, 8, sign * 12.2F, 8, 6, 1);
            basket.box(TEAL, 0, 4.5F, sign * 12.2F, 6, 1.5F, 1);
            basket.box(TEAL, 0, 3.3F, sign * 12.2F, 3, 1, 1);
            basket.box(BRASS, 0, 7.6F, sign * 12.9F, 1.5F, 5, 0.6F);
            basket.box(BRASS, 0, 7.6F, sign * 12.9F, 5, 1.5F, 0.6F);
            basket.box(LIGHT, 0, 7.6F, sign * 13.3F, 2, 2, 0.5F);
            for (int side = -1; side <= 1; side += 2) {
                float x = side * 11;
                basket.box(BEAM, x, 7, edge, 2.8F, 11, 2.8F);
                basket.box(TEAL, x, 3, edge, 3.4F, 3, 3.4F);
                basket.box(COPPER, x, 11, edge, 3.5F, 3, 3.5F);
                basket.box(BRASS, x, 12.8F, edge, 2.5F, 0.8F, 2.5F);
                basket.box(ROPE, side * 6.8F, 7, sign * 11.8F, 1.1F, 7, 1);
                basket.box(ROPE, side * 11.8F, 7, sign * 6.8F, 1, 7, 1.1F);
            }
            basket.box(IRON, sign * 13, 11, 0, 4, 1, 1);
            basket.box(BRASS, sign * 14.5F, 10, 0, 1, 2, 1);
        }
        lamp.box(IRON, 0, 0, 0, 3.6F, 1, 3.6F);
        lamp.box(LIGHT, 0, -2, 0, 3, 3, 3);
        lamp.box(COPPER, 0, -4, 0, 3.6F, 1, 3.6F);
        lamp.box(BRASS, 0, -4.8F, 0, 1.5F, 0.8F, 1.5F);
        line.box(ROPE, 0, 8, 0, 0.85F, 16, 0.85F);
        line.box(IRON, 0, 0.8F, 0, 1.4F, 1.6F, 1.4F);
        line.box(COPPER, 0, 14.6F, 0, 1.3F, 2.8F, 1.3F);
        line.box(BRASS, 0, 13.1F, 0, 1.4F, 0.5F, 1.4F);

        // Keep the eyes, mouth, fins and crown free; the load runs under the belly and over the back.
        for (int sign = -1; sign <= 1; sign += 2) {
            harness.box(TEAL, 0, -8.6F, 12.25F * sign, 24.5F, 2.1F, 0.8F);
            harness.box(TEAL, 12.25F * sign, -8.6F, 0, 0.8F, 2.1F, 24.5F);
            harness.box(CANVAS, 0, -7.35F, 12.25F * sign, 24.5F, 0.5F, 0.7F);
            harness.box(CANVAS, 12.25F * sign, -7.35F, 0, 0.7F, 0.5F, 24.5F);
            harness.box(LEATHER, 12.6F * sign, -10.6F, 0, 0.7F, 4.5F, 5);
            harness.box(LEATHER, 12.6F * sign, -13.5F, 0, 0.7F, 1.5F, 3);
            harness.box(BRASS, 13 * sign, -10, 0, 0.6F, 1.8F, 1.8F);
            harness.box(BEAM, 0, -12.1F, sign * 8, 25, 0.8F, 2);
            harness.box(BEAM, 0, 12.1F, sign * 8, 25, 0.8F, 2);
            for (int side = -1; side <= 1; side += 2) {
                harness.box(BEAM, 12.25F * side, 0, 8 * sign, 0.9F, 24.5F, 2);
                harness.box(COPPER, 12.5F * side, -8.6F, 8 * sign, 1.3F, 3.4F, 3.4F);
                harness.box(BRASS, 13.25F * side, -8.6F, 8 * sign, 0.5F, 1.7F, 1.7F);
                harness.box(COPPER, 12 * side, -9, 12 * sign, 2.5F, 3.5F, 2.5F);
                harness.box(BRASS, 12 * side, -11, 12 * sign, 1.7F, 1.3F, 1.7F);
            }
        }
        harness.box(IRON, 0, -12.6F, 0, 9, 1.5F, 9);
        harness.box(COPPER, 0, -14, 0, 7, 1.6F, 7);
        harness.box(LIGHT, 0, -15.5F, 0, 5, 1.6F, 5);
        harness.box(BRASS, 0, -16.5F, 0, 6, 0.6F, 6);
    }

    /// Draws the basket even when the envelope is detached.
    void renderBasket(PoseStack pose, VertexConsumer buffer, int light, int overlay, float sway) {
        basket.render(pose, buffer, light, overlay);
        for (int side = -1; side <= 1; side += 2) {
            pose.pushPose();
            pose.translate(side * 14.5 / 16, 9.5 / 16, 0);
            pose.mulPose(Axis.ZP.rotationDegrees(-sway * 0.7F));
            lamp.render(pose, buffer, light, overlay);
            pose.popPose();
        }
    }

    /// Fits the straps to the animated envelope and spans each line from a post to its brass eyelet.
    void renderHarness(PoseStack pose, VertexConsumer buffer, int light, int overlay,
                       double x, double y, double z, float radius, float halfHeight) {
        pose.pushPose();
        pose.translate(x, y, z);
        float scale = radius * 16 / 12;
        pose.scale(scale, halfHeight * 16 / 12, scale);
        harness.render(pose, buffer, light, overlay);
        pose.popPose();
        for (int sx = -1; sx <= 1; sx += 2) {
            for (int sz = -1; sz <= 1; sz += 2) {
                double dx = x + sx * (radius - 11.0 / 16);
                double dz = z + sz * (radius - 11.0 / 16);
                double dy = y - halfHeight * 11 / 12 - 13.0 / 16;
                double horizontal = Math.hypot(dx, dz);
                pose.pushPose();
                pose.translate(sx * 11.0 / 16, 13.0 / 16, sz * 11.0 / 16);
                pose.mulPose(Axis.YP.rotation((float) Math.atan2(dx, dz)));
                pose.mulPose(Axis.XP.rotation((float) Math.atan2(horizontal, dy)));
                pose.scale(1, (float) Math.hypot(horizontal, dy), 1);
                line.render(pose, buffer, light, overlay);
                pose.popPose();
            }
        }
    }
}
