// Copyright (c) 2026 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish.walking;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.animal.Cat;
import net.minecraft.world.entity.animal.Pufferfish;
import net.minecraft.world.entity.decoration.LeashFenceKnotEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.storage.loot.LootTable;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import org.glavo.mcmod.pufferfish.PufferfishData;
import org.glavo.mcmod.pufferfish.PufferfishItems;
import org.glavo.mcmod.pufferfish.PufferfishPlease;
import org.glavo.mcmod.pufferfish.VoidPufferfishBehavior;
import org.glavo.mcmod.pufferfish.duel.PufferfishDuels;
import org.glavo.mcmod.pufferfish.entity.MaterialPufferfish;
import org.glavo.mcmod.pufferfish.genetics.PufferfishGenes;
import org.glavo.mcmod.pufferfish.genetics.PufferfishTrait;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;

/// Server-authoritative leash permissions, air-balloon vs heavy-drag physics, handler auras, yo-yo guards and walk rewards.
@NotNullByDefault
public final class PufferfishWalking {
    /// Grace ticks preventing suffocation right after releasing a leashed pufferfish.
    public static final int UNLEASH_GRACE_TICKS = 40;
    /// Horizontal blocks walked with a lucky fish before roadside foraging triggers.
    public static final double FORAGE_DISTANCE = 120.0;
    /// Loot table used for lucky-trait roadside foraging drops.
    public static final ResourceKey<LootTable> FORAGE_LOOT_TABLE =
            ResourceKey.create(Registries.LOOT_TABLE, PufferfishPlease.id("gameplay/lucky_walk_forage"));
    /// Maximum single-tick displacement accepted as genuine walking instead of teleportation.
    private static final double MAX_WALK_STEP = 1.5;
    /// Squared maximum distance between an aura source and its handler.
    private static final double HANDLER_RANGE_SQR = 100.0;

    /// Static walking system utility class.
    private PufferfishWalking() {}

    /// Registers leash walking lifecycle, physics, and guard listeners on the game event bus.
    public static void register() {
        NeoForge.EVENT_BUS.addListener(PufferfishWalking::interact);
        NeoForge.EVENT_BUS.addListener(PufferfishWalking::onJoinLevel);
        NeoForge.EVENT_BUS.addListener(PufferfishWalking::beforeLeash);
        NeoForge.EVENT_BUS.addListener(PufferfishWalking::tickEntity);
        NeoForge.EVENT_BUS.addListener(PufferfishWalking::onIncomingDamage);
    }

    /// Reads the walking state attachment on a pufferfish, or DEFAULT when absent.
    public static State state(Pufferfish fish) {
        @Nullable var current = fish.getExistingDataOrNull(PufferfishPlease.WALKING_STATE);
        return current == null ? State.DEFAULT : current;
    }

    /// Persists or removes the walking state attachment and syncs only edge transitions of the grace flag.
    public static void setState(Pufferfish fish, State next) {
        if (next.isEmpty()) {
            fish.removeData(PufferfishPlease.WALKING_STATE);
        } else {
            fish.setData(PufferfishPlease.WALKING_STATE, next);
        }
        boolean hadGrace = Boolean.TRUE.equals(fish.getExistingDataOrNull(PufferfishPlease.WALKING_GRACE));
        boolean hasGrace = next.unleashGraceTicks() > 0;
        if (hadGrace != hasGrace) {
            if (hasGrace) {
                fish.setData(PufferfishPlease.WALKING_GRACE, Boolean.TRUE);
            } else {
                fish.removeData(PufferfishPlease.WALKING_GRACE);
            }
        }
    }

    /// Returns whether the entity-level leash capability is enabled for this pufferfish.
    public static boolean canBeLeashed(Pufferfish fish) {
        return PufferfishWalkingConfig.value(PufferfishWalkingConfig.ENABLED)
                && fish.isAlive()
                && !PufferfishDuels.isDueling(fish);
    }

    /// Returns whether the given player is allowed to attach a vanilla lead to the target pufferfish.
    public static boolean canPlayerLeash(Pufferfish fish, Player player) {
        if (!canBeLeashed(fish)) return false;
        if (!(fish instanceof MaterialPufferfish material)) return true;
        if (!material.isHostileToPlayers()) return true;
        if (material.isPersistenceRequired() && !material.isGuard()) return true;
        if (material.isDisguisedFrom(player)) return true;
        return material.canCapture();
    }

    /// Suppresses vanilla ground-flopping while leashed or during post-release grace ticks.
    public static boolean suppressFlop(Pufferfish fish) {
        if (!PufferfishWalkingConfig.value(PufferfishWalkingConfig.ENABLED)) return false;
        if (fish.isLeashed()) return true;
        return fish.level().isClientSide()
                ? Boolean.TRUE.equals(fish.getExistingDataOrNull(PufferfishPlease.WALKING_GRACE))
                : state(fish).unleashGraceTicks() > 0;
    }

