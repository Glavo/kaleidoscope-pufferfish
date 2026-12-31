// Copyright (c) 2027 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish.umbrella;

import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Player;
import org.jetbrains.annotations.NotNullByDefault;

/// Server-owned combat rhythm shared by both hands for the lifetime of one player.
@NotNullByDefault
final class UmbrellaChain {
    /// Values never retain the player.
    private static final Map<Player, UmbrellaChain> ACTIVE = new WeakHashMap<>();
    /// Exclusive end of the counterattack window.
    private long windUntil;
    /// Earliest tick a timed release may generate momentum without a parry.
    private long nextCharge;

    /// Starts without momentum or a cooldown.
    private UmbrellaChain() {}

    /// Queries momentum without allocating state for idle players.
    static boolean hasWind(Player player) {
        @org.jetbrains.annotations.Nullable var chain = ACTIVE.get(player);
        return chain != null && chain.ready(player);
    }

    /// Retrieves the current player's combat state.
    static UmbrellaChain of(Player player) {
        return ACTIVE.computeIfAbsent(player, ignored -> new UmbrellaChain());
    }

    /// Forgets combat progress on logout.
    static void forget(Player player) {
        ACTIVE.remove(player);
    }

    /// Clears combat windows when a server stops.
    static void clear() {
        ACTIVE.clear();
    }

    /// A successful parry always refreshes momentum. Timed releases have their own cooldown.
    void wind(Player player, boolean timed) {
        if (!(player.level() instanceof ServerLevel level)) return;
        long now = level.getGameTime();
        if (timed && now < nextCharge) return;
        if (timed) nextCharge = now + 40;
        if (windUntil <= now) {
            level.playSound(null, player.blockPosition(), SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 0.65F, 1.35F);
        }
        windUntil = now + 50;
    }

    /// Returns whether a charged folded strike can spend momentum.
    boolean ready(Player player) {
        return player.level().getGameTime() < windUntil;
    }
}
