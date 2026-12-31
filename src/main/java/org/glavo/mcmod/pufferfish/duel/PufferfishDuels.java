// Copyright (c) 2026 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish.duel;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Pufferfish;
import net.neoforged.neoforge.common.NeoForgeMod;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.living.MobEffectEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;

/// Public facade coordinating pufferfish duel membership, non-lethal safety clamps, AI attachment and Jade badges.
@NotNullByDefault
public final class PufferfishDuels {
    /// Static duel facade.
    private PufferfishDuels() {}

    /// Registers duel lifecycle, tick, damage, and effect listeners on the game event bus.
    public static void register() {
        var bus = net.neoforged.neoforge.common.NeoForge.EVENT_BUS;
        bus.addListener(PufferfishDuels::onJoinLevel);
        bus.addListener(PufferfishDuels::onLevelTick);
        bus.addListener(PufferfishDuels::onEntityTick);
        bus.addListener(PufferfishDuels::onIncomingDamage);
        bus.addListener(PufferfishDuels::onEffectApplicable);
        bus.addListener(net.neoforged.bus.api.EventPriority.LOWEST, PufferfishDuels::onDamagePre);
        bus.addListener(PufferfishDuels::onDamagePost);
    }

    /// Reads the transient duel state attachment on a pufferfish, or DEFAULT when absent.
    public static PufferfishDuelState state(Pufferfish fish) {
        @Nullable var current = fish.getExistingDataOrNull(org.glavo.mcmod.pufferfish.PufferfishPlease.DUEL_STATE);
        return current == null ? PufferfishDuelState.DEFAULT : current;
    }

    /// Writes or removes the transient duel state attachment on a pufferfish.
    public static void setState(Pufferfish fish, PufferfishDuelState next) {
        if (next.isEmpty()) {
            fish.removeData(org.glavo.mcmod.pufferfish.PufferfishPlease.DUEL_STATE);
        } else {
            fish.setData(org.glavo.mcmod.pufferfish.PufferfishPlease.DUEL_STATE, next);
        }
    }

    /// Returns whether two entities are currently paired against each other in an active fighting duel.
    public static boolean areOpponents(@Nullable Entity a, @Nullable Entity b) {
        if (!(a instanceof Pufferfish fishA) || !(b instanceof Pufferfish fishB) || fishA == fishB) return false;
        var stateA = state(fishA);
        var stateB = state(fishB);
        return stateA.isFighting()
                && stateB.isFighting()
                && stateA.matchId() != null
                && stateA.matchId().equals(stateB.matchId())
                && fishB.getUUID().equals(stateA.opponentId())
                && fishA.getUUID().equals(stateB.opponentId());
    }

    /// Returns the active duel opponent entity if currently present in the server level.
    @Nullable
    public static Pufferfish opponent(Pufferfish fish) {
        var current = state(fish);
        if (!current.isDueling() || !(fish.level() instanceof ServerLevel server) || current.opponentId() == null) {
            return null;
        }
        return server.getEntity(current.opponentId()) instanceof Pufferfish other ? other : null;
    }

    /// Returns whether the pufferfish is currently enrolled in a duel (countdown or live combat).
    public static boolean isDueling(Pufferfish fish) {
        return state(fish).isDueling();
    }

    /// Returns whether the pufferfish is actively fighting after countdown completed.
    public static boolean isFighting(Pufferfish fish) {
        return state(fish).isFighting();
    }

    /// Returns whether the pufferfish is currently fighting in sumo ring-out mode.
    public static boolean isSumo(Pufferfish fish) {
        var current = state(fish);
        return current.isFighting() && current.duelMode() == PufferfishDuelMode.SUMO;
    }

    /// Starts a duel between two adult pufferfish and returns whether it launched successfully.
    public static boolean startDuel(ServerLevel level, Pufferfish red, Pufferfish blue,
                                    PufferfishDuelMode mode, boolean lethal, @Nullable BlockPos bellPos) {
        return PufferfishDuelManager.start(level, red, blue, mode, lethal, bellPos) != null;
    }

    /// Safely aborts any active duel containing the supplied fish.
    public static boolean stopDuel(ServerLevel level, Pufferfish fish, boolean aborted) {
        return PufferfishDuelManager.stop(level, fish, aborted);
    }

    /// Returns the Jade status translation key for a dueling or recovering pufferfish, or null when idle.
    @Nullable
    public static String jadeStatusKey(Pufferfish fish) {
        var current = state(fish);
        if (current.isStunned()) return "jade.pufferfish_please.duel_stunned";
        if (current.isDueling()) {
            return current.corner() == PufferfishDuelState.CORNER_RED
                    ? "jade.pufferfish_please.duel_red"
                    : "jade.pufferfish_please.duel_blue";
        }
        return null;
    }

    /// Registers the dormant duel AI on ordinary pufferfish and clears stale match IDs after chunk reloads.
    public static void onJoinLevel(EntityJoinLevelEvent event) {
        if (!(event.getEntity() instanceof Pufferfish fish) || !(fish.level() instanceof ServerLevel server)) return;
        if (fish.getType() == EntityType.PUFFERFISH) {
            boolean hasGoal = fish.goalSelector.getAvailableGoals().stream()
                    .anyMatch(wrapped -> wrapped.getGoal() instanceof PufferfishDuelGoal);
            if (!hasGoal) {
                fish.goalSelector.addGoal(0, new PufferfishDuelGoal(fish));
            }
        }
        var current = fish.getExistingDataOrNull(org.glavo.mcmod.pufferfish.PufferfishPlease.DUEL_STATE);
        if (current != null && current.isDueling() && PufferfishDuelManager.match(server, current.matchId()) == null) {
            setState(fish, new PufferfishDuelState(null, 0, null, 0, false, 0, 0,
                    current.nextRewardGameTime(), current.restoreHealth()));
        }
    }

