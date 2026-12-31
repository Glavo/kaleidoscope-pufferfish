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
import org.glavo.mcmod.pufferfish.PufferfishPlease;
import org.glavo.mcmod.pufferfish.entity.PufferfishBalloon;
import org.jetbrains.annotations.NotNullByDefault;

/// Renders the balloon basket, four dynamic iron tether chains and overhead giant pufferfish envelope.
@NotNullByDefault
public final class PufferfishBalloonRenderer extends EntityRenderer<PufferfishBalloon> {
    /// Texture location for the basket, copper valve ring and chains.
    public static final ResourceLocation TEXTURE = PufferfishPlease.id("textures/entity/balloon/pufferfish_balloon.png");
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

    @Override
    public ResourceLocation getTextureLocation(PufferfishBalloon entity) {
        return TEXTURE;
    }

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
        float sizeScale = hasEnvelope ? balloon.specs().visualScale() : 1.0F;
        float centerY = PufferfishBalloon.balloonCenterY(sizeScale);

        // Pass 1: draw basket, valve ring, and all four tether chains in one unbroken texture batch.
        var basketBuffer = buffers.getBuffer(RenderType.entityCutoutNoCull(getTextureLocation(balloon)));
        basketModel.setupAnim(balloon, 0.0F, 0.0F, balloon.tickCount + partialTick, 0.0F, 0.0F);
        basketModel.renderToBuffer(pose, basketBuffer, packedLight, OverlayTexture.NO_OVERLAY, 0xFFFFFFFF);
        if (hasEnvelope) {
            float spread = 0.55F + 0.35F * sizeScale;
            basketModel.renderTethers(pose, basketBuffer, packedLight, OverlayTexture.NO_OVERLAY, centerY - 0.15F, spread);
        }

        // Pass 2: acquire a fresh BufferSource consumer for the overhead pufferfish envelope texture.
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
            pose.pushPose();
            pose.translate(jitterX, centerY + jitterY, jitterZ);
            float visualScale = PufferfishBalloon.BASE_BALLOON_SCALE * sizeScale * valvePulse;
            pose.scale(visualScale, -visualScale, -visualScale);
            pose.translate(0.0F, -18.0F / 16.0F, 0.0F);
            envelopeModel.prepare(fish, pressure);
            envelopeModel.setupAnim(null, 0.0F, 0.0F, 0.0F, 0.0F, 0.0F);
            var texture = PufferfishTextures.entity(fish);
            envelopeModel.renderToBuffer(pose, buffers.getBuffer(RenderType.entityCutoutNoCull(texture)),
                    packedLight, OverlayTexture.NO_OVERLAY, 0xFFFFFFFF);
            RadiantPufferfishVisuals.render(fish, pose, buffers, OverlayTexture.NO_OVERLAY);
            VoidPufferfishVisuals.render(fish, pose, buffers, OverlayTexture.NO_OVERLAY);
            pose.popPose();
        }

        pose.popPose();
        super.render(balloon, entityYaw, partialTick, pose, buffers, packedLight);
    }
}
