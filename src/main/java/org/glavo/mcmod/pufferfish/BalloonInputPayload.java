// Copyright (c) 2026 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import org.glavo.mcmod.pufferfish.entity.PufferfishBalloon;
import org.jetbrains.annotations.NotNullByDefault;

/// Carries six-key balloon flight controls from the piloting client to the server.
@NotNullByDefault
public record BalloonInputPayload(boolean forward, boolean back, boolean left, boolean right,
                                  boolean ascend, boolean descend) implements CustomPacketPayload {
    /// Network payload identifier for balloon flight control packets.
    public static final Type<BalloonInputPayload> TYPE = new Type<>(PufferfishPlease.id("balloon_input"));
    /// Bit mask for forward input.
    private static final int BIT_FORWARD = 1;
    /// Bit mask for reverse/brake input.
    private static final int BIT_BACK = 1 << 1;
    /// Bit mask for left yaw steering input.
    private static final int BIT_LEFT = 1 << 2;
    /// Bit mask for right yaw steering input.
    private static final int BIT_RIGHT = 1 << 3;
    /// Bit mask for ascend (Space) input.
    private static final int BIT_ASCEND = 1 << 4;
    /// Bit mask for descend (Sprint/Ctrl) input.
    private static final int BIT_DESCEND = 1 << 5;

    /// Binary stream codec packing all six flight flags into one byte.
    public static final StreamCodec<ByteBuf, BalloonInputPayload> CODEC = ByteBufCodecs.BYTE.map(
            flags -> new BalloonInputPayload(
                    (flags & BIT_FORWARD) != 0,
                    (flags & BIT_BACK) != 0,
                    (flags & BIT_LEFT) != 0,
                    (flags & BIT_RIGHT) != 0,
                    (flags & BIT_ASCEND) != 0,
                    (flags & BIT_DESCEND) != 0),
            payload -> {
                int flags = 0;
                if (payload.forward) flags |= BIT_FORWARD;
                if (payload.back) flags |= BIT_BACK;
                if (payload.left) flags |= BIT_LEFT;
                if (payload.right) flags |= BIT_RIGHT;
                if (payload.ascend) flags |= BIT_ASCEND;
                if (payload.descend) flags |= BIT_DESCEND;
                return (byte) flags;
            });

    @Override
    public Type<BalloonInputPayload> type() {
        return TYPE;
    }

    /// Registers the serverbound handler, validating that the sender pilots the balloon.
    public static void register(RegisterPayloadHandlersEvent event) {
        event.registrar("1").playToServer(TYPE, CODEC, (payload, context) -> {
            var player = context.player();
            if (player.getVehicle() instanceof PufferfishBalloon balloon && balloon.getControllingPassenger() == player) {
                balloon.applyClientInput(payload.forward, payload.back, payload.left, payload.right,
                        payload.ascend, payload.descend);
            }
        });
    }
}
