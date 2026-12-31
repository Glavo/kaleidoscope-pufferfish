// Copyright (c) 2026 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish.client;

import net.minecraft.client.Minecraft;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import org.glavo.mcmod.pufferfish.BalloonInputPayload;
import org.glavo.mcmod.pufferfish.entity.PufferfishBalloon;
import org.jetbrains.annotations.NotNullByDefault;

/// Samples five-key Happy Ghast-style flight controls (WASD movement/strafe, Space vertical ascend) while piloting a balloon.
@NotNullByDefault
public final class PufferfishBalloonInput {
    /// Last sent control bitmask to skip redundant packets.
    private static int lastSentFlags = -1;
    /// Periodic resend counter ensuring held keys remain fresh on the server.
    private static int resendTicks;

    /// Prevents instantiation of the input handler.
    private PufferfishBalloonInput() {}

    /// Reads movement and vertical ascend keys each client tick and synchronizes changes to the server.
    public static void tick(ClientTickEvent.Post event) {
        var minecraft = Minecraft.getInstance();
        var player = minecraft.player;
        if (player == null || !(player.getVehicle() instanceof PufferfishBalloon balloon)
                || balloon.getControllingPassenger() != player) {
            lastSentFlags = -1;
            resendTicks = 0;
            return;
        }
        var options = minecraft.options;
        boolean forward = options.keyUp.isDown();
        boolean back = options.keyDown.isDown();
        boolean left = options.keyLeft.isDown();
        boolean right = options.keyRight.isDown();
        boolean ascend = options.keyJump.isDown();

        balloon.setInput(forward, back, left, right, ascend);

        int flags = (forward ? 1 : 0) | (back ? 2 : 0) | (left ? 4 : 0) | (right ? 8 : 0) | (ascend ? 16 : 0);
        if (flags != lastSentFlags || ++resendTicks >= 4) {
            PacketDistributor.sendToServer(new BalloonInputPayload(forward, back, left, right, ascend));
            lastSentFlags = flags;
            resendTicks = 0;
        }
    }
}