    /// Advances all duel referees on server level post-ticks.
    public static void onLevelTick(LevelTickEvent.Post event) {
        if (event.getLevel() instanceof ServerLevel server) {
            PufferfishDuelManager.tickLevel(server);
        }
    }

    /// Ticks dizzy stun recovery timers and sparse gold star particles for champions on 3+ win streaks.
    public static void onEntityTick(EntityTickEvent.Post event) {
        if (!(event.getEntity() instanceof Pufferfish fish) || !(fish.level() instanceof ServerLevel server) || !fish.isAlive()) {
            return;
        }
        @Nullable var current = fish.getExistingDataOrNull(org.glavo.mcmod.pufferfish.PufferfishPlease.DUEL_STATE);
        if (current != null && current.isStunned()) {
            int nextStun = Math.max(0, current.stunTicks() - 1);
            if (fish.tickCount % 6 == 0) {
                server.sendParticles(ParticleTypes.CRIT, fish.getX(), fish.getY() + fish.getBbHeight() + 0.15, fish.getZ(),
                        2, 0.2, 0.1, 0.2, 0.02);
            }
            float pendingRestore = nextStun == 0 ? 0.0F : current.restoreHealth();
            setState(fish, new PufferfishDuelState(current.matchId(), current.corner(), current.opponentId(),
                    current.mode(), current.lethal(), current.countdownTicks(), nextStun,
                    current.nextRewardGameTime(), pendingRestore));
            if (nextStun == 0) {
                PufferfishDuelManager.completeStunRestore(fish, current.restoreHealth());
            }
        }
        if (fish.tickCount % 40 == 0 && fish.isInWater()) {
            var record = PufferfishDuelRecord.of(org.glavo.mcmod.pufferfish.PufferfishData.stored(fish));
            if (record.streak() >= 3) {
                server.sendParticles(ParticleTypes.HAPPY_VILLAGER,
                        fish.getX(), fish.getY() + fish.getBbHeight() + 0.1, fish.getZ(), 1, 0.2, 0.15, 0.2, 0.01);
            }
        }
    }

    /// Protects defeated fish during post-match stun recovery and blocks damage during countdown.
    public static void onIncomingDamage(LivingIncomingDamageEvent event) {
        if (!(event.getEntity() instanceof Pufferfish victim) || victim.level().isClientSide()) return;
        var current = state(victim);
        if (current.isStunned() || (current.isDueling() && current.countdownTicks() > 0)) {
            event.setCanceled(true);
        }
    }

    /// Blocks harmful status effects from landing on defeated fighters during post-match stun recovery.
    public static void onEffectApplicable(MobEffectEvent.Applicable event) {
        if (!(event.getEntity() instanceof Pufferfish fish) || fish.level().isClientSide()) return;
        @Nullable var instance = event.getEffectInstance();
        if (instance != null && state(fish).isStunned() && !instance.getEffect().value().isBeneficial()) {
            event.setResult(MobEffectEvent.Applicable.Result.DO_NOT_APPLY);
        }
    }

    /// Clamps lethal direct hits and active duel DoTs in sparring matches, and scales sumo damage down.
    public static void onDamagePre(LivingDamageEvent.Pre event) {
        if (!(event.getEntity() instanceof Pufferfish victim) || !(victim.level() instanceof ServerLevel server)) return;
        var current = state(victim);
        if (!current.isFighting()) return;
        @Nullable var match = PufferfishDuelManager.match(server, current.matchId());
        if (match == null || match.finished) return;

        var source = event.getSource();
        @Nullable Pufferfish winner = null;
        if (source.getEntity() instanceof Pufferfish attacker && areOpponents(attacker, victim)) {
            winner = attacker;
        } else if (source.getEntity() == null
                && (source.is(DamageTypes.WITHER) || source.is(NeoForgeMod.POISON_DAMAGE) || source.is(DamageTypes.MAGIC))) {
            @Nullable var opp = opponent(victim);
            if (opp != null && opp.isAlive()) winner = opp;
        }
        if (winner == null) return;

        float damage = event.getNewDamage();
        if (match.mode == PufferfishDuelMode.SUMO) {
            float scaled = damage * 0.15F;
            float floor = victim.getMaxHealth() * 0.5F;
            event.setNewDamage(Math.max(0.0F, Math.min(scaled, victim.getHealth() - floor)));
            return;
        }
        if (!match.lethal && victim.getHealth() - damage <= 1.0F) {
            event.setNewDamage(0.0F);
            victim.setHealth(1.0F);
            PufferfishDuelManager.finish(server, match, winner, victim, false);
        }
    }

    /// Only completed opponent hits can trigger a void fighter's evasive step.
    public static void onDamagePost(LivingDamageEvent.Post event) {
        if (event.getNewDamage() <= 0 || !(event.getEntity() instanceof Pufferfish fish)
                || !(fish.level() instanceof ServerLevel server)
                || !(event.getSource().getEntity() instanceof Pufferfish attacker) || !areOpponents(fish, attacker)) return;
        @Nullable var match = PufferfishDuelManager.match(server, state(fish).matchId());
        if (match != null && !match.finished) {
            org.glavo.mcmod.pufferfish.VoidPufferfishBehavior.sidestep(server, fish, attacker, match.center,
                    match.mode == PufferfishDuelMode.SUMO ? match.sumoRadius : 20);
        }
    }
}
