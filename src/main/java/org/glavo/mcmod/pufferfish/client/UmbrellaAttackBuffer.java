// Copyright (c) 2027 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish.client;

import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import org.glavo.mcmod.pufferfish.umbrella.PufferfishUmbrellaItem;
import org.glavo.mcmod.pufferfish.umbrella.PufferfishUmbrellaMove;
import org.glavo.mcmod.pufferfish.umbrella.PufferfishUmbrellaState;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;

/// One pending press during recovery. Repeated clicks never restart the recharge timer.
@NotNullByDefault
public final class UmbrellaAttackBuffer {
    /// A weapon change or a different canopy stance ends recovery.
    @NotNullByDefault
    private record Swing(LocalPlayer player, PufferfishUmbrellaItem item, int slot, boolean open,
                         int start, @Nullable Entity target) {
        /// Allow stack replacements during durability synchronization.
        boolean matches(LocalPlayer holder) {
            return player == holder && holder.getInventory().selected == slot && holder.getMainHandItem().is(item)
                    && open == PufferfishUmbrellaState.of(holder.getMainHandItem()).open()
                    && !holder.isUsingItem() && holder.isAlive() && !holder.isSpectator() && !holder.isHandsBusy();
        }

        /// A fast weapon can recharge while its previous victim still has vanilla hurt immunity.
        boolean ready(@Nullable Entity victim) {
            return PufferfishUmbrellaMove.charged(player)
                    && (!(target instanceof net.minecraft.world.entity.LivingEntity) || target != victim
                    || player.tickCount - start >= 10);
        }
    }

    /// A practice swing must never turn into an attack on a newly acquired target.
    @NotNullByDefault
    private record Press(int until, @Nullable Entity target) {}

    /// Last real click, independent of animation lifetime and server acknowledgments.
    private @Nullable Swing swing;
    /// Latest follow-up, if the player pressed again during recovery.
    private @Nullable Press press;

    /// Forget all pending input when gameplay is interrupted.
    public void reset() {
        swing = null;
        press = null;
    }

    /// Allow an immediate attack or retain a single early press without swinging.
    public boolean press(LocalPlayer player, PufferfishUmbrellaItem item, HitResult hit) {
        @Nullable Entity target = hit instanceof EntityHitResult entity ? entity.getEntity() : null;
        if (swing != null && swing.matches(player) && !swing.ready(target)) {
            if (player.tickCount > swing.start) {
                int lead = switch (item.style()) {
                    case RANGER -> 5;
                    case TITAN -> 6;
                    case PHANTOM -> 4;
                };
                press = new Press(player.tickCount + lead, target);
            }
            return false;
        }
        swing = new Swing(player, item, player.getInventory().selected, PufferfishUmbrellaState.of(player.getMainHandItem()).open(),
                player.tickCount, target);
        press = null;
        return true;
    }

    /// Release the click only while the original target, weapon and stance still match.
    public boolean poll(LocalPlayer player, @Nullable HitResult hit, boolean canAttack) {
        if (swing == null) return false;
        if (!swing.matches(player)) {
            reset();
            return false;
        }
        @Nullable Entity target = hit instanceof EntityHitResult entity ? entity.getEntity() : null;
        if (hit == null || hit.getType() == HitResult.Type.BLOCK
                || press != null && (player.tickCount > press.until || press.target != target)) press = null;
        if (!swing.ready(target) || !canAttack && press != null) return false;
        boolean fire = press != null;
        reset();
        return fire;
    }
}
