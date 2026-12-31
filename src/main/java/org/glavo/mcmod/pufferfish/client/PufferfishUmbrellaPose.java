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

    /// Consecutive animation samples use game ticks so pausing also freezes the canopy.
    @NotNullByDefault
    private record Motion(float time, float progress) {}

    /// Animation helpers only.
    private PufferfishUmbrellaPose() {}

    /// Clears transient poses on resource reload.
    static void reset() {
        HANDS.clear();
        OPEN.clear();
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

    /// Inventory and ground displays use only the persistent lock.
    static float progress(ItemStack stack, boolean held) {
        float saved = PufferfishUmbrellaState.of(stack).lockedOpen() ? 1 : 0;
        return held ? OPEN.getOrDefault(stack, saved) : saved;
    }

    /// Raises the corresponding arm without changing the other hand's animation.
    public static void poseArm(HumanoidModel<?> model, Player player, float partial) {
        for (var hand : InteractionHand.values()) {
            var stack = player.getItemInHand(hand);
            if (!(stack.getItem() instanceof PufferfishUmbrellaItem)) continue;
            var side = hand == InteractionHand.MAIN_HAND ? player.getMainArm() : player.getMainArm().getOpposite();
            var arm = side == HumanoidArm.RIGHT ? model.rightArm : model.leftArm;
            float open = sample(player, side, stack, partial);
            arm.xRot = Mth.lerp(open, arm.xRot * 0.45F - 0.48F, -1.45F);
            arm.yRot = (side == HumanoidArm.RIGHT ? -1 : 1) * (0.10F + 0.12F * open);
            arm.zRot *= 1 - open;
        }
    }
}