    /// Returns whether the pufferfish is currently hovering in air-balloon walking mode.
    public static boolean isFloating(Pufferfish fish) {
        return PufferfishWalkingConfig.value(PufferfishWalkingConfig.ENABLED)
                && fish.isLeashed()
                && !fish.isInWater()
                && !PufferfishItems.isHeavy(PufferfishData.stored(fish));
    }

    /// Returns whether a leashed pufferfish must spare the target from stings and attacks.
    public static boolean protects(Pufferfish fish, Entity target) {
        if (!fish.isLeashed()) return false;
        if (target instanceof Cat || target instanceof Pufferfish) return true;
        @Nullable var holder = fish.getLeashHolder();
        if (holder == null || holder.level() != fish.level()) return false;
        if (target == holder || holder.isAlliedTo(target)) return true;
        if (target instanceof TamableAnimal pet && pet.isTame() && holder.getUUID().equals(pet.getOwnerUUID())) {
            return true;
        }
        return holder instanceof LeashFenceKnotEntity
                && (target instanceof Player || target instanceof TamableAnimal pet && pet.isTame());
    }

    /// Returns the Jade translation key describing this pufferfish's active walking state, or null when idle.
    @Nullable
    public static String jadeStatusKey(Pufferfish fish) {
        if (!fish.isLeashed() || !PufferfishWalkingConfig.value(PufferfishWalkingConfig.ENABLED)) return null;
        if (fish.getLeashHolder() instanceof LeashFenceKnotEntity) return "jade.pufferfish_please.walking_guard";
        if (fish.isInWater()) return "jade.pufferfish_please.walking_swim";
        return PufferfishItems.isHeavy(PufferfishData.stored(fish))
                ? "jade.pufferfish_please.walking_drag"
                : "jade.pufferfish_please.walking_float";
    }

    /// Enforces hostile/guard leash restrictions when players right-click pufferfish with a lead.
    public static void interact(PlayerInteractEvent.EntityInteract event) {
        if (!(event.getTarget() instanceof Pufferfish fish)) return;
        if (!event.getItemStack().is(Items.LEAD) || fish.isLeashed()) return;
        var player = event.getEntity();
        if (!canPlayerLeash(fish, player)) {
            if (!event.getLevel().isClientSide()) {
                player.displayClientMessage(Component.translatable("message.pufferfish_please.leash_hostile"), true);
            }
            event.setCanceled(true);
            event.setCancellationResult(InteractionResult.FAIL);
        }
    }

    /// Prevents drowning damage while leashed or in grace period and triggers yo-yo guard defense for handlers.
    public static void onIncomingDamage(LivingIncomingDamageEvent event) {
        if (!PufferfishWalkingConfig.value(PufferfishWalkingConfig.ENABLED)) return;
        var victim = event.getEntity();
        if (victim.level().isClientSide()) return;
        if (victim instanceof Pufferfish fish && event.getSource().is(DamageTypes.DROWN)
                && (fish.isLeashed() || state(fish).unleashGraceTicks() > 0)) {
            event.setCanceled(true);
            return;
        }
        if (victim instanceof Player player
                && PufferfishWalkingConfig.value(PufferfishWalkingConfig.GUARD_ENABLED)
                && event.getSource().getEntity() instanceof LivingEntity attacker
                && PufferfishWalkingGuard.isValidGuardTarget(attacker, player)
                && victim.level() instanceof ServerLevel server) {
            var box = player.getBoundingBox().inflate(10.0);
            for (var fish : server.getEntitiesOfClass(Pufferfish.class, box,
                    candidate -> candidate.isAlive() && candidate.isLeashed() && candidate.getLeashHolder() == player)) {
                var current = state(fish);
                if (current.guardCooldown() == 0) {
                    var genes = PufferfishGenes.of(PufferfishData.stored(fish));
                    PufferfishWalkingGuard.triggerGuardStrike(server, fish, player, attacker);
                    setState(fish, current.withGuardCooldown(PufferfishWalkingGuard.guardCooldownFor(genes)));
                }
            }
        }
    }

    /// Clears stale no-gravity state when a released pufferfish reloads after chunk unloading.
    public static void onJoinLevel(EntityJoinLevelEvent event) {
        if (!(event.getEntity() instanceof Pufferfish fish) || fish.level().isClientSide()) return;
        var current = fish.getExistingDataOrNull(PufferfishPlease.WALKING_STATE);
        if (current != null && !fish.isLeashed() && current.wasAirLeashed()) {
            fish.setNoGravity(false);
            setState(fish, current.withWasAirLeashed(false));
        }
    }

