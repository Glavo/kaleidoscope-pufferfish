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
import net.minecraft.world.entity.Entity;
import org.glavo.mcmod.pufferfish.PufferfishSize;
import org.glavo.mcmod.pufferfish.weather.RainPufferfish;
import org.jetbrains.annotations.NotNullByDefault;

/// Renders falling rain pufferfish with inflated wobble for volatile explosive drops.
@NotNullByDefault
public final class RainPufferfishRenderer extends EntityRenderer<RainPufferfish> {
    /// Shared pufferfish model supporting deflation stages and overpressure swelling.
    private final DeflatingPufferfishModel<Entity> model;

    /// Creates a falling rain pufferfish renderer from the entity renderer context.
    public RainPufferfishRenderer(EntityRendererProvider.Context context) {
        this(context, context.getModelSet());
    }

    /// Creates a falling rain pufferfish renderer directly from an entity model set.
    public RainPufferfishRenderer(EntityRendererProvider.Context context, EntityModelSet models) {
        super(context);
        this.shadowRadius = 0.3F;
        this.model = new DeflatingPufferfishModel<>(models);
    }

    @Override
    public ResourceLocation getTextureLocation(RainPufferfish entity) {
        return PufferfishTextures.entity(entity.fish());
    }

    @Override
    public void render(RainPufferfish entity, float entityYaw, float partialTick, PoseStack pose, MultiBufferSource buffers, int packedLight) {
        var fish = entity.fish();
        float scale = PufferfishSize.scale(fish);
        float age = entity.tickCount + partialTick;
        float wobble = entity.wobble(partialTick);

        pose.pushPose();
        pose.translate(wobble, 0.28 + Math.abs(wobble) * 0.5, -wobble);
        pose.mulPose(Axis.YP.rotationDegrees(age * (entity.isVolatile() ? 18.0F : 7.0F)));
        pose.mulPose(Axis.XP.rotationDegrees(entity.isVolatile() ? 12.0F : 25.0F));
        pose.scale(scale, -scale, -scale);
        pose.translate(0.0F, -18.0F / 16.0F, 0.0F);

        model.prepare(fish, entity.isVolatile() ? 4.0F : 0.0F);
        model.setupAnim(null, 0.0F, 0.0F, 0.0F, 0.0F, 0.0F);
        var texture = PufferfishTextures.entity(fish);
        model.renderToBuffer(pose, buffers.getBuffer(RenderType.entityCutoutNoCull(texture)),
                packedLight, OverlayTexture.NO_OVERLAY, 0xFFFFFFFF);
        RadiantPufferfishVisuals.render(fish, pose, buffers, OverlayTexture.NO_OVERLAY);
        pose.popPose();

        super.render(entity, entityYaw, partialTick, pose, buffers, packedLight);
    }
}
