// Copyright (c) 2027 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish.umbrella;

import io.netty.buffer.ByteBuf;
import java.util.function.Consumer;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.world.entity.player.Player;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import org.glavo.mcmod.pufferfish.PufferfishPlease;
import org.jetbrains.annotations.NotNullByDefault;

/// A single authoritative motion cue for the wielder and nearby observers.
@NotNullByDefault
public record UmbrellaActionPayload(int entityId, PufferfishUmbrellaStyle style, PufferfishUmbrellaMove move,
                                    byte dirBits, boolean empowered) implements CustomPacketPayload {
    /// Clientbound channel.
    public static final Type<UmbrellaActionPayload> TYPE = new Type<>(PufferfishPlease.id("umbrella_action"));
    /// Compact animation fields. No particle positions are sent over the network.
    public static final StreamCodec<ByteBuf, UmbrellaActionPayload> CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, UmbrellaActionPayload::entityId,
            ByteBufCodecs.VAR_INT.map(i -> PufferfishUmbrellaStyle.values()[i], PufferfishUmbrellaStyle::ordinal), UmbrellaActionPayload::style,
            ByteBufCodecs.VAR_INT.map(i -> PufferfishUmbrellaMove.values()[i], PufferfishUmbrellaMove::ordinal), UmbrellaActionPayload::move,
            ByteBufCodecs.BYTE, UmbrellaActionPayload::dirBits,
            ByteBufCodecs.BOOL, UmbrellaActionPayload::empowered, UmbrellaActionPayload::new);
    /// Installed only on the physical client.
    private static Consumer<UmbrellaActionPayload> receiver = ignored -> {};

    /// Returns the clientbound channel.
    @Override
    public Type<UmbrellaActionPayload> type() {
        return TYPE;
    }

    /// Installs the client action player without loading rendering classes on a server.
    public static void setReceiver(Consumer<UmbrellaActionPayload> handler) {
        receiver = handler;
    }

    /// Registers the clientbound cue on the main thread.
    static void register(RegisterPayloadHandlersEvent event) {
        event.registrar("1").playToClient(TYPE, CODEC, (payload, context) -> receiver.accept(payload));
    }

    /// Broadcasts only accepted actions to the wielder and tracking players.
    static void send(Player player, PufferfishUmbrellaStyle style, PufferfishUmbrellaMove move, byte bits, boolean empowered) {
        PacketDistributor.sendToPlayersTrackingEntityAndSelf(player,
                new UmbrellaActionPayload(player.getId(), style, move, bits, empowered));
    }
}
