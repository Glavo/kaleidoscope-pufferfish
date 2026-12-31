// Copyright (c) 2027 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish.client;

import net.neoforged.neoforge.client.event.MovementInputUpdateEvent;
import net.neoforged.neoforge.common.NeoForge;
import org.glavo.mcmod.pufferfish.umbrella.PufferfishUmbrellaItem;
import org.glavo.mcmod.pufferfish.umbrella.PufferfishUmbrellaStyle;
import org.jetbrains.annotations.NotNullByDefault;

/// Client controls for the two umbrella stances.
@NotNullByDefault
public final class PufferfishUmbrellaClientEvents {
    /// Static event handlers only.
    private PufferfishUmbrellaClientEvents() {}

    /// Installs the client-side prediction hooks.
    public static void register() {
        NeoForge.EVENT_BUS.addListener(PufferfishUmbrellaClientEvents::movement);
    }

    /// Vanilla applies its 0.2 use multiplier immediately after the input event.
    private static void movement(MovementInputUpdateEvent event) {
        var player = event.getEntity();
        var stack = player.getUseItem();
        if (player.isPassenger() || !(stack.getItem() instanceof PufferfishUmbrellaItem item)
                || !PufferfishUmbrellaItem.isSpinning(player, stack)) return;
        float factor = (item.style() == PufferfishUmbrellaStyle.TITAN ? 0.35F : 0.65F) / 0.2F;
        event.getInput().forwardImpulse *= factor;
        event.getInput().leftImpulse *= factor;
    }
}
