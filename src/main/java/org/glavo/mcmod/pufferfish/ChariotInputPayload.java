// Copyright (c) 2026 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import org.glavo.mcmod.pufferfish.entity.PufferfishChariot;
import org.jetbrains.annotations.NotNullByDefault;

/// Carries driving controls and puff-jet boost requests from the controlling client to the server.
@NotNullByDefault
public record ChariotInputPayload(boolean forward, boolean back, boolean left, boolean right, boolean boost)
        implements CustomPacketPayload {
    /// Network payload identifier for chariot control packets.
    public static final Type<ChariotInputPayload> TYPE = new Type<>(PufferfishPlease.id("chariot_input"));
    /// Bit mask for forward input.
    private static final int BIT_FORWARD = 1;
    /// Bit mask for reverse/brake input.
    private static final int BIT_BACK = 1 << 1;
    /// Bit mask for left steering input.
    private static final int BIT_LEFT = 1 << 2;
    /// Bit mask for right steering input.
    private static final int BIT_RIGHT = 1 << 3;
    /// Bit mask for puff-jet boost trigger.
    private static final int BIT_BOOST = 1 << 4;

    /// Binary stream codec packing all five control flags into one byte.
    public static final StreamCodec<ByteBuf, ChariotInputPayload> CODEC = ByteBufCodecs.BYTE.map(
            flags -> new ChariotInputPayload(
                    (flags & BIT_FORWARD) != 0,
                    (flags & BIT_BACK) != 0,
                    (flags & BIT_LEFT) != 0,
                    (flags & BIT_RIGHT) != 0,
                    (flags & BIT_BOOST) != 0),
            payload -> {
                int flags = 0;
                if (payload.forward) flags |= BIT_FORWARD;
                if (payload.back) flags |= BIT_BACK;
                if (payload.left) flags |= BIT_LEFT;
                if (payload.right) flags |= BIT_RIGHT;
                if (payload.boost) flags |= BIT_BOOST;
                return (byte) flags;
            });

    @Override
    public Type<ChariotInputPayload> type() {
        return TYPE;
    }

    /// Registers the serverbound handler, validating that the sender actually drives the chariot.
    public static void register(RegisterPayloadHandlersEvent event) {
        event.registrar("1").playToServer(TYPE, CODEC, (payload, context) -> {
            var player = context.player();
            if (player.getVehicle() instanceof PufferfishChariot chariot && chariot.getControllingPassenger() == player) {
                chariot.applyClientInput(payload.forward, payload.back, payload.left, payload.right, payload.boost);
            }
        });
    }
}
