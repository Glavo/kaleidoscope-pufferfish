// Copyright (c) 2026 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish.walking;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Cat;
import net.minecraft.world.entity.animal.Pufferfish;
import net.minecraft.world.entity.decoration.LeashFenceKnotEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import org.glavo.mcmod.pufferfish.AmethystResonance;
import org.glavo.mcmod.pufferfish.PufferfishAdvancements;
import org.glavo.mcmod.pufferfish.PufferfishCombat;
import org.glavo.mcmod.pufferfish.PufferfishCultivation;
import org.glavo.mcmod.pufferfish.PufferfishData;
import org.glavo.mcmod.pufferfish.PufferfishDurability;
import org.glavo.mcmod.pufferfish.PufferfishEffects;
import org.glavo.mcmod.pufferfish.PufferfishItems;
import org.glavo.mcmod.pufferfish.PufferfishLevel;
import org.glavo.mcmod.pufferfish.PufferfishMobConfig;
import org.glavo.mcmod.pufferfish.PufferfishPlease;
import org.glavo.mcmod.pufferfish.SculkPufferfishBehavior;
import org.glavo.mcmod.pufferfish.entity.MaterialPufferfish;
import org.glavo.mcmod.pufferfish.genetics.PufferfishBodyGene;
import org.glavo.mcmod.pufferfish.genetics.PufferfishBreeding;
import org.glavo.mcmod.pufferfish.genetics.PufferfishGeneEffects;
import org.glavo.mcmod.pufferfish.genetics.PufferfishGenes;
import org.glavo.mcmod.pufferfish.genetics.PufferfishTrait;
import org.glavo.mcmod.pufferfish.weather.PufferfishWeather;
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
    /// Search radius for yo-yo guard retaliation around a leashed pufferfish.
    private static final double GUARD_RADIUS = 5.0;
    /// Search radius for redstone fence-post watch alerts.
    private static final double WATCH_ALERT_RADIUS = 6.0;
    /// Breeding cooldown reduction in ticks awarded per completed walk reward cycle.
    private static final int COOLDOWN_REDUCTION_TICKS = 600;

    /// Static walking system utility class.
    private PufferfishWalking() {}

    /// Reads the walking state attachment on a pufferfish, or DEFAULT when absent.
    public static State state(Pufferfish fish) {
        @Nullable var current = fish.getExistingDataOrNull(PufferfishPlease.WALKING_STATE);
        return current == null ? State.DEFAULT : current;
    }

    /// Persists or removes the walking state attachment on a pufferfish.
    public static void setState(Pufferfish fish, State next) {
        if (next.isEmpty()) {
            fish.removeData(PufferfishPlease.WALKING_STATE);
        } else {
            fish.setData(PufferfishPlease.WALKING_STATE, next);
        }
    }

    /// Returns whether the entity-level leash capability is enabled for this pufferfish.
    public static boolean canBeLeashed(Pufferfish fish) {
        return PufferfishWalkingConfig.value(PufferfishWalkingConfig.ENABLED)
                && fish.isAlive()
                && !org.glavo.mcmod.pufferfish.duel.PufferfishDuels.isDueling(fish);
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
        return PufferfishWalkingConfig.value(PufferfishWalkingConfig.ENABLED)
                && (fish.isLeashed() || state(fish).unleashGraceTicks() > 0);
    }

    /// Returns whether the pufferfish is currently hovering in air-balloon walking mode.
    public static boolean isFloating(Pufferfish fish) {
        return PufferfishWalkingConfig.value(PufferfishWalkingConfig.ENABLED)
                && fish.isLeashed()
                && !fish.isInWater()
                && !PufferfishItems.isHeavy(PufferfishData.stored(fish));
    }

    /// Returns whether the pufferfish is currently dragging along the ground as a heavy variant.
    public static boolean isHeavyDragging(Pufferfish fish) {
        return PufferfishWalkingConfig.value(PufferfishWalkingConfig.ENABLED)
                && fish.isLeashed()
                && !fish.isInWater()
                && PufferfishItems.isHeavy(PufferfishData.stored(fish));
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
                && isValidGuardTarget(attacker, player)
                && victim.level() instanceof ServerLevel server) {
            var box = player.getBoundingBox().inflate(10.0);
            for (var fish : server.getEntitiesOfClass(Pufferfish.class, box,
                    candidate -> candidate.isAlive() && candidate.isLeashed() && candidate.getLeashHolder() == player)) {
                var current = state(fish);
                if (current.guardCooldown() == 0) {
                    var genes = PufferfishGenes.of(PufferfishData.stored(fish));
                    triggerGuardStrike(server, fish, player, attacker);
                    setState(fish, current.withGuardCooldown(guardCooldownFor(genes)));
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
            org.glavo.mcmod.pufferfish.VoidPufferfishBehavior.follow(level, fish, player);
        }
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
                if (isHighAboveGround(server, fish)) {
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
            tickHeavyDrag(server, fish, holder);
        } else {
            wasAir = true;
            tickFloatingBalloon(server, fish, holder, genes);
        }

        if (holder instanceof Player player && fish.distanceToSqr(player) <= 100.0) {
            applyHandlerAuras(fish, player, stored, genes);
        }

        if (PufferfishWalkingConfig.value(PufferfishWalkingConfig.GUARD_ENABLED)) {
            tickFenceAlerts(server, fish, holder, stored);
            if (nextGuardCooldown == 0) {
                @Nullable var target = findGuardTarget(server, fish, holder);
                if (target != null) {
                    triggerGuardStrike(server, fish, holder, target);
                    nextGuardCooldown = guardCooldownFor(genes);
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
                awardWalkMilestone(server, fish, player);
            }
            if (genes.hasTrait(PufferfishTrait.LUCKY) && forageDist >= FORAGE_DISTANCE && nextForageCooldown == 0) {
                forageDist = 0.0;
                nextForageCooldown = PufferfishWalkingConfig.value(PufferfishWalkingConfig.FORAGE_COOLDOWN_TICKS);
                dropLuckyForage(server, fish, player, genes.traitGrade(PufferfishTrait.LUCKY));
            }
            setState(fish, new State(walked, forageDist, nextForageCooldown, nextGuardCooldown,
                    UNLEASH_GRACE_TICKS, wasAir, lastX, lastZ, true));
        } else {
            setState(fish, new State(walked, forageDist, nextForageCooldown, nextGuardCooldown,
                    UNLEASH_GRACE_TICKS, wasAir, 0.0, 0.0, false));
        }
    }

    /// Computes hover height and spring-damped air-balloon motion behind a handler or above a fence knot.
    private static void tickFloatingBalloon(ServerLevel server, Pufferfish fish, Entity holder, PufferfishGenes genes) {
        fish.setNoGravity(true);
        fish.setPuffState(2);
        fish.fallDistance = 0.0F;

        int buoyant = genes.traitGrade(PufferfishTrait.BUOYANT);
        double hoverY = 1.85;
        if (buoyant >= 2) hoverY += 1.05;
        else if (buoyant == 1) hoverY += 0.55;
        if (genes.body() == PufferfishBodyGene.COLOSSAL) hoverY += 0.35;
        else if (genes.body() == PufferfishBodyGene.PYGMY) hoverY -= 0.35;

        double bobPhase = (fish.tickCount + fish.getId()) * 0.14;
        double bobY = Math.sin(bobPhase) * 0.14;
        double swayX = Math.cos(bobPhase * 0.55) * 0.12;
        double swayZ = Math.sin(bobPhase * 0.45) * 0.12;

        Vec3 target;
        if (holder instanceof LeashFenceKnotEntity) {
            target = new Vec3(holder.getX() + swayX, holder.getY() + hoverY + bobY, holder.getZ() + swayZ);
        } else {
            float yawRad = holder.getYRot() * ((float) Math.PI / 180.0F);
            double backX = Math.sin(yawRad) * 2.2;
            double backZ = -Math.cos(yawRad) * 2.2;
            target = new Vec3(holder.getX() + backX + swayX, holder.getY() + hoverY + bobY, holder.getZ() + backZ + swayZ);
        }

        // Prevent hovering upward into solid ceilings.
        var headPos = BlockPos.containing(target.x, target.y + fish.getBbHeight() * 0.6, target.z);
        if (!server.getBlockState(headPos).getCollisionShape(server, headPos).isEmpty()) {
            target = new Vec3(target.x, Math.min(target.y, headPos.getY() - fish.getBbHeight() * 0.65), target.z);
        }

        var delta = target.subtract(fish.position());
        double distSq = holder.distanceToSqr(fish);
        double pull = distSq > 42.25 ? 0.30 : 0.16;
        var desired = delta.scale(pull);
        double maxSpeed = distSq > 42.25 ? 0.72 : 0.42;
        if (desired.lengthSqr() > maxSpeed * maxSpeed) {
            desired = desired.normalize().scale(maxSpeed);
        }
        var smoothed = fish.getDeltaMovement().scale(0.55).add(desired.scale(0.45));
        if (fish.horizontalCollision && delta.horizontalDistanceSqr() > 0.25) {
            smoothed = new Vec3(smoothed.x, Math.max(smoothed.y, 0.12), smoothed.z);
        }
        fish.setDeltaMovement(smoothed);
        fish.hasImpulse = true;
    }

    /// Keeps heavy pufferfish grounded while pulling them across terrain with sparks, grind noises and plant crushing.
    private static void tickHeavyDrag(ServerLevel server, Pufferfish fish, Entity holder) {
        double dx = holder.getX() - fish.getX();
        double dz = holder.getZ() - fish.getZ();
        double horizDist = Math.hypot(dx, dz);
        if (horizDist > 2.6) {
            double strength = horizDist > 6.5 ? 0.24 : 0.12;
            var current = fish.getDeltaMovement();
            fish.setDeltaMovement(current.x * 0.6 + (dx / horizDist) * strength,
                    current.y,
                    current.z * 0.6 + (dz / horizDist) * strength);
            fish.hasImpulse = true;
        }
        double speedSq = fish.getDeltaMovement().horizontalDistanceSqr();
        if (speedSq > 0.0016) {
            if (fish.tickCount % 4 == 0) {
                var groundPos = fish.getOnPos();
                var groundState = server.getBlockState(groundPos);
                if (!groundState.isAir()) {
                    server.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, groundState),
                            fish.getX(), fish.getY() + 0.05, fish.getZ(), 3, 0.2, 0.04, 0.2, 0.05);
                }
                server.sendParticles(ParticleTypes.CRIT, fish.getX(), fish.getY() + 0.08, fish.getZ(), 1, 0.15, 0.04, 0.15, 0.04);
            }
            if (fish.tickCount % 14 == 0) {
                server.playSound(null, fish.blockPosition(), SoundEvents.GRINDSTONE_USE, SoundSource.NEUTRAL, 0.25F, 0.65F);
            }
            if (PufferfishWalkingConfig.value(PufferfishWalkingConfig.HEAVY_DRAG_TRAMPLES_PLANTS)
                    && server.getGameRules().getBoolean(GameRules.RULE_MOBGRIEFING)) {
                var here = fish.blockPosition();
                crushPlantIfEligible(server, here, fish);
                var stepAhead = BlockPos.containing(
                        fish.getX() + Math.signum(fish.getDeltaMovement().x) * 0.35,
                        fish.getY() + 0.1,
                        fish.getZ() + Math.signum(fish.getDeltaMovement().z) * 0.35);
                if (!stepAhead.equals(here)) crushPlantIfEligible(server, stepAhead, fish);
            }
        }
    }

    /// Destroys fragile non-crop grass, ferns and flowers beneath a dragged heavy pufferfish.
    private static void crushPlantIfEligible(ServerLevel server, BlockPos pos, Pufferfish fish) {
        var state = server.getBlockState(pos);
        if (isCrushablePlant(state)) {
            server.destroyBlock(pos, true, fish);
        }
    }

    /// Identifies small wild vegetation that heavy pufferfish flatten when dragged.
    private static boolean isCrushablePlant(BlockState state) {
        return state.is(Blocks.SHORT_GRASS)
                || state.is(Blocks.TALL_GRASS)
                || state.is(Blocks.FERN)
                || state.is(Blocks.LARGE_FERN)
                || state.is(Blocks.DEAD_BUSH)
                || state.is(BlockTags.SMALL_FLOWERS)
                || state.is(BlockTags.TALL_FLOWERS);
    }

    /// Grants buoyant parachute slow falling every tick and periodic luminous, lucky and venomous auras.
    private static void applyHandlerAuras(Pufferfish fish, Player player, ItemStack stored, PufferfishGenes genes) {
        if (genes.hasTrait(PufferfishTrait.BUOYANT) && player.fallDistance > 0.8F && !player.onGround()) {
            player.addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING, 30, 0, true, false, true));
        }
        if (fish.tickCount % 20 != 0) return;
        if (genes.hasTrait(PufferfishTrait.LUMINOUS) || PufferfishItems.isRadiant(stored)) {
            var current = player.getEffect(MobEffects.NIGHT_VISION);
            if (current == null || current.endsWithin(240)) {
                player.addEffect(new MobEffectInstance(MobEffects.NIGHT_VISION, 300, 0, true, false, true));
            }
        }
        if (genes.hasTrait(PufferfishTrait.LUCKY)) {
            player.addEffect(new MobEffectInstance(MobEffects.LUCK, 60, 0, true, false, true));
        }
        if (genes.hasTrait(PufferfishTrait.VENOMOUS)) {
            player.removeEffect(MobEffects.POISON);
            player.removeEffect(PufferfishEffects.LETHAL_TOXIN);
        }
    }

    /// Emits redstone alert pings and sculk sonar pulses when tied to a fence knot as a sentry balloon.
    private static void tickFenceAlerts(ServerLevel server, Pufferfish fish, Entity holder, ItemStack stored) {
        if (!(holder instanceof LeashFenceKnotEntity)) return;
        if (stored.is(PufferfishItems.REDSTONE.get()) && fish.tickCount % 20 == 0) {
            var box = fish.getBoundingBox().inflate(WATCH_ALERT_RADIUS);
            boolean enemyNearby = !server.getEntitiesOfClass(LivingEntity.class, box,
                    entity -> isValidGuardTarget(entity, holder) && entity.distanceToSqr(fish) <= WATCH_ALERT_RADIUS * WATCH_ALERT_RADIUS).isEmpty();
            if (enemyNearby) {
                server.sendParticles(DustParticleOptions.REDSTONE, fish.getX(), fish.getY(0.6), fish.getZ(), 6, 0.25, 0.25, 0.25, 0.02);
                server.playSound(null, fish.blockPosition(), SoundEvents.NOTE_BLOCK_PLING.value(), SoundSource.BLOCKS, 0.65F, 1.8F);
            }
        } else if (stored.is(PufferfishItems.SCULK.get()) && fish.tickCount % SculkPufferfishBehavior.SONAR_INTERVAL_TICKS == 0) {
            SculkPufferfishBehavior.sonarPulse(server, fish.blockPosition(), fish, SculkPufferfishBehavior.DEFAULT_SONAR_RADIUS);
        }
    }

    /// Locates the nearest eligible non-creeper hostile entity within guard radius.
    @Nullable
    private static LivingEntity findGuardTarget(ServerLevel server, Pufferfish fish, Entity holder) {
        var box = fish.getBoundingBox().inflate(GUARD_RADIUS);
        double radiusSq = GUARD_RADIUS * GUARD_RADIUS;
        LivingEntity best = null;
        double bestDist = Double.MAX_VALUE;
        for (var candidate : server.getEntitiesOfClass(LivingEntity.class, box,
                entity -> isValidGuardTarget(entity, holder))) {
            double dist = fish.distanceToSqr(candidate);
            if (dist <= radiusSq && dist < bestDist) {
                bestDist = dist;
                best = candidate;
            }
        }
        return best;
    }

    /// Filters guard targets to living enemies while sparing creepers, cats, pufferfish, handlers and pets.
    private static boolean isValidGuardTarget(LivingEntity entity, Entity holder) {
        if (!entity.isAlive() || entity.isSpectator() || !(entity instanceof Enemy)) return false;
        if (entity instanceof Creeper || entity instanceof Cat || entity instanceof Pufferfish) return false;
        if (entity == holder || holder.isAlliedTo(entity)) return false;
        return !(entity instanceof TamableAnimal pet && pet.isTame() && holder.getUUID().equals(pet.getOwnerUUID()));
    }

    /// Launches a brief yo-yo guard strike carrying material and gene effects against the attacker.
    private static void triggerGuardStrike(ServerLevel server, Pufferfish fish, Entity holder, LivingEntity target) {
        var stored = PufferfishData.stored(fish);
        var genes = PufferfishGenes.of(stored);
        var direction = target.position().subtract(fish.position());
        if (direction.lengthSqr() > 1.0E-4) {
            var impulse = direction.normalize().scale(0.45);
            fish.setDeltaMovement(impulse.x, 0.12, impulse.z);
            fish.hasImpulse = true;
        }
        fish.setPuffState(2);
        float damage = fish instanceof MaterialPufferfish
                ? (float) fish.getAttributeValue(Attributes.ATTACK_DAMAGE)
                : Math.max(1.5F, 2.0F * (float) genes.body().weaponDamageMultiplier());
        if (target.hurt(server.damageSources().mobAttack(fish), damage)) {
            PufferfishCombat.applyPassiveEffect(stored, target, fish);
            double kb = 0.55 + PufferfishGeneEffects.weaponKnockbackBonus(stored);
            target.knockback(kb, fish.getX() - target.getX(), fish.getZ() - target.getZ());
            server.playSound(null, fish.blockPosition(), SoundEvents.PUFFER_FISH_STING, SoundSource.NEUTRAL, 0.9F, 1.1F);
            if (stored.is(PufferfishItems.AMETHYST.get())) {
                AmethystResonance.trigger(server, fish.blockPosition(), holder);
            } else if (stored.is(PufferfishItems.SCULK.get())) {
                SculkPufferfishBehavior.sonarPulse(server, fish.blockPosition(), fish, SculkPufferfishBehavior.DEFAULT_SONAR_RADIUS);
                SculkPufferfishBehavior.maybeInflictDarkness(target, fish);
            } else if (stored.is(PufferfishItems.REDSTONE.get())) {
                server.sendParticles(DustParticleOptions.REDSTONE, target.getX(), target.getY(0.6), target.getZ(), 8, 0.25, 0.25, 0.25, 0.03);
            }
            int volatileGrade = genes.traitGrade(PufferfishTrait.VOLATILE);
            if (volatileGrade > 0) {
                PufferfishGeneEffects.volatileBurst(server, target.blockPosition(), holder, volatileGrade);
            }
        }
    }

    /// Returns guard cooldown ticks, shortened for swift pufferfish.
    private static int guardCooldownFor(PufferfishGenes genes) {
        return genes.hasTrait(PufferfishTrait.SWIFT) ? 35 : 50;
    }

    /// Grants cultivation XP (or a rare awakening), shortens breeding cooldown and plays happy visuals.
    private static void awardWalkMilestone(ServerLevel server, Pufferfish fish, Player player) {
        server.sendParticles(ParticleTypes.HEART, fish.getX(), fish.getY() + fish.getBbHeight() + 0.15, fish.getZ(),
                4, 0.25, 0.15, 0.25, 0.02);
        server.sendParticles(ParticleTypes.BUBBLE_POP, fish.getX(), fish.getY(0.5), fish.getZ(), 6, 0.25, 0.2, 0.25, 0.03);
        server.playSound(null, fish.blockPosition(), SoundEvents.PUFFER_FISH_BLOW_OUT, SoundSource.NEUTRAL, 0.65F, 1.35F);

        var stack = PufferfishData.copy(fish);
        @Nullable var cultivation = stack.get(PufferfishPlease.CULTIVATION.get());
        if (cultivation != null) {
            int baseXp = PufferfishWalkingConfig.value(PufferfishWalkingConfig.WALK_CULTIVATION_XP);
            double mult = PufferfishGeneEffects.cultivationMultiplier(stack) * PufferfishWeather.cultivationMultiplier(server);
            int awarded = (int) Math.max(0L, Math.round(baseXp * mult));
            if (awarded > 0) {
                var updated = cultivation.addExperience(awarded);
                stack.set(PufferfishPlease.CULTIVATION.get(), updated);
                PufferfishData.set(fish, stack);
                if (player instanceof ServerPlayer serverPlayer) {
                    PufferfishCultivation.announcePromotion(serverPlayer, stack, cultivation.level());
                }
            }
        } else if (fish.getRandom().nextDouble() < 0.05) {
            PufferfishDurability.activate(stack);
            stack.set(PufferfishPlease.CULTIVATION.get(), new PufferfishCultivation(PufferfishLevel.LEVEL_1, fish.getRandom().nextDouble(), 0, 0));
            PufferfishData.set(fish, stack);
            if (player instanceof ServerPlayer serverPlayer) {
                PufferfishAdvancements.promoted(serverPlayer, PufferfishLevel.LEVEL_0, PufferfishLevel.LEVEL_1);
            }
        }

        var breeding = PufferfishBreeding.state(fish);
        if (breeding.onCooldown()) {
            PufferfishBreeding.setState(fish, new PufferfishBreeding.State(
                    breeding.loveTicks(),
                    Math.max(0, breeding.cooldownTicks() - COOLDOWN_REDUCTION_TICKS),
                    breeding.juvenileTicks(),
                    breeding.gourmetBonus()));
        }
        player.displayClientMessage(Component.translatable("message.pufferfish_please.walk_reward", fish.getDisplayName()), true);
    }

    /// Rolls the lucky walk foraging loot table and spawns one ocean treasure beside the fish.
    private static void dropLuckyForage(ServerLevel server, Pufferfish fish, Player player, int luckyGrade) {
        var table = server.getServer().reloadableRegistries().getLootTable(FORAGE_LOOT_TABLE);
        var params = new LootParams.Builder(server)
                .withParameter(LootContextParams.ORIGIN, fish.position())
                .withParameter(LootContextParams.THIS_ENTITY, fish)
                .withLuck(luckyGrade)
                .create(LootContextParamSets.GIFT);
        var drops = table.getRandomItems(params);
        if (drops.isEmpty()) return;
        var chosen = drops.getFirst();
        var itemEntity = new ItemEntity(server, fish.getX(), fish.getY() + 0.15, fish.getZ(), chosen);
        itemEntity.setDefaultPickUpDelay();
        server.addFreshEntity(itemEntity);
        server.sendParticles(ParticleTypes.HAPPY_VILLAGER, fish.getX(), fish.getY(0.5), fish.getZ(), 8, 0.3, 0.2, 0.3, 0.04);
        server.sendParticles(ParticleTypes.END_ROD, fish.getX(), fish.getY(0.5), fish.getZ(), 4, 0.2, 0.2, 0.2, 0.02);
        server.playSound(null, fish.blockPosition(), SoundEvents.PUFFER_FISH_BLOW_OUT, SoundSource.NEUTRAL, 0.85F, 1.4F);
        player.displayClientMessage(Component.translatable("message.pufferfish_please.walk_forage",
                fish.getDisplayName(), chosen.getHoverName()), true);
    }

    /// Returns whether at least two blocks of open space lie beneath the fish for slow-falling release safety.
    private static boolean isHighAboveGround(ServerLevel server, Pufferfish fish) {
        var base = BlockPos.containing(fish.getX(), fish.getY(), fish.getZ());
        for (int dy = 1; dy <= 2; dy++) {
            var below = base.below(dy);
            if (!server.getBlockState(below).getCollisionShape(server, below).isEmpty()) {
                return false;
            }
        }
        return true;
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

        /// Network codec synchronizing walking state to clients.
        public static final StreamCodec<ByteBuf, State> STREAM_CODEC = StreamCodec.of(
                (buffer, state) -> {
                    ByteBufCodecs.DOUBLE.encode(buffer, state.walkedBlocks);
                    ByteBufCodecs.DOUBLE.encode(buffer, state.forageDistance);
                    ByteBufCodecs.VAR_INT.encode(buffer, state.forageCooldown);
                    ByteBufCodecs.VAR_INT.encode(buffer, state.guardCooldown);
                    ByteBufCodecs.VAR_INT.encode(buffer, state.unleashGraceTicks);
                    ByteBufCodecs.BOOL.encode(buffer, state.wasAirLeashed);
                    ByteBufCodecs.DOUBLE.encode(buffer, state.lastX);
                    ByteBufCodecs.DOUBLE.encode(buffer, state.lastZ);
                    ByteBufCodecs.BOOL.encode(buffer, state.hasLastPos);
                },
                buffer -> new State(
                        ByteBufCodecs.DOUBLE.decode(buffer),
                        ByteBufCodecs.DOUBLE.decode(buffer),
                        ByteBufCodecs.VAR_INT.decode(buffer),
                        ByteBufCodecs.VAR_INT.decode(buffer),
                        ByteBufCodecs.VAR_INT.decode(buffer),
                        ByteBufCodecs.BOOL.decode(buffer),
                        ByteBufCodecs.DOUBLE.decode(buffer),
                        ByteBufCodecs.DOUBLE.decode(buffer),
                        ByteBufCodecs.BOOL.decode(buffer)
                )
        );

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
