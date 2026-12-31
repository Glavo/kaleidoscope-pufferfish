// Copyright (c) 2026 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish.duel;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.animal.Pufferfish;
import net.minecraft.world.item.ItemStack;
import org.glavo.mcmod.pufferfish.PufferfishCultivation;
import org.glavo.mcmod.pufferfish.PufferfishData;
import org.glavo.mcmod.pufferfish.PufferfishDurability;
import org.glavo.mcmod.pufferfish.PufferfishEffects;
import org.glavo.mcmod.pufferfish.PufferfishLevel;
import org.glavo.mcmod.pufferfish.PufferfishPlease;
import org.glavo.mcmod.pufferfish.entity.MaterialPufferfish;
import org.glavo.mcmod.pufferfish.genetics.PufferfishGeneEffects;
import org.glavo.mcmod.pufferfish.genetics.PufferfishGenes;
import org.glavo.mcmod.pufferfish.weather.PufferfishWeather;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;

/// Post-duel XP rewards, debuff cleanup, membership reset, and stun health restoration helpers.
@NotNullByDefault
final class DuelSettlement {
    /// Static duel settlement helpers only.
    private DuelSettlement() {}

    /// Restores saved pre-match health from entity duel state once a defeated fish finishes dizziness.
    static void completeStunRestore(Pufferfish fish, float restoreHealth) {
        if (restoreHealth > 0.0F && fish.isAlive()) {
            fish.setHealth(Math.max(1.0F, Math.min(fish.getMaxHealth(), restoreHealth)));
        }
    }

    /// Removes harmful lingering status effects so non-lethal losers cannot die to poison ticks after stopping.
    static void clearCombatDebuffs(@Nullable Pufferfish fish) {
        if (fish == null) return;
        fish.removeEffect(MobEffects.POISON);
        fish.removeEffect(PufferfishEffects.LETHAL_TOXIN);
        fish.removeEffect(MobEffects.WITHER);
        fish.removeEffect(MobEffects.DARKNESS);
        fish.setTarget(null);
    }

    /// Clears transient duel membership while preserving the anti-farming reward cooldown timestamp.
    static void clearMembership(@Nullable Pufferfish fish) {
        if (fish == null) return;
        var prev = PufferfishDuels.state(fish);
        PufferfishDuels.setState(fish, new PufferfishDuelState(null, 0, null, 0, false, 0, 0, prev.nextRewardGameTime(), 0.0F));
    }

    /// Awards cooldown-gated cultivation XP scaled by opponent strength, plump genes and active weather.
    static void awardDuelXp(ServerLevel level, Pufferfish recipient, Pufferfish opponent, boolean won, long now) {
        var state = PufferfishDuels.state(recipient);
        if (now < state.nextRewardGameTime()) return;
        var stack = PufferfishData.copy(recipient);
        var oppStack = PufferfishData.stored(opponent);
        double powerFactor = opponentPowerFactor(opponent, oppStack);
        int base = won
                ? (int) Math.round(Math.min(80.0, Math.max(18.0, 22.0 * powerFactor)))
                : (int) Math.round(Math.min(20.0, Math.max(6.0, 7.0 * powerFactor)));
        double mult = PufferfishGeneEffects.cultivationMultiplier(stack) * PufferfishWeather.cultivationMultiplier(level);
        int awarded = (int) Math.max(1L, Math.round(base * mult));
        @Nullable var cultivation = stack.get(PufferfishPlease.CULTIVATION.get());
        if (cultivation != null) {
            stack.set(PufferfishPlease.CULTIVATION.get(), cultivation.addExperience(awarded));
            PufferfishData.set(recipient, stack);
        } else if (won && recipient.getRandom().nextDouble() < 0.25) {
            PufferfishDurability.activate(stack);
            stack.set(PufferfishPlease.CULTIVATION.get(),
                    new PufferfishCultivation(PufferfishLevel.LEVEL_1, recipient.getRandom().nextDouble(), 0, 0));
            PufferfishData.set(recipient, stack);
        }
    }

    /// Computes relative strength factor from opponent material, rank and body gene.
    private static double opponentPowerFactor(Pufferfish opponent, ItemStack oppStack) {
        double material = 1.0;
        if (opponent instanceof MaterialPufferfish mat) {
            material = switch (mat.kind()) {
                case HEAVY, RADIANT, NETHERITE, VOID -> 2.4;
                case SCULK, DIAMOND -> 1.9;
                case AMETHYST, STURDY -> 1.5;
                case IRON, REDSTONE -> 1.25;
                default -> 1.1;
            };
        }
        @Nullable var cult = oppStack.get(PufferfishPlease.CULTIVATION.get());
        double rank = cult == null ? 1.0 : 1.0 + cult.level().number() * 0.1;
        double body = PufferfishGenes.body(oppStack).scale();
        return Math.max(0.8, Math.min(3.5, material * rank * Math.max(0.8, body)));
    }
}
