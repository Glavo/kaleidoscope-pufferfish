// Copyright (c) 2026 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.world.phys.Vec3;
import org.glavo.mcmod.pufferfish.entity.PufferfishChariot;
import org.jetbrains.annotations.NotNullByDefault;

/// Chassis geometry for the four-wheel pufferfish chariot with telescoping axles and a copper ram bumper.
@NotNullByDefault
public final class PufferfishChariotModel extends EntityModel<PufferfishChariot> {
    /// Root model part holding the main chassis frame, seat, copper trim, and ram bumper.
    private final ModelPart root;
    /// Reusable unit cube rendered dynamically for each telescoping axle strut.
    private final ModelPart axleCube;

    /// Constructs and bakes the 64x64 chariot chassis geometry in Y-up model coordinates.
    public PufferfishChariotModel() {
        var mesh = new MeshDefinition();
        var rootPart = mesh.getRoot();

        // Wooden cargo deck floor.
        rootPart.addOrReplaceChild("deck", CubeListBuilder.create()
                .texOffs(0, 0).addBox(-8.5F, 6.0F, -12.5F, 17.0F, 1.5F, 24.5F), PartPose.ZERO);

        // Dark prismarine perimeter beams and central keel.
        rootPart.addOrReplaceChild("beams", CubeListBuilder.create()
                .texOffs(0, 26).addBox(-9.5F, 5.0F, -13.5F, 1.5F, 3.0F, 27.0F)
                .texOffs(0, 26).addBox(8.0F, 5.0F, -13.5F, 1.5F, 3.0F, 27.0F)
                .texOffs(0, 26).addBox(-9.5F, 5.0F, 11.5F, 19.0F, 3.0F, 2.0F)
                .texOffs(0, 26).addBox(-9.5F, 5.0F, -13.5F, 19.0F, 3.0F, 2.0F)
                .texOffs(0, 26).addBox(-1.5F, 4.5F, -12.5F, 3.0F, 1.5F, 24.5F), PartPose.ZERO);

        // Seat bench, driver backrest, side rails, tailgate, and steering column.
        rootPart.addOrReplaceChild("cabin", CubeListBuilder.create()
                .texOffs(0, 42).addBox(-7.5F, 7.5F, -5.5F, 15.0F, 1.5F, 6.5F)
                .texOffs(0, 42).addBox(-7.5F, 9.0F, -6.5F, 15.0F, 6.0F, 1.5F)
                .texOffs(0, 50).addBox(-9.2F, 8.0F, -12.0F, 1.2F, 3.5F, 19.5F)
                .texOffs(0, 50).addBox(8.0F, 8.0F, -12.0F, 1.2F, 3.5F, 19.5F)
                .texOffs(0, 50).addBox(-9.2F, 8.0F, -13.2F, 18.4F, 4.2F, 1.2F)
                .texOffs(34, 42).addBox(-5.5F, 7.5F, 6.0F, 1.2F, 6.5F, 1.2F)
                .texOffs(34, 42).addBox(-7.5F, 13.5F, 6.0F, 5.2F, 1.2F, 1.2F), PartPose.ZERO);

        // Oxidized copper corner brackets and rivets.
        rootPart.addOrReplaceChild("copper_trim", CubeListBuilder.create()
                .texOffs(36, 0).addBox(-10.0F, 4.8F, 11.2F, 2.5F, 3.8F, 2.8F)
                .texOffs(36, 0).addBox(7.5F, 4.8F, 11.2F, 2.5F, 3.8F, 2.8F)
                .texOffs(36, 0).addBox(-10.0F, 4.8F, -14.0F, 2.5F, 3.8F, 2.8F)
                .texOffs(36, 0).addBox(7.5F, 4.8F, -14.0F, 2.5F, 3.8F, 2.8F), PartPose.ZERO);

        // Bronze pufferfish-spike front ram bumper.
        rootPart.addOrReplaceChild("ram_bumper", CubeListBuilder.create()
                .texOffs(36, 12).addBox(-10.2F, 5.4F, 13.5F, 20.4F, 2.8F, 1.8F)
                .texOffs(36, 20).addBox(-1.2F, 5.8F, 15.3F, 2.4F, 2.0F, 4.2F)
                .texOffs(36, 20).addBox(-7.0F, 6.0F, 15.3F, 1.8F, 1.6F, 3.0F)
                .texOffs(36, 20).addBox(5.2F, 6.0F, 15.3F, 1.8F, 1.6F, 3.0F), PartPose.ZERO);

        var axleMesh = new MeshDefinition();
        axleMesh.getRoot().addOrReplaceChild("strut", CubeListBuilder.create()
                .texOffs(36, 28).addBox(0.0F, -0.8F, -0.8F, 1.0F, 1.6F, 1.6F), PartPose.ZERO);

        this.root = LayerDefinition.create(mesh, 64, 64).bakeRoot();
        this.axleCube = LayerDefinition.create(axleMesh, 64, 64).bakeRoot().getChild("strut");
    }

    @Override
    public void setupAnim(PufferfishChariot entity, float limbSwing, float limbSwingAmount, float ageInTicks, float netHeadYaw, float headPitch) {
        // Chassis animation is applied dynamically during rendering.
    }

    @Override
    public void renderToBuffer(PoseStack pose, VertexConsumer buffer, int light, int overlay, int color) {
        root.render(pose, buffer, light, overlay, color);
    }

    /// Renders one telescoping axle connecting the scaled chassis side beam to the scaled wheel hub offset.
    public void renderAxle(PoseStack pose, VertexConsumer buffer, int light, int overlay, int slot, Vec3 wheelLocalOffset) {
        float chassisScale = PufferfishChariot.CHASSIS_SCALE;
        float anchorX = ((slot == PufferfishChariot.FRONT_LEFT || slot == PufferfishChariot.REAR_LEFT) ? -8.5F : 8.5F) * chassisScale;
        float anchorY = 6.5F * chassisScale;
        float anchorZ = (float) (wheelLocalOffset.z * 16.0);
        float hubX = (float) (wheelLocalOffset.x * 16.0);
        float hubY = (float) (wheelLocalOffset.y * 16.0);
        float dx = hubX - anchorX;
        float dy = hubY - anchorY;
        float length = (float) Math.hypot(dx, dy);
        if (length < 0.2F) return;

        pose.pushPose();
        pose.translate(anchorX / 16.0F, anchorY / 16.0F, anchorZ / 16.0F);
        float angleZ = (float) Math.atan2(dy, dx);
        pose.mulPose(com.mojang.math.Axis.ZP.rotation(angleZ));
        pose.scale(length, 1.35F, 1.35F);
        axleCube.render(pose, buffer, light, overlay, 0xFFFFFFFF);
        pose.popPose();
    }
}
