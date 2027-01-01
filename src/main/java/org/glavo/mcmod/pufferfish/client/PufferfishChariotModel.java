// Copyright (c) 2027 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish.client;

import static org.glavo.mcmod.pufferfish.client.VehicleParts.Finish.*;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;
import org.glavo.mcmod.pufferfish.PufferfishSkinBlock;
import org.glavo.mcmod.pufferfish.entity.PufferfishChariot;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;

/// Timber chariot with a hide-covered bow, a shared bench and two fixed bronze exhausts.
@NotNullByDefault
public final class PufferfishChariotModel {
    /// Planked bed and gunwales in model pixels, with +Z pointing forward.
    private final VehicleParts bed = new VehicleParts();
    /// One leaf of the folded front shield, mirrored about the stem.
    private final VehicleParts shield = new VehicleParts();
    /// Square bronze boss set diagonally over the seam.
    private final VehicleParts boss = new VehicleParts();
    /// Slightly reclined bench back and rear hide panel.
    private final VehicleParts back = new VehicleParts();
    /// Wooden tiller that follows the front fish.
    private final VehicleParts tiller = new VehicleParts();
    /// Inboard supports shared by occupied and empty slots.
    private final VehicleParts axle = new VehicleParts();

    /// Builds the fixed wood and metalwork once. The skin sprite is resolved at draw time.
    public PufferfishChariotModel() {
        bed.box(BEAM, 0, 5.8F, 0, 17, 2.2F, 24);
        bed.box(WOOD, 0, 7, -0.6F, 18, 1, 22);
        for (int side = -1; side <= 1; side += 2) {
            bed.box(BEAM, side * 6, 4.6F, -0.8F, 2, 1.6F, 24);
            bed.box(BEAM, 0, 6.4F, side * 11.5F, 19, 2.3F, 2.5F);

            // Low sill, inset hide and a bound handrail between the corner posts.
            float x = side * 9;
            bed.box(WOOD, x, 9, 0, 1.2F, 5.8F, 20);
            bed.hide(x, 9.8F, 0, 1.5F, 5.3F, 16);
            bed.box(BEAM, x, 12.6F, 0, 1.8F, 1.2F, 18);
            bed.box(WOOD, x, 6.9F, 0, 1.9F, 1.3F, 18);
            for (int end = -1; end <= 1; end += 2) {
                float z = end * 8.6F;
                bed.box(BEAM, x, 10.6F, z, 1.8F, 9, 1.9F);
                bed.box(COPPER, x, 15, z, 2.1F, 1, 2.2F);
                bed.box(ROPE, x, 12.6F, end * 7, 2, 1.5F, 1.4F);
                bed.box(BEAM, x, 9.7F, end * 5.1F, 1.7F, 5.5F, 0.9F);
                bed.box(BRASS, side * 9.9F, 10, end * 5.1F, 0.4F, 0.9F, 0.9F);
                bed.box(BRASS, side * 9.8F, 10, z, 0.8F, 1, 1);
            }
            bed.box(BEAM, side * 10, 5.1F, -0.6F, 4, 1.1F, 8);
            bed.box(WOOD, side * 10.6F, 5.8F, -0.6F, 3.2F, 0.5F, 7.8F);
            exhaust(side);
        }

        // A single bench places the top of its cushion at the rider attachment height.
        bed.hide(0, 8, -2.9F, 16.8F, 1.1F, 7.5F);
        bed.box(WOOD, 0, 9, -10.3F, 17, 4, 4);
        back.box(BEAM, 0, 3.5F, 0, 17.7F, 7, 1.8F);
        back.hide(0, 3.8F, 0, 15.1F, 6.4F, 2.5F);
        back.box(WOOD, 0, 7.4F, 0, 19, 1.2F, 2.6F);
        for (int side = -1; side <= 1; side += 2) {
            back.box(COPPER, side * 8, 7.4F, 0, 1.4F, 1.6F, 2.9F);
        }

        // Each leaf meets the stem at x=0 and runs back to the corner post.
        shield.box(WOOD, 4.9F, 0, 0, 9.8F, 9.4F, 1.4F);
        shield.hide(4.8F, 0, 0, 8.4F, 8.5F, 1.7F);
        shield.box(BEAM, 5, 4.4F, 0, 10.4F, 1.2F, 2.1F);
        shield.box(BEAM, 5, -4.4F, 0, 10.4F, 1.5F, 2.2F);
        shield.box(WOOD, 9.3F, 0, 0, 1.4F, 10.4F, 2.2F);
        shield.box(COPPER, 9.3F, 4.7F, 0, 1.8F, 1.6F, 2.5F);
        shield.box(COPPER, 9.3F, -4.6F, 0, 1.8F, 1.7F, 2.5F);
        for (int end = -1; end <= 1; end += 2) {
            shield.box(BRASS, 7.5F, end * 2.7F, 0.9F, 0.9F, 0.9F, 0.5F);
        }

        bed.box(BEAM, 0, 10.3F, 13.5F, 2.2F, 11.8F, 2.2F);
        bed.box(COPPER, 0, 16.3F, 13.8F, 2.6F, 1.3F, 2.6F);
        bed.box(COPPER, 0, 5.3F, 13.3F, 2.7F, 2.1F, 2.6F);
        boss.box(BEAM, 0, 0, 0, 5.6F, 5.6F, 1.1F);
        boss.box(COPPER, 0, 0, 0.6F, 4.7F, 4.7F, 1);
        boss.box(BRASS, 0, 0, 1.25F, 2.5F, 2.5F, 1);

        bed.box(BEAM, -4.9F, 10, 4.5F, 1.1F, 6.4F, 1.1F);
        tiller.box(WOOD, 0, 0, 0, 6.2F, 1, 1.1F);
        tiller.box(COPPER, 0, 0, 0, 1.7F, 1.6F, 1.6F);
        tiller.box(ROPE, -2.6F, 0, 0, 1.4F, 1.2F, 1.3F);
        tiller.box(ROPE, 2.6F, 0, 0, 1.4F, 1.2F, 1.3F);
        axle.box(BEAM, 8, 0, 0, 16, 2.4F, 2.4F);
        axle.box(COPPER, 1.5F, 0, 0, 3, 3.6F, 3.6F);
    }

