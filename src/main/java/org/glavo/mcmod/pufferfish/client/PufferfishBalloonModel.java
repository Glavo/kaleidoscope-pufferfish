// Copyright (c) 2026 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import org.glavo.mcmod.pufferfish.entity.PufferfishBalloon;
import org.jetbrains.annotations.NotNullByDefault;

/// Basket, copper valve ring, prismarine counterweight and dynamic tether chain geometry for the balloon.
@NotNullByDefault
public final class PufferfishBalloonModel extends EntityModel<PufferfishBalloon> {
    /// Root model part holding the basket deck, open rails, copper frame and counterweight.
    private final ModelPart root;
    /// Reusable unit strut rendered for each of the four diagonal tether chains.
    private final ModelPart chainLink;

    /// Constructs and bakes the 64x64 balloon basket model in Y-up pixel units.
    public PufferfishBalloonModel() {
        var mesh = new MeshDefinition();
        var rootPart = mesh.getRoot();

        // Dark prismarine counterweight rim beneath the basket deck.
        rootPart.addOrReplaceChild("counterweight", CubeListBuilder.create()
                .texOffs(0, 26).addBox(-11.0F, 0.0F, -11.0F, 22.0F, 2.0F, 22.0F), PartPose.ZERO);

        // Wooden basket floor.
        rootPart.addOrReplaceChild("floor", CubeListBuilder.create()
                .texOffs(0, 0).addBox(-12.0F, 2.0F, -12.0F, 24.0F, 2.0F, 24.0F), PartPose.ZERO);

        // Half-height perimeter rails leaving clear sightlines for both riders.
        rootPart.addOrReplaceChild("rails", CubeListBuilder.create()
                .texOffs(0, 50).addBox(-12.0F, 10.0F, 10.5F, 24.0F, 2.2F, 1.5F)
                .texOffs(0, 50).addBox(-12.0F, 10.0F, -12.0F, 24.0F, 2.2F, 1.5F)
                .texOffs(0, 50).addBox(-12.0F, 10.0F, -10.5F, 1.5F, 2.2F, 21.0F)
                .texOffs(0, 50).addBox(10.5F, 10.0F, -10.5F, 1.5F, 2.2F, 21.0F)
                .texOffs(0, 50).addBox(-12.0F, 4.0F, 10.5F, 24.0F, 2.0F, 1.5F)
                .texOffs(0, 50).addBox(-12.0F, 4.0F, -12.0F, 24.0F, 2.0F, 1.5F), PartPose.ZERO);

        // Oxidized copper corner posts and mounting brackets extending upward to chain anchors.
        rootPart.addOrReplaceChild("posts", CubeListBuilder.create()
                .texOffs(36, 0).addBox(-12.5F, 2.0F, -12.5F, 2.5F, 11.5F, 2.5F)
                .texOffs(36, 0).addBox(10.0F, 2.0F, -12.5F, 2.5F, 11.5F, 2.5F)
                .texOffs(36, 0).addBox(-12.5F, 2.0F, 10.0F, 2.5F, 11.5F, 2.5F)
                .texOffs(36, 0).addBox(10.0F, 2.0F, 10.0F, 2.5F, 11.5F, 2.5F), PartPose.ZERO);

        // Overhead copper deflation-valve ring suspended above rider head height.
        rootPart.addOrReplaceChild("valve_ring", CubeListBuilder.create()
                .texOffs(36, 16).addBox(-6.0F, 25.5F, -6.0F, 12.0F, 1.6F, 1.6F)
                .texOffs(36, 16).addBox(-6.0F, 25.5F, 4.4F, 12.0F, 1.6F, 1.6F)
                .texOffs(36, 16).addBox(-6.0F, 25.5F, -4.4F, 1.6F, 1.6F, 8.8F)
                .texOffs(36, 16).addBox(4.4F, 25.5F, -4.4F, 1.6F, 1.6F, 8.8F), PartPose.ZERO);

        var chainMesh = new MeshDefinition();
        chainMesh.getRoot().addOrReplaceChild("link", CubeListBuilder.create()
                .texOffs(40, 28).addBox(-0.6F, 0.0F, -0.6F, 1.2F, 1.0F, 1.2F), PartPose.ZERO);

        this.root = LayerDefinition.create(mesh, 64, 64).bakeRoot();
        this.chainLink = LayerDefinition.create(chainMesh, 64, 64).bakeRoot().getChild("link");
    }

    @Override
    public void setupAnim(PufferfishBalloon entity, float limbSwing, float limbSwingAmount, float ageInTicks, float netHeadYaw, float headPitch) {
        // Dynamic sway is applied by the renderer.
    }

    @Override
    public void renderToBuffer(PoseStack pose, VertexConsumer buffer, int light, int overlay, int color) {
        root.render(pose, buffer, light, overlay, color);
    }

    /// Renders all four iron tether chains from the basket corner posts up to the overhead envelope equator.
    public void renderTethers(PoseStack pose, VertexConsumer buffer, int light, int overlay, float topYBlocks, float topSpreadBlocks) {
        float startY = 13.0F / 16.0F;
        float startXZ = 11.2F / 16.0F;
        float endY = Math.max(startY + 0.5F, topYBlocks);
        for (int sx = -1; sx <= 1; sx += 2) {
            for (int sz = -1; sz <= 1; sz += 2) {
                float x0 = sx * startXZ;
                float z0 = sz * startXZ;
                float x1 = sx * topSpreadBlocks;
                float z1 = sz * topSpreadBlocks;
                float dx = x1 - x0;
                float dy = endY - startY;
                float dz = z1 - z0;
                float length = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
                if (length < 0.05F) continue;

                float yaw = (float) Math.atan2(dx, dz);
                float horiz = (float) Math.hypot(dx, dz);
                float pitch = (float) Math.atan2(horiz, dy);

                pose.pushPose();
                pose.translate(x0, startY, z0);
                pose.mulPose(Axis.YP.rotation(yaw));
                pose.mulPose(Axis.XP.rotation(pitch));
                pose.scale(1.0F, length * 16.0F, 1.0F);
                chainLink.render(pose, buffer, light, overlay, 0xFFFFFFFF);
                pose.popPose();
            }
        }
    }
}
