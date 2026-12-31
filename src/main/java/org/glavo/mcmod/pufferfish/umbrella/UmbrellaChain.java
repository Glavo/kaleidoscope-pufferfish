// Copyright (c) 2027 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish.umbrella;

import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;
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

    /// Main-hand stack that advanced the current sequence.
    private ItemStack weapon = ItemStack.EMPTY;
    /// Next charged attack, reset after a finisher or interval.
    private PufferfishUmbrellaMove next = PufferfishUmbrellaMove.COMBO_1;
    /// Last tick on which the sequence can be continued.
    private long expires;
    /// Last accepted direction sample, consumed only by an actual hit.
    private byte directions;
    /// Ticks older than two are discarded rather than applied to a later swing.
    private long sampledAt;
    /// At most one empty animation may be requested per server tick.
    private long lastMiss = Long.MIN_VALUE;
    /// Vaults since last touching solid ground.
    int vaults;
    /// Earliest time a directional finisher step is available.
    long nextStep;
    /// Earliest time a sprint thrust is available.
    long nextLunge;

    /// Resets the sequence without losing wind, vault limits or movement cooldowns.
    void reset() {
        weapon = ItemStack.EMPTY;
        next = PufferfishUmbrellaMove.COMBO_1;
        directions = 0;
    }

    /// Forget an expired sequence even when no further attacks arrive.
    static void tick(Player player) {
        @Nullable var chain = ACTIVE.get(player);
        if (chain == null) return;
        if (player.onGround()) chain.vaults = 0;
        if (!chain.weapon.isEmpty() && (player.level().getGameTime() > chain.expires
                || chain.weapon != player.getMainHandItem()
                || PufferfishUmbrellaState.of(chain.weapon).open())) chain.reset();
    }

    /// Only the miss flag affects combat here. The high bits are echoed to the initiating client.
    void swing(Player player, PufferfishUmbrellaItem item, byte bits) {
        long now = player.level().getGameTime();
        if ((bits & UmbrellaSwingPayload.AIR) == 0) {
            directions = bits;
            sampledAt = now;
            return;
        }
        if (lastMiss == now) return;
        lastMiss = now;
        directions = 0;
        var attack = select(player, item, true);
        advance(player, item, attack, bits);
        // Vanilla resets recharge locally on a miss but sends no melee packet for it.
        player.resetAttackStrengthTicker();
    }

    /// Consumes only the sample preceding this attack.
    byte takeDirections(Player player) {
        byte bits = directions;
        directions = 0;
        return player.level().getGameTime() - sampledAt <= 2 ? bits : 0;
    }

    /// Selection is pure so incoming and post-damage events see the same attack.
    PufferfishUmbrellaMove select(Player player, PufferfishUmbrellaItem item, boolean miss) {
        var step = weapon == player.getMainHandItem() && player.level().getGameTime() <= expires
                ? next : PufferfishUmbrellaMove.COMBO_1;
        return PufferfishUmbrellaMove.select(player, item, miss, ready(player), vaults, step);
    }

    /// Commits exactly one accepted swing. Air practice never consumes a prepared counter.
    void advance(Player player, PufferfishUmbrellaItem item, PufferfishUmbrellaMove attack, byte bits) {
        switch (attack) {
            case LIGHT_POKE -> {}
            case COMBO_1, COMBO_2 -> {
                weapon = player.getMainHandItem();
                next = attack.nextCut();
                expires = player.level().getGameTime() + item.style().comboWindow(player);
            }
            case RIPOSTE -> {
                windUntil = 0;
                reset();
            }
            default -> reset();
        }
        UmbrellaActionPayload.send(player, item.style(), attack, bits, attack == PufferfishUmbrellaMove.RIPOSTE);
    }

    /// Starts without momentum or a cooldown.
    private UmbrellaChain() {}

    /// Queries momentum without allocating state for idle players.
    static boolean hasWind(Player player) {
        @Nullable var chain = ACTIVE.get(player);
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
            var stack = PufferfishUmbrellaBehavior.shelter(player);
            if (stack.getItem() instanceof PufferfishUmbrellaItem item) {
                UmbrellaActionPayload.send(player, item.style(), PufferfishUmbrellaMove.WIND_READY, (byte) 0, true);
            }
            player.displayClientMessage(net.minecraft.network.chat.Component.translatable(
                    "message.pufferfish_please.umbrella.wind"), true);
            level.playSound(null, player.blockPosition(), SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 0.65F, 1.35F);
        }
        windUntil = now + 50;
    }

    /// Returns whether a charged folded strike can spend momentum.
    boolean ready(Player player) {
        return player.level().getGameTime() < windUntil;
    }
}
