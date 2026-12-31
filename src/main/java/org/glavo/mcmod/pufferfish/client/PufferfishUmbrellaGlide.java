// Copyright (c) 2027 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.player.RemotePlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import org.glavo.mcmod.pufferfish.umbrella.PufferfishUmbrellaBehavior;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;

/// Suspends the player from the raised hand while a canopy slows their descent.
@NotNullByDefault
public final class PufferfishUmbrellaGlide {
    /// Per-player interpolation state; no player physics or walk distances are changed.
    private static final Map<Player, PufferfishUmbrellaGlide> GLIDES = new WeakHashMap<>();
    /// Previous tick's blend with the ordinary standing pose.
    private float lastWeight;
    /// Current blend with the ordinary standing pose.
    private float weight;
    /// Horizontal travel before the latest movement update.
    private Vec3 lastTravel = Vec3.ZERO;
    /// Smoothed travel in world coordinates, independent of the player's gaze.
    private Vec3 travel = Vec3.ZERO;

    /// A new descent starts from the ordinary pose.
    private PufferfishUmbrellaGlide() {}

    /// Drops interpolation history on disconnect.
    static void reset() {
        GLIDES.clear();
    }

    /// Remote velocity packets may be sparse, so use actual interpolated displacement for observers.
    static void tick(PlayerTickEvent.Post event) {
        var player = event.getEntity();
        if (!player.level().isClientSide()) return;
        if (!player.isAlive() || player.isSpectator() || player.isPassenger() || player.isFallFlying()
                || player.getAbilities().flying || player.isInWater() || player.isInLava() || player.isSleeping()) {
            GLIDES.remove(player);
            return;
        }
        var movement = player instanceof RemotePlayer
                ? player.position().subtract(player.xo, player.yo, player.zo) : player.getDeltaMovement();
        boolean falling = !player.onGround() && movement.y < -0.001 && PufferfishUmbrellaBehavior.canGlide(player);
        @Nullable var glide = falling ? GLIDES.computeIfAbsent(player, ignored -> new PufferfishUmbrellaGlide()) : GLIDES.get(player);
        if (glide == null) return;
        glide.lastWeight = glide.weight;
        glide.weight = Mth.approach(glide.weight, falling ? 1 : 0, 0.25F);
        glide.lastTravel = glide.travel;
        var horizontal = new Vec3(movement.x, 0, movement.z);
        if (horizontal.lengthSqr() > 0.16) horizontal = horizontal.normalize().scale(0.4);
        glide.travel = glide.travel.lerp(horizontal, 0.4);
        if (glide.lastWeight == 0 && glide.weight == 0) GLIDES.remove(player);
    }

    /// A four-tick transition softens takeoff and restores the normal gait on landing.
    private float blend(float partial) {
        return UmbrellaMotionSample.ease(Mth.lerp(partial, lastWeight, weight), 0, 1);
    }

    /// Pivots the whole player and equipment at shoulder height after vanilla applies body yaw.
    public static void lean(Player player, PoseStack pose, float bodyYaw, float partial) {
        @Nullable var glide = GLIDES.get(player);
        if (glide == null) return;
        var local = glide.lastTravel.lerp(glide.travel, partial).yRot(bodyYaw * Mth.DEG_TO_RAD);
        float weight = glide.blend(partial);
        pose.translate(0, 1.55, 0);
        pose.mulPose(Axis.ZP.rotation((float) local.x * weight));
        pose.mulPose(Axis.XP.rotation((float) -local.z * weight));
        pose.translate(0, -1.55, 0);
    }

    /// Relax both legs and the unused arm without overwriting a held item or an attack.
    static float suspend(HumanoidModel<?> model, Player player, float partial) {
        @Nullable var glide = GLIDES.get(player);
        if (glide == null) return 0;
        float weight = glide.blend(partial);
        float drift = 0.045F * Mth.sin((player.tickCount + partial) * 0.14F);
        model.leftLeg.xRot = Mth.lerp(weight, model.leftLeg.xRot, 0.04F + drift);
        model.rightLeg.xRot = Mth.lerp(weight, model.rightLeg.xRot, 0.22F - drift);
        model.leftLeg.zRot = Mth.lerp(weight, model.leftLeg.zRot, -0.08F);
        model.rightLeg.zRot = Mth.lerp(weight, model.rightLeg.zRot, 0.08F);
        for (var hand : InteractionHand.values()) {
            if (!player.getItemInHand(hand).isEmpty() || player.swinging && player.swingingArm == hand) continue;
            boolean right = (player.getMainArm() == HumanoidArm.RIGHT) == (hand == InteractionHand.MAIN_HAND);
            var arm = right ? model.rightArm : model.leftArm;
            arm.xRot = Mth.lerp(weight, arm.xRot, 0.2F + drift);
            arm.zRot = Mth.lerp(weight, arm.zRot, (right ? 1 : -1) * (0.32F + drift));
        }
        return weight;
    }
}
