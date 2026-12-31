// Copyright (c) 2027 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish.umbrella;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import org.glavo.mcmod.pufferfish.PufferfishPlease;
import org.jetbrains.annotations.NotNullByDefault;

/// One input sample per swing. Hits, charge and actual movement are resolved on the server.
@NotNullByDefault
public record UmbrellaSwingPayload(byte dirBits) implements CustomPacketPayload {
    /// Forward input.
    public static final int FORWARD = 1;
    /// Backward input.
    public static final int BACK = 2;
    /// Left strafe input.
    public static final int LEFT = 4;
    /// Right strafe input.
    public static final int RIGHT = 8;
    /// A miss has no accompanying vanilla attack packet.
    public static final int AIR = 16;
    /// Three bits identify the predicted animation. Zero is reserved for actions without a client swing.
    public static final int SEQUENCE = 0xE0;
    /// Serverbound channel.
    public static final Type<UmbrellaSwingPayload> TYPE = new Type<>(PufferfishPlease.id("umbrella_swing"));
    /// One byte, with no target or damage supplied by the client.
    public static final StreamCodec<ByteBuf, UmbrellaSwingPayload> CODEC =
            ByteBufCodecs.BYTE.map(UmbrellaSwingPayload::new, UmbrellaSwingPayload::dirBits);

    /// Returns the serverbound channel.
    @Override
    public Type<UmbrellaSwingPayload> type() {
        return TYPE;
    }

    /// Registers main-thread processing in packet order before vanilla attacks.
    static void register(RegisterPayloadHandlersEvent event) {
        event.registrar("1").playToServer(TYPE, CODEC,
                (payload, context) -> PufferfishUmbrellaCombat.swing(context.player(), payload.dirBits()));
    }
}
