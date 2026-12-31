// Copyright (c) 2026 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.model.geom.EntityModelSet;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.inventory.InventoryMenu;
import org.glavo.mcmod.pufferfish.PufferfishSize;
import org.glavo.mcmod.pufferfish.entity.PufferfishChariot;
import org.jetbrains.annotations.NotNullByDefault;

/// Renders the pufferfish chariot chassis and four live-animated pufferfish wheel slots.
@NotNullByDefault
public final class PufferfishChariotRenderer extends EntityRenderer<PufferfishChariot> {
    /// Shared atlas for the chassis and moving fittings.
    public static final ResourceLocation TEXTURE = InventoryMenu.BLOCK_ATLAS;
    /// Chassis and telescoping axle geometry model.
    private final PufferfishChariotModel chassisModel;
    /// Shared pufferfish model supporting all four deflation stages and overpressure swelling.
    private final DeflatingPufferfishModel<Entity> wheelModel;

    /// Creates a chariot renderer from the entity renderer context.
    public PufferfishChariotRenderer(EntityRendererProvider.Context context) {
        this(context, context.getModelSet());
    }

    /// Creates a chariot renderer directly from an entity model set.
    public PufferfishChariotRenderer(EntityRendererProvider.Context context, EntityModelSet models) {
        super(context);
        this.shadowRadius = 1.35F;
        this.chassisModel = new PufferfishChariotModel();
        this.wheelModel = new DeflatingPufferfishModel<>(models);
    }

    /// Returns the shared block atlas for the vehicle fittings.
    @Override
    public ResourceLocation getTextureLocation(PufferfishChariot entity) {
        return TEXTURE;
    }

    /// Batches rigid fittings before switching to variant-specific fish textures.
    @Override
    public void render(PufferfishChariot chariot, float entityYaw, float partialTick, PoseStack pose, MultiBufferSource buffers, int packedLight) {
        pose.pushPose();
        // Match physical local coordinates: +Z forward, +Y up, -X left, +X right.
        pose.mulPose(Axis.YP.rotationDegrees(-entityYaw));

        float hurtTime = chariot.getHurtTime() - partialTick;
        float damage = chariot.getDamage() - partialTick;
        if (damage < 0.0F) damage = 0.0F;
        if (hurtTime > 0.0F) {
            float wobble = Mth.sin(hurtTime) * hurtTime * damage / 10.0F * chariot.getHurtDir();
            pose.mulPose(Axis.ZP.rotationDegrees(Mth.clamp(wobble * 0.4F, -10.0F, 10.0F)));
        }

        // Apply imbalance roll and boost/slope pitch.
        pose.mulPose(Axis.ZP.rotationDegrees(chariot.roll(partialTick)));
        pose.mulPose(Axis.XP.rotationDegrees(chariot.chassisPitch(partialTick)));

        var chassisBuffer = buffers.getBuffer(RenderType.entityCutoutNoCull(getTextureLocation(chariot)));
        pose.pushPose();
        float chassisScale = PufferfishChariot.CHASSIS_SCALE;
        pose.scale(chassisScale, chassisScale, chassisScale);
        chassisModel.render(pose, chassisBuffer, packedLight, OverlayTexture.NO_OVERLAY,
                chariot.steerAngle(), chariot.boostTicks() > 0);
        pose.popPose();

        float steer = chariot.steerAngle();
        float spin = chariot.wheelSpin(partialTick);
        float squash = chariot.squash(partialTick);
        // Precompute hub offsets and render all axles in the chassis batch before switching RenderTypes.
        var wheelOffsets = new net.minecraft.world.phys.Vec3[PufferfishChariot.WHEEL_COUNT];
        for (int slot = 0; slot < PufferfishChariot.WHEEL_COUNT; slot++) {
            var wheel = chariot.wheel(slot);
            float scale = wheel.isEmpty() ? 1.0F : PufferfishSize.chariotWheelScale(wheel);
            var local = PufferfishChariot.wheelLocalOffset(slot, scale);
            wheelOffsets[slot] = local;
            chassisModel.renderAxle(pose, chassisBuffer, packedLight, OverlayTexture.NO_OVERLAY, local);
            if (!wheel.isEmpty()) {
                pose.pushPose();
                pose.translate(local.x, local.y, local.z);
                orientWheel(pose, local.z > 0, steer, squash, spin);
                pose.scale(scale, scale, scale);
                chassisModel.renderRim(pose, chassisBuffer, packedLight, OverlayTexture.NO_OVERLAY, local.x > 0);
                pose.popPose();
            }
        }

        float age = chariot.tickCount + partialTick;

        for (int slot = 0; slot < PufferfishChariot.WHEEL_COUNT; slot++) {
            var wheel = chariot.wheel(slot);
            if (wheel.isEmpty()) continue;
            float scale = PufferfishSize.chariotWheelScale(wheel);
            var local = wheelOffsets[slot];

            int pressure = chariot.pressure(slot);
            pose.pushPose();
            double jitterX = 0.0;
            double jitterY = 0.0;
            double jitterZ = 0.0;
            if (pressure >= 3) {
                double amp = 0.015 * (pressure - 2);
                jitterX = Math.sin(age * 2.1 + slot * 1.7) * amp;
                jitterY = Math.cos(age * 2.7 + slot * 1.1) * amp;
                jitterZ = Math.sin(age * 2.4 + slot * 2.3) * amp;
            }
            pose.translate(local.x + jitterX, local.y + jitterY, local.z + jitterZ);

            orientWheel(pose, local.z > 0, steer, squash, spin);

            // Flip the vanilla pufferfish model upright with its face oriented toward +Z, centered at the hub.
            float visualScale = scale * PufferfishChariot.BASE_WHEEL_SCALE;
            pose.scale(visualScale, -visualScale, -visualScale);
            pose.translate(0.0F, -18.0F / 16.0F, 0.0F);
            wheelModel.prepare(wheel, pressure);
            wheelModel.setupAnim(null, 0.0F, 0.0F, 0.0F, 0.0F, 0.0F);
            var wheelTexture = PufferfishTextures.entity(wheel);
            wheelModel.renderToBuffer(pose, buffers.getBuffer(RenderType.entityCutoutNoCull(wheelTexture)),
                    packedLight, OverlayTexture.NO_OVERLAY, 0xFFFFFFFF);
            PufferfishVisualOverlays.render(wheel, pose, buffers, OverlayTexture.NO_OVERLAY);
            pose.popPose();
        }

        pose.popPose();
        super.render(chariot, entityYaw, partialTick, pose, buffers, packedLight);
    }

    /// Applies the same steering, impact compression and spin to the rim and its fish.
    private static void orientWheel(PoseStack pose, boolean front, float steer, float squash, float spin) {
        // Front wheels pivot around Y when steering.
        if (front) {
            pose.mulPose(Axis.YP.rotationDegrees(-steer));
        }
        // Apply brief vertical squash and lateral stretch on boost or hard landing.
        if (squash > 0.001F) {
            pose.scale(1.0F + squash * 0.20F, 1.0F - squash * 0.35F, 1.0F + squash * 0.20F);
        }
        // Spin forward around the lateral axle axis.
        pose.mulPose(Axis.XP.rotation(spin));
    }
}
