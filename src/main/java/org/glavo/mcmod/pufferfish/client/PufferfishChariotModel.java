// Copyright (c) 2027 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish.client;

import static org.glavo.mcmod.pufferfish.client.VehicleParts.Finish.*;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.world.phys.Vec3;
import org.glavo.mcmod.pufferfish.entity.PufferfishChariot;
import org.jetbrains.annotations.NotNullByDefault;

/// Two-seat marine roadster with a stepped prow, steering yoke and twin exhausts.
@NotNullByDefault
public final class PufferfishChariotModel {
    /// Rigid parts in chassis pixels with the bow along +Z.
    private final VehicleParts hull = new VehicleParts();
    /// Steering bar pivots in front of the driver's seat.
    private final VehicleParts yoke = new VehicleParts();
    /// Suspension strut from each side rail to its wheel center.
    private final VehicleParts axle = new VehicleParts();

    /// Bakes the deck, inset seats and fittings independently of wheel material and size.
    public PufferfishChariotModel() {
        hull.box(IRON, 0, 5, 0, 14, 2, 25);
        hull.box(BEAM, 0, 6.5F, 0, 18, 1.5F, 26);
        hull.box(WOOD, 0, 7.4F, 0, 16, 0.6F, 22);
        hull.box(COPPER, 0, 8.2F, -2, 1.3F, 1.4F, 10);
        hull.box(DARK, 0, 9, -10.6F, 17, 4, 5);
        hull.box(TEAL, 0, 11.2F, -10.6F, 17, 1.2F, 5);
        hull.box(COPPER, 0, 9, -13.3F, 17, 1.1F, 0.8F);

        // Stepped radiator and contrasting raised stripe down the bonnet.
        hull.box(DARK, 0, 9, 9.8F, 17, 4, 10);
        hull.box(TEAL, 0, 11.6F, 9.6F, 16, 1.6F, 9);
        hull.box(TEAL, 0, 12.8F, 8.2F, 13, 1, 6.4F);
        hull.box(CANVAS, 0, 13.36F, 8.2F, 3.2F, 0.2F, 6.4F);
        hull.box(CANVAS, 0, 12.48F, 12.8F, 3.2F, 0.2F, 2.8F);
        hull.box(BRASS, 0, 13, 12.7F, 2.3F, 1, 2.3F);
        hull.box(COPPER, 0, 9.6F, 14.8F, 9.2F, 5.2F, 1);
        hull.box(IRON, 0, 9.5F, 15.4F, 7.8F, 4, 0.6F);
        for (int i = -2; i <= 2; i++) hull.box(BRASS, i * 1.45F, 9.5F, 15.8F, 0.55F, 3.5F, 0.5F);
        hull.box(IRON, 0, 5.8F, 14, 19, 2.2F, 2.5F);
        hull.box(COPPER, 0, 6.4F, 15.6F, 19.5F, 1.2F, 1.1F);
        for (int s = -1; s <= 1; s += 2) {
            // Individual seats straddle the center tunnel at the two physical rider offsets.
            float seat = s * 4.85F;
            hull.box(LEATHER, seat, 8.1F, -2.5F, 7.5F, 1.2F, 7);
            hull.box(BEAM, seat, 11.3F, -7.3F, 8, 7.6F, 1.8F);
            hull.box(LEATHER, seat, 11.8F, -6.4F, 6.8F, 6, 1.2F);
            hull.box(COPPER, seat, 15.3F, -7, 7.8F, 0.9F, 1.9F);
            hull.box(LEATHER, seat, 16.3F, -7, 5.6F, 1.6F, 1.8F);

            // Deep side skirts between the axles, with a brass running board.
            hull.box(DARK, s * 8.7F, 7.3F, 0, 1.5F, 4.6F, 25);
            hull.box(TEAL, s * 9, 8.6F, -1, 1.8F, 4, 12);
            hull.box(COPPER, s * 9.2F, 10.8F, -1, 1.9F, 0.8F, 12);
            hull.box(BEAM, s * 10, 5.2F, 0, 3.6F, 1, 10);
            hull.box(BRASS, s * 11.8F, 5.3F, 0, 0.6F, 0.8F, 10);
            hull.box(CANVAS, s * 10, 8.5F, -1, 0.4F, 1.1F, 9);
            hull.box(COPPER, s * 10.3F, 8.5F, -1, 0.7F, 3, 3);
            hull.box(BRASS, s * 10.8F, 8.5F, -1, 0.6F, 1.6F, 1.6F);

            // Copper lamp housings, sun visors and two stepped ivory ram teeth.
            hull.box(COPPER, s * 6.8F, 10.4F, 14.6F, 4.3F, 4.3F, 2.3F);
            hull.box(IRON, s * 6.8F, 10.4F, 15.8F, 3.5F, 3.5F, 0.5F);
            hull.box(LIGHT, s * 6.8F, 10.4F, 16.2F, 2.7F, 2.7F, 0.6F);
            hull.box(TEAL, s * 6.8F, 12.8F, 14.9F, 4.8F, 0.7F, 3.6F);
            hull.box(BRASS, s * 4.6F, 6, 16.4F, 2.8F, 2.8F, 2);
            hull.box(CANVAS, s * 4.6F, 6.3F, 18, 1.8F, 1.8F, 1.5F);
            hull.box(CANVAS, s * 4.6F, 7.1F, 19, 1.1F, 1.4F, 1);

            // Swept tail fins frame two inset jet nozzles.
            hull.box(DARK, s * 8, 12.2F, -10.6F, 1.6F, 6, 7);
            hull.box(TEAL, s * 8, 16, -12, 1.6F, 2.2F, 5);
            hull.box(TEAL, s * 8, 17.9F, -13.4F, 1.6F, 1.7F, 2.4F);
            hull.box(BRASS, s * 8, 19, -13.5F, 1.8F, 0.7F, 2.5F);
            var nozzle = PufferfishChariot.EXHAUST;
            float x = (float) nozzle.x * s;
            float y = (float) nozzle.y;
            float z = (float) nozzle.z;
            hull.box(IRON, x, y, z + 2.6F, 5.2F, 5.2F, 3.2F);
            hull.box(COPPER, x, y, z + 1.1F, 5.7F, 5.7F, 1.4F);
            hull.box(IRON, x, y, z + 0.3F, 4.4F, 4.4F, 0.6F);
        }
        hull.box(IRON, -4.7F, 10.5F, 3.8F, 1.1F, 6, 1.1F);
        yoke.box(BRASS, 0, 0, 0, 6.6F, 0.8F, 0.9F);
        yoke.box(COPPER, 0, 0, 0, 1.6F, 1.6F, 1.6F);
        yoke.box(BEAM, -3, 0, 0, 1, 1.1F, 2.6F);
        yoke.box(BEAM, 3, 0, 0, 1, 1.1F, 2.6F);
        axle.box(IRON, 8, 0, 0, 16, 2.4F, 2.4F);
        axle.box(COPPER, 1.5F, 0, 0, 3, 3.6F, 3.6F);
        axle.box(BRASS, 14.5F, 0, 0, 3, 3, 3);
    }

    /// Draws the rigid chassis and pivots the steering bar.
    void render(PoseStack pose, VertexConsumer buffer, int light, int overlay, float steer) {
        hull.render(pose, buffer, light, overlay);
        pose.pushPose();
        pose.translate(-4.7 / 16, 13.5 / 16, 3.8 / 16);
        pose.mulPose(Axis.YP.rotationDegrees(-steer));
        yoke.render(pose, buffer, light, overlay);
        pose.popPose();
    }

    /// Connects a side rail directly to the center of the fish.
    void renderAxle(PoseStack pose, VertexConsumer buffer, int light, int overlay, Vec3 hub) {
        double x = Math.copySign(8.5 / 16 * PufferfishChariot.CHASSIS_SCALE, hub.x);
        double y = 6.5 / 16 * PufferfishChariot.CHASSIS_SCALE;
        pose.pushPose();
        pose.translate(x, y, hub.z);
        pose.mulPose(Axis.ZP.rotation((float) Math.atan2(hub.y - y, hub.x - x)));
        pose.scale((float) Math.hypot(hub.x - x, hub.y - y), 1, 1);
        axle.render(pose, buffer, light, overlay);
        pose.popPose();
    }
}
