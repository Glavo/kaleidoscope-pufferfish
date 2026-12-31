// Copyright (c) 2026 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish.client;

import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.glavo.mcmod.pufferfish.umbrella.PufferfishUmbrellaItem;
import org.glavo.mcmod.pufferfish.umbrella.PufferfishUmbrellaState;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;

/// Per-hand pose shared between player models and both item rendering contexts.
@NotNullByDefault
public final class PufferfishUmbrellaPose {
    /// Tracks both arms without retaining disconnected players.
    private static final Map<Player, Map<HumanoidArm, Motion>> HANDS = new WeakHashMap<>();
    /// Resolves the holder's pose from the actual stack passed to the renderer.
    private static final Map<ItemStack, Float> OPEN = new WeakHashMap<>();

    /// Third-person extension for the hand that is actually swinging.
    private static final Map<ItemStack, Float> STRIKES = new WeakHashMap<>();

    /// Consecutive animation samples use game ticks so pausing also freezes the canopy.
    @NotNullByDefault
    private record Motion(float time, float progress) {}

    /// Animation helpers only.
    private PufferfishUmbrellaPose() {}

    /// Clears transient poses on resource reload.
    static void reset() {
        HANDS.clear();
        OPEN.clear();
        STRIKES.clear();
    }

    /// Blends the canopy over four ticks, even when synchronization replaces the stack.
    static float sample(Player player, HumanoidArm arm, ItemStack stack, float partial) {
        float now = player.tickCount + partial;
        var hands = HANDS.computeIfAbsent(player, ignored -> new java.util.EnumMap<>(HumanoidArm.class));
        @Nullable var prior = hands.get(arm);
        float target = PufferfishUmbrellaItem.isEffectivelyOpen(player, stack) ? 1 : 0;
        float progress = prior == null || now < prior.time ? target
                : Mth.approach(prior.progress, target, (now - prior.time) * 0.25F);
        hands.put(arm, new Motion(now, progress));
        float smooth = progress * progress * (3 - 2 * progress);
        OPEN.put(stack, smooth);
        return smooth;
    }

    /// A short windup, quick extension and longer recovery in vanilla swing time.
    static float thrust(float swing) {
        if (swing <= 0 || swing >= 1) return 0;
        if (swing < 0.16F) return -0.14F * swing / 0.16F;
        float t = swing < 0.43F ? (swing - 0.16F) / 0.27F : (1 - swing) / 0.57F;
        float smooth = t * t * (3 - 2 * t);
        return swing < 0.43F ? Mth.lerp(smooth, -0.14F, 1) : smooth;
    }

    /// Inventory and ground displays use only the saved canopy position.
    static float progress(ItemStack stack, boolean held) {
        float saved = PufferfishUmbrellaState.of(stack).open() ? 1 : 0;
        return held ? OPEN.getOrDefault(stack, saved) : saved;
    }

    /// Unheld models and idle hands have no forward motion.
    static float strike(ItemStack stack) {
        return STRIKES.getOrDefault(stack, 0F);
    }

    /// Raises the corresponding arm without changing the other hand's animation.
    public static void poseArm(HumanoidModel<?> model, Player player, float partial) {
        for (var hand : InteractionHand.values()) {
            var stack = player.getItemInHand(hand);
            if (!(stack.getItem() instanceof PufferfishUmbrellaItem)) continue;
            var side = hand == InteractionHand.MAIN_HAND ? player.getMainArm() : player.getMainArm().getOpposite();
            var arm = side == HumanoidArm.RIGHT ? model.rightArm : model.leftArm;
            float open = sample(player, side, stack, partial);
            float swing = player.swingingArm == hand ? player.getAttackAnim(partial) : 0;
            float reach = thrust(swing) * (1 - open);
            STRIKES.put(stack, reach);
            float aim = Mth.clamp(model.head.xRot, -1.25F, 1.25F);
            float rest = -0.94F + 0.1F * Mth.cos(player.walkAnimation.position(partial)) * player.walkAnimation.speed(partial);
            arm.xRot = Mth.lerp(open, Mth.lerp(reach, rest, aim - Mth.HALF_PI), -1.45F - 0.42F * thrust(swing));
            arm.yRot = (side == HumanoidArm.RIGHT ? -1 : 1) * (0.10F + 0.12F * open + reach * 0.16F);
            arm.zRot = 0;
            arm.z -= 2.5F * reach;
        }
    }
}
