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
import org.glavo.mcmod.pufferfish.entity.PufferfishBalloon;
import org.jetbrains.annotations.NotNullByDefault;

/// Renders the balloon basket, four suspension lines and overhead giant pufferfish envelope.
@NotNullByDefault
public final class PufferfishBalloonRenderer extends EntityRenderer<PufferfishBalloon> {
    /// Shared atlas for the basket and rigging.
    public static final ResourceLocation TEXTURE = InventoryMenu.BLOCK_ATLAS;
    /// Basket and tether geometry model.
    private final PufferfishBalloonModel basketModel;
    /// Shared pufferfish model supporting deflation stages and overpressure swelling.
    private final DeflatingPufferfishModel<Entity> envelopeModel;

    /// Creates a balloon renderer from the entity renderer context.
    public PufferfishBalloonRenderer(EntityRendererProvider.Context context) {
        this(context, context.getModelSet());
    }

    /// Creates a balloon renderer directly from an entity model set.
    public PufferfishBalloonRenderer(EntityRendererProvider.Context context, EntityModelSet models) {
        super(context);
        this.shadowRadius = 1.25F;
        this.basketModel = new PufferfishBalloonModel();
        this.envelopeModel = new DeflatingPufferfishModel<>(models);
    }

    /// Returns the shared block atlas for the vehicle fittings.
    @Override
    public ResourceLocation getTextureLocation(PufferfishBalloon entity) {
        return TEXTURE;
    }

    /// Batches rigid fittings before switching to variant-specific fish textures.
    @Override
    public void render(PufferfishBalloon balloon, float entityYaw, float partialTick, PoseStack pose,
                       MultiBufferSource buffers, int packedLight) {
        pose.pushPose();
        pose.mulPose(Axis.YP.rotationDegrees(-entityYaw));

        float hurtTime = balloon.getHurtTime() - partialTick;
        float damage = Math.max(0.0F, balloon.getDamage() - partialTick);
        if (hurtTime > 0.0F) {
            float wobble = Mth.sin(hurtTime) * hurtTime * damage / 10.0F * balloon.getHurtDir();
            pose.mulPose(Axis.ZP.rotationDegrees(Mth.clamp(wobble * 0.4F, -10.0F, 10.0F)));
        }
        pose.mulPose(Axis.ZP.rotationDegrees(balloon.swayRoll(partialTick)));
        pose.mulPose(Axis.XP.rotationDegrees(balloon.swayPitch(partialTick)));

        var fish = balloon.balloonFish();
        boolean hasEnvelope = !fish.isEmpty();

        var basketBuffer = buffers.getBuffer(RenderType.entityCutoutNoCull(getTextureLocation(balloon)));
        basketModel.renderBasket(pose, basketBuffer, packedLight, OverlayTexture.NO_OVERLAY, balloon.swayRoll(partialTick));
        if (hasEnvelope) {
            int pressure = balloon.pressure();
            float age = balloon.tickCount + partialTick;
            float valvePulse = switch (balloon.valveState()) {
                case 1 -> 1.04F + 0.03F * Mth.sin(age * 0.30F);
                case -1 -> 0.94F + 0.02F * Mth.sin(age * 0.45F);
                default -> 1.00F + 0.015F * Mth.sin(age * 0.12F);
            };
            double jitterX = 0.0;
            double jitterY = 0.0;
            double jitterZ = 0.0;
            if (pressure >= 3) {
                double amp = 0.025 * (pressure - 2);
                jitterX = Math.sin(age * 2.3) * amp;
                jitterY = Math.cos(age * 2.9) * amp;
                jitterZ = Math.sin(age * 2.6) * amp;
            }
            float sizeScale = balloon.specs().visualScale();
            float visualScale = PufferfishBalloon.BASE_BALLOON_SCALE * sizeScale * valvePulse;
            int stage = org.glavo.mcmod.pufferfish.PufferfishDurability.deflationStage(fish);
            float bodySize = stage == 0 ? DeflatingPufferfishModel.pressureScale(pressure)
                    : DeflatingPufferfishModel.height(stage);
            float radius = visualScale * bodySize * 0.25F;
            // The smallest fish has a two-pixel body below its raised eyes.
            float halfHeight = stage == 3 ? radius * 2 / 3 : radius;
            float bodyOffset = stage == 3 ? -visualScale / 32 : 0;
            // Leave headroom beneath the burner even with a fully pressurized envelope.
            float centerY = Math.max(PufferfishBalloon.balloonCenterY(sizeScale), 1.86F + halfHeight * 1.4F);
            basketModel.renderHarness(pose, basketBuffer, packedLight, OverlayTexture.NO_OVERLAY,
                    jitterX, centerY + jitterY + bodyOffset, jitterZ, radius, halfHeight);

            // Switching to the envelope texture ends the fittings batch.
            pose.pushPose();
            pose.translate(jitterX, centerY + jitterY, jitterZ);
            pose.scale(visualScale, -visualScale, -visualScale);
            pose.translate(0.0F, -18.0F / 16.0F, 0.0F);
            envelopeModel.prepare(fish, pressure);
            envelopeModel.setupAnim(null, 0.0F, 0.0F, 0.0F, 0.0F, 0.0F);
            var texture = PufferfishTextures.entity(fish);
            envelopeModel.renderToBuffer(pose, buffers.getBuffer(RenderType.entityCutoutNoCull(texture)),
                    packedLight, OverlayTexture.NO_OVERLAY, 0xFFFFFFFF);
            PufferfishVisualOverlays.render(fish, pose, buffers, OverlayTexture.NO_OVERLAY);
            pose.popPose();
        }

        pose.popPose();
        super.render(balloon, entityYaw, partialTick, pose, buffers, packedLight);
    }
}
