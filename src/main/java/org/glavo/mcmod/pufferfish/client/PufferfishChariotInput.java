// Copyright (c) 2026 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish.client;

import net.minecraft.client.Minecraft;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import org.glavo.mcmod.pufferfish.ChariotInputPayload;
import org.glavo.mcmod.pufferfish.entity.PufferfishChariot;
import org.jetbrains.annotations.NotNullByDefault;

/// Samples driving keys while the local player controls a pufferfish chariot and relays input packets.
@NotNullByDefault
public final class PufferfishChariotInput {
    /// Tracks whether the jump key was held on the previous tick for edge-triggered boost requests.
    private static boolean previousJump;
    /// Tracks the last sent input bitmask to avoid redundant packets every tick.
    private static int lastSentFlags = -1;
    /// Counter enforcing periodic refresh packets while driving keys remain held.
    private static int resendTicks;

    /// Prevents construction of the input handler.
    private PufferfishChariotInput() {}

    /// Reads driving controls each client tick and synchronizes changes to the server.
    public static void tick(ClientTickEvent.Post event) {
        var minecraft = Minecraft.getInstance();
        var player = minecraft.player;
        if (player == null || !(player.getVehicle() instanceof PufferfishChariot chariot)
                || chariot.getControllingPassenger() != player) {
            previousJump = false;
            lastSentFlags = -1;
            resendTicks = 0;
            return;
        }
        var options = minecraft.options;
        boolean forward = options.keyUp.isDown();
        boolean back = options.keyDown.isDown();
        boolean left = options.keyLeft.isDown();
        boolean right = options.keyRight.isDown();
        boolean jump = options.keyJump.isDown();
        // Apply thrust before the server can synchronize the new cooldown.
        boolean boostEdge = jump && !previousJump && chariot.triggerBoost();
        previousJump = jump;

        chariot.setInput(forward, back, left, right);

        int flags = (forward ? 1 : 0) | (back ? 2 : 0) | (left ? 4 : 0) | (right ? 8 : 0) | (boostEdge ? 16 : 0);
        if (flags != lastSentFlags || boostEdge || ++resendTicks >= 4) {
            PacketDistributor.sendToServer(new ChariotInputPayload(forward, back, left, right, boostEdge));
            lastSentFlags = flags & ~16;
            resendTicks = 0;
        }
    }
}