    /// Recesses a dark bore behind a fixed copper collar at the particle origin.
    private void exhaust(int side) {
        var nozzle = PufferfishChariot.EXHAUST;
        float x = (float) nozzle.x * side;
        float y = (float) nozzle.y;
        float z = (float) nozzle.z;
        bed.box(COPPER, x, y, z + 2.5F, 4.8F, 4.8F, 3.8F);
        bed.box(IRON, x, y, z + 0.75F, 3.8F, 3.8F, 0.8F);
        for (int edge = -1; edge <= 1; edge += 2) {
            bed.box(COPPER, x + edge * 2.2F, y, z + 0.8F, 1, 3.4F, 1.6F);
            bed.box(COPPER, x, y + edge * 2.2F, z + 0.8F, 5.4F, 1, 1.6F);
        }
    }

    /// Draws the chassis and supports. An item preview uses empty axles and centered steering.
    void render(PoseStack pose, VertexConsumer buffer, int light, int overlay, PufferfishSkinBlock skin,
                @Nullable PufferfishChariot chariot) {
        pose.pushPose();
        float size = PufferfishChariot.CHASSIS_SCALE;
        pose.scale(size, size, size);
        var hide = Minecraft.getInstance().getBlockRenderer().getBlockModelShaper().getParticleIcon(skin.defaultBlockState());
        bed.render(pose, buffer, light, overlay, hide);
        pose.pushPose();
        pose.translate(0, 7.5 / 16, -7.8 / 16);
        pose.mulPose(Axis.XP.rotationDegrees(-10));
        back.render(pose, buffer, light, overlay, hide);
        pose.popPose();

        pose.pushPose();
        pose.translate(0, 10.8 / 16, 13.7 / 16);
        pose.mulPose(Axis.XP.rotationDegrees(6));
        for (int side = -1; side <= 1; side += 2) {
            pose.pushPose();
            pose.scale(side, 1, 1);
            pose.mulPose(Axis.YP.rotationDegrees(27));
            shield.render(pose, buffer, light, overlay, hide);
            pose.popPose();
        }
        pose.translate(0, 0, 1.6 / 16);
        pose.mulPose(Axis.ZP.rotationDegrees(45));
        boss.render(pose, buffer, light, overlay);
        pose.popPose();

        pose.pushPose();
        pose.translate(-4.9 / 16, 13.2 / 16, 4.5 / 16);
        if (chariot != null) pose.mulPose(Axis.YP.rotationDegrees(-chariot.steerAngle()));
        tiller.render(pose, buffer, light, overlay);
        pose.popPose();
        pose.popPose();

        for (int slot = 0; slot < PufferfishChariot.WHEEL_COUNT; slot++) {
            var hub = chariot == null ? PufferfishChariot.wheelLocalOffset(slot, 1) : chariot.wheelOffset(slot);
            renderAxle(pose, buffer, light, overlay, hub);
        }
    }

    /// Connects a side rail directly to the center of the fish.
    private void renderAxle(PoseStack pose, VertexConsumer buffer, int light, int overlay, Vec3 hub) {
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