    /// Returns a distant void fish to its handler before the vanilla leash distance check.
    public static void beforeLeash(EntityTickEvent.Pre event) {
        if (event.getEntity() instanceof Pufferfish fish && fish.isLeashed() && fish.isAlive()
                && fish.level() instanceof ServerLevel level && fish.getLeashHolder() instanceof Player player
                && player.level() == level
                && PufferfishWalkingConfig.value(PufferfishWalkingConfig.ENABLED)) {
            VoidPufferfishBehavior.follow(level, fish, player);
        }
    }

    /// Drops invalid sources even if a released or unloaded fish no longer ticks near its handler.
    public static boolean hasRadiantLeash(Player player) {
        @Nullable var sources = player.getExistingDataOrNull(PufferfishPlease.RADIANT_LEASHES);
        if (sources == null) return false;
        if (PufferfishWalkingConfig.value(PufferfishWalkingConfig.ENABLED)) {
            sources.removeIf(fish -> !fish.isAlive() || fish.level() != player.level() || fish.getLeashHolder() != player
                    || fish.distanceToSqr(player) > HANDLER_RANGE_SQR || !PufferfishItems.isRadiant(PufferfishData.stored(fish)));
            if (!sources.isEmpty()) return true;
        }
        player.removeData(PufferfishPlease.RADIANT_LEASHES);
        return false;
    }

