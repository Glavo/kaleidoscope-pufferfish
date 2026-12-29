// Copyright (c) 2026 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish.client;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import org.glavo.mcmod.pufferfish.shoal.PelagicLeviathan;
import org.jetbrains.annotations.NotNullByDefault;

/// Renders the living five-crowned guardian at its interpolated combat size.
@NotNullByDefault
public final class PelagicLeviathanRenderer extends MobRenderer<PelagicLeviathan, PelagicLeviathanModel> {
    /// Pale mineral grain takes the model's individual scale and fin colors.
    private static final ResourceLocation SKIN = ResourceLocation.withDefaultNamespace("textures/block/calcite.png");

    /// Creates the model once per renderer reload.
    public PelagicLeviathanRenderer(EntityRendererProvider.Context context) {
        super(context, new PelagicLeviathanModel(), 2.5F);
    }

    /// Matches the full width and height of the expanding hit box.
    @Override
    protected void scale(PelagicLeviathan entity, PoseStack pose, float partialTick) {
        float size = 5 + 3 * entity.inflation(partialTick);
        pose.scale(size, size, size);
    }

    /// Light from the gill slits keeps the outline readable on the deep seabed.
    @Override
    protected int getBlockLightLevel(PelagicLeviathan entity, BlockPos pos) {
        return Math.max(7, super.getBlockLightLevel(entity, pos));
    }

    /// All parts share a single texture and render pass.
    @Override
    public ResourceLocation getTextureLocation(PelagicLeviathan entity) {
        return SKIN;
    }
}
