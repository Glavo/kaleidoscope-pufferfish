// Copyright (c) 2027 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish.client;

import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import org.glavo.mcmod.pufferfish.umbrella.PufferfishUmbrellaItem;
import org.glavo.mcmod.pufferfish.umbrella.PufferfishUmbrellaMove;
import org.glavo.mcmod.pufferfish.umbrella.PufferfishUmbrellaState;
import org.glavo.mcmod.pufferfish.umbrella.UmbrellaActionPayload;
import org.glavo.mcmod.pufferfish.umbrella.UmbrellaSwingPayload;
import org.jetbrains.annotations.NotNullByDefault;

import static org.glavo.mcmod.pufferfish.umbrella.PufferfishUmbrellaMove.*;

/// Visual hints for the local wielder. Only server confirmations advance the next predicted stroke.
@NotNullByDefault
final class UmbrellaPrediction {
    /// Last accepted weapon, independent of inventory synchronization copies.
    private Item weapon = Items.AIR;
    /// Hotbar slot of the last confirmed combo stroke.
    private int slot;
    /// Last tick on which the previous cut can be followed up.
    private int expires;
    /// Finite hint for an available counter.
    private int windUntil;
    /// Aerial hits confirmed since landing.
    private int vaults;
    /// Next expected folded attack.
    private PufferfishUmbrellaMove next = COMBO_1;
    /// Nonzero rolling identifier for the most recent click.
    private int sequence;
    /// Start of that click, even if its animation has already ended.
    private int start;

    /// A new wielder begins with no motion history.
    UmbrellaPrediction() {}

    /// A weapon change invalidates the combo even if the same weapon is selected again.
    void tick(Player player) {
        if (player.onGround()) vaults = 0;
        var stack = player.getMainHandItem();
        if (player.tickCount >= expires || !stack.is(weapon) || player.getInventory().selected != slot
                || PufferfishUmbrellaState.of(stack).open()) next = COMBO_1;
    }

    /// Begins moving on the click, before vanilla resets the attack strength.
    UmbrellaActionPayload begin(Player player, PufferfishUmbrellaItem item, int input) {
        tick(player);
        start = player.tickCount;
        sequence = sequence % 7 + 1;
        boolean miss = (input & UmbrellaSwingPayload.AIR) != 0;
        var move = PufferfishUmbrellaMove.select(player, item, miss, start < windUntil, vaults, next);
        return new UmbrellaActionPayload(player.getId(), item.style(), move, (byte) (input | sequence << 5), move == RIPOSTE);
    }

    /// Updates future choices but never starts an old stroke over a newer one.
    int confirm(Player player, UmbrellaActionPayload cue) {
        if (cue.move() == WIND_READY) {
            windUntil = player.tickCount + 50;
            return player.tickCount;
        }
        if (cue.move() == RIPOSTE) windUntil = 0;
        if (cue.move() == AIR_VAULT && !player.onGround()) vaults++;
        int id = (cue.dirBits() & UmbrellaSwingPayload.SEQUENCE) >>> 5;
        if (id != 0 && id != sequence) return -1;
        int tick = id == 0 ? player.tickCount : start;
        if (cue.move() != LIGHT_POKE) {
            weapon = player.getMainHandItem().getItem();
            slot = player.getInventory().selected;
            next = cue.move().nextCut();
            expires = tick + cue.style().comboWindow(player);
        }
        return tick;
    }
}
