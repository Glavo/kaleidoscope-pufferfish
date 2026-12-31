// Copyright (c) 2027 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import java.util.EnumMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.PlayerSkin;
import net.minecraft.world.entity.player.PlayerModelPart;
import org.glavo.mcmod.pufferfish.umbrella.PufferfishUmbrellaStyle;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;

/// Draws the wielder's own arm from a point below the camera to the moving handle.
@NotNullByDefault
final class UmbrellaSleeves {
    /// Unposed arms avoid changing the shared player renderer during a hand pass.
    private static final Map<PlayerSkin.Model, PlayerModel<LocalPlayer>> MODELS = new EnumMap<>(PlayerSkin.Model.class);

    /// First-person rendering only.
    private UmbrellaSleeves() {}

    /// Drop baked layers on resource reload.
    static void reset() {
        MODELS.clear();
    }

    /// The iron grip has a second support point when the other hand is free.
    static void draw(PoseStack pose, MultiBufferSource buffers, int light, UmbrellaMotionSample frame, float side) {
        @Nullable var player = Minecraft.getInstance().player;
        if (player == null || player.isInvisible()) return;
        var skin = player.getSkin();
        boolean slim = skin.model() == PlayerSkin.Model.SLIM;
        var model = MODELS.computeIfAbsent(skin.model(), ignored -> new PlayerModel<>(
                Minecraft.getInstance().getEntityModels().bakeLayer(slim ? ModelLayers.PLAYER_SLIM : ModelLayers.PLAYER), slim));
        var grip = UmbrellaGrip.view(frame);
        var rotation = grip.rotation(side);
        pose.pushPose();
        try {
            pose.mulPose(rotation.conjugate());
            arm(pose, buffers, light, player, model, skin, side, side * grip.x(), grip.y(), grip.depth());
            if (frame.style() == PufferfishUmbrellaStyle.TITAN && player.getOffhandItem().isEmpty()) {
                var support = rotation.conjugate().transform(0, 0.28F, 0, new org.joml.Vector3f());
                pose.translate(support.x, support.y, support.z);
                arm(pose, buffers, light, player, model, skin, -side,
                        side * grip.x() + support.x, grip.y() + support.y, grip.depth() - support.z);
            }
        } finally {
            pose.popPose();
        }
    }

    /// Aim the palm along the forearm and compensate for the slim half-pixel offset.
    private static void arm(PoseStack pose, MultiBufferSource buffers, int light, LocalPlayer player,
                            PlayerModel<LocalPlayer> model, PlayerSkin skin, float side, float x, float y, float depth) {
        float dx = x - side * 0.39F;
        float dy = y + 0.68F;
        float dz = depth - 0.06F;
        boolean right = side > 0;
        boolean slim = skin.model() == PlayerSkin.Model.SLIM;
        pose.pushPose();
        try {
            pose.mulPose(Axis.YP.rotation((float) Math.atan2(-dx, dz)));
            pose.mulPose(Axis.XP.rotation((float) -Math.atan2(Math.hypot(dx, dz), dy)));
            pose.mulPose(Axis.YP.rotationDegrees(side * 156));
            float length = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
            pose.scale(0.62F, length * 1.5F, 0.62F);
            pose.translate(side * (slim ? 5.5F : 6) / 16, -(slim ? 11.25F : 10.75F) / 16, 0);
            (right ? model.rightArm : model.leftArm).render(pose, buffers.getBuffer(RenderType.entitySolid(skin.texture())),
                    light, OverlayTexture.NO_OVERLAY);
            if (player.isModelPartShown(right ? PlayerModelPart.RIGHT_SLEEVE : PlayerModelPart.LEFT_SLEEVE)) {
                (right ? model.rightSleeve : model.leftSleeve).render(pose,
                        buffers.getBuffer(RenderType.entityTranslucent(skin.texture())), light, OverlayTexture.NO_OVERLAY);
            }
        } finally {
            pose.popPose();
        }
    }
}