    /// Ticks air-balloon hovering, heavy ground dragging, handler auras, guards and walk rewards.
    public static void tickEntity(EntityTickEvent.Post event) {
        if (!(event.getEntity() instanceof Pufferfish fish) || !(fish.level() instanceof ServerLevel server) || !fish.isAlive()) {
            return;
        }
        @Nullable var existing = fish.getExistingDataOrNull(PufferfishPlease.WALKING_STATE);
        boolean leashed = fish.isLeashed();
        if (!leashed && (existing == null || existing.isEmpty())) return;

        var current = existing == null ? State.DEFAULT : existing;
        int nextForageCooldown = Math.max(0, current.forageCooldown() - 1);
        int nextGuardCooldown = Math.max(0, current.guardCooldown() - 1);

        if (!leashed) {
            if (current.wasAirLeashed()) {
                fish.setNoGravity(false);
                int grace = Math.max(current.unleashGraceTicks(), UNLEASH_GRACE_TICKS);
                if (PufferfishWalkingPhysics.isHighAboveGround(server, fish)) {
                    fish.addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING, 60, 0, true, false, true));
                }
                setState(fish, new State(current.walkedBlocks(), current.forageDistance(),
                        nextForageCooldown, nextGuardCooldown, grace, false, 0.0, 0.0, false));
                return;
            }
            int nextGrace = Math.max(0, current.unleashGraceTicks() - 1);
            if (nextGrace > 0) {
                fish.setAirSupply(fish.getMaxAirSupply());
            }
            setState(fish, new State(current.walkedBlocks(), current.forageDistance(),
                    nextForageCooldown, nextGuardCooldown, nextGrace, false, 0.0, 0.0, false));
            return;
        }

        if (!PufferfishWalkingConfig.value(PufferfishWalkingConfig.ENABLED)) {
            if (current.wasAirLeashed()) {
                fish.setNoGravity(false);
                setState(fish, current.withWasAirLeashed(false));
            }
            return;
        }

        fish.setAirSupply(fish.getMaxAirSupply());
        @Nullable var holder = fish.getLeashHolder();
        if (holder == null || holder.level() != server) return;

        var stored = PufferfishData.stored(fish);
        var genes = PufferfishGenes.of(stored);
        boolean heavy = PufferfishItems.isHeavy(stored);
        boolean wasAir = false;

        if (fish.isInWater()) {
            fish.setNoGravity(false);
        } else if (heavy) {
            fish.setNoGravity(false);
            PufferfishWalkingPhysics.tickHeavyDrag(server, fish, holder);
        } else {
            wasAir = true;
            PufferfishWalkingPhysics.tickFloatingBalloon(server, fish, holder, genes);
        }

        if (holder instanceof Player player && fish.distanceToSqr(player) <= HANDLER_RANGE_SQR) {
            PufferfishWalkingGuard.applyHandlerAuras(fish, player, stored, genes);
        }

        if (PufferfishWalkingConfig.value(PufferfishWalkingConfig.GUARD_ENABLED)) {
            PufferfishWalkingGuard.tickFenceAlerts(server, fish, holder, stored);
            if (nextGuardCooldown == 0 && (fish.tickCount + fish.getId()) % 5 == 0) {
                @Nullable var target = PufferfishWalkingGuard.findGuardTarget(server, fish, holder);
                if (target != null) {
                    PufferfishWalkingGuard.triggerGuardStrike(server, fish, holder, target);
                    nextGuardCooldown = PufferfishWalkingGuard.guardCooldownFor(genes);
                }
            }
        }

        double walked = current.walkedBlocks();
        double forageDist = current.forageDistance();
        double lastX = fish.getX();
        double lastZ = fish.getZ();
        if (holder instanceof Player player && !player.isPassenger()) {
            if (current.hasLastPos()) {
                double step = Math.hypot(lastX - current.lastX(), lastZ - current.lastZ());
                if (step > 0.005 && step <= MAX_WALK_STEP) {
                    walked += step;
                    forageDist += step;
                }
            }
            double rewardDist = PufferfishWalkingConfig.value(PufferfishWalkingConfig.WALK_REWARD_DISTANCE);
            if (walked >= rewardDist) {
                walked -= rewardDist;
                PufferfishWalkingRewards.awardWalkMilestone(server, fish, player);
            }
            if (genes.hasTrait(PufferfishTrait.LUCKY) && forageDist >= FORAGE_DISTANCE && nextForageCooldown == 0) {
                forageDist = 0.0;
                nextForageCooldown = PufferfishWalkingConfig.value(PufferfishWalkingConfig.FORAGE_COOLDOWN_TICKS);
                PufferfishWalkingRewards.dropLuckyForage(server, fish, player, genes.traitGrade(PufferfishTrait.LUCKY));
            }
            setState(fish, new State(walked, forageDist, nextForageCooldown, nextGuardCooldown,
                    UNLEASH_GRACE_TICKS, wasAir, lastX, lastZ, true));
        } else {
            setState(fish, new State(walked, forageDist, nextForageCooldown, nextGuardCooldown,
                    UNLEASH_GRACE_TICKS, wasAir, 0.0, 0.0, false));
        }
    }

    /// Persistent per-fish walking counters and release grace state.
    public record State(
            double walkedBlocks,
            double forageDistance,
            int forageCooldown,
            int guardCooldown,
            int unleashGraceTicks,
            boolean wasAirLeashed,
            double lastX,
            double lastZ,
            boolean hasLastPos
    ) {
        /// Idle default state with zero accumulated distance or timers.
        public static final State DEFAULT = new State(0.0, 0.0, 0, 0, 0, false, 0.0, 0.0, false);

        /// Persistent NBT codec for entity attachments.
        public static final Codec<State> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                Codec.DOUBLE.optionalFieldOf("walked_blocks", 0.0).forGetter(State::walkedBlocks),
                Codec.DOUBLE.optionalFieldOf("forage_distance", 0.0).forGetter(State::forageDistance),
                Codec.INT.optionalFieldOf("forage_cooldown", 0).forGetter(State::forageCooldown),
                Codec.INT.optionalFieldOf("guard_cooldown", 0).forGetter(State::guardCooldown),
                Codec.INT.optionalFieldOf("unleash_grace", 0).forGetter(State::unleashGraceTicks),
                Codec.BOOL.optionalFieldOf("was_air_leashed", false).forGetter(State::wasAirLeashed),
                Codec.DOUBLE.optionalFieldOf("last_x", 0.0).forGetter(State::lastX),
                Codec.DOUBLE.optionalFieldOf("last_z", 0.0).forGetter(State::lastZ),
                Codec.BOOL.optionalFieldOf("has_last_pos", false).forGetter(State::hasLastPos)
        ).apply(instance, State::new));

        /// Sanitizes distance and cooldown fields to finite non-negative values.
        public State {
            walkedBlocks = Double.isFinite(walkedBlocks) ? Math.max(0.0, walkedBlocks) : 0.0;
            forageDistance = Double.isFinite(forageDistance) ? Math.max(0.0, forageDistance) : 0.0;
            forageCooldown = Math.max(0, forageCooldown);
            guardCooldown = Math.max(0, guardCooldown);
            unleashGraceTicks = Math.max(0, unleashGraceTicks);
            if (!Double.isFinite(lastX) || !Double.isFinite(lastZ)) {
                lastX = 0.0;
                lastZ = 0.0;
                hasLastPos = false;
            }
        }

        /// Returns whether all counters, timers and flags are in their idle default state.
        public boolean isEmpty() {
            return walkedBlocks == 0.0
                    && forageDistance == 0.0
                    && forageCooldown == 0
                    && guardCooldown == 0
                    && unleashGraceTicks == 0
                    && !wasAirLeashed
                    && !hasLastPos;
        }

        /// Returns a copy with an updated guard cooldown.
        public State withGuardCooldown(int cooldown) {
            return new State(walkedBlocks, forageDistance, forageCooldown, cooldown,
                    unleashGraceTicks, wasAirLeashed, lastX, lastZ, hasLastPos);
        }

        /// Returns a copy with an updated airborne-leash tracking flag.
        public State withWasAirLeashed(boolean value) {
            return new State(walkedBlocks, forageDistance, forageCooldown, guardCooldown,
                    unleashGraceTicks, value, lastX, lastZ, hasLastPos);
        }
    }
}
