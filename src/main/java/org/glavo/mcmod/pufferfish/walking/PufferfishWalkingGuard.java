// Copyright (c) 2026 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish.walking;

import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Pufferfish;
import net.minecraft.world.entity.decoration.LeashFenceKnotEntity;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.glavo.mcmod.pufferfish.AmethystResonance;
import org.glavo.mcmod.pufferfish.PufferfishCombat;
import org.glavo.mcmod.pufferfish.PufferfishData;
import org.glavo.mcmod.pufferfish.PufferfishEffects;
import org.glavo.mcmod.pufferfish.PufferfishItems;
import org.glavo.mcmod.pufferfish.PufferfishPlease;
import org.glavo.mcmod.pufferfish.PufferfishTargetPredicates;
import org.glavo.mcmod.pufferfish.RadiantNightVision;
import org.glavo.mcmod.pufferfish.SculkPufferfishBehavior;
import org.glavo.mcmod.pufferfish.entity.MaterialPufferfish;
import org.glavo.mcmod.pufferfish.genetics.PufferfishGeneEffects;
import org.glavo.mcmod.pufferfish.genetics.PufferfishGenes;
import org.glavo.mcmod.pufferfish.genetics.PufferfishTrait;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;

/// Handler passive auras, fence-post sentry alerts, and yo-yo guard strikes for leashed pufferfish.
@NotNullByDefault
final class PufferfishWalkingGuard {
    /// Search radius for yo-yo guard retaliation around a leashed pufferfish.
    private static final double GUARD_RADIUS = 5.0;
    /// Search radius for redstone fence-post watch alerts.
    private static final double WATCH_ALERT_RADIUS = 6.0;

    /// Static guard and aura helpers only.
    private PufferfishWalkingGuard() {}

    /// Tracks radiant leashes and grants the handler the active gene auras.
    static void applyHandlerAuras(Pufferfish fish, Player player, ItemStack stored, PufferfishGenes genes) {
        if (genes.hasTrait(PufferfishTrait.BUOYANT) && player.fallDistance > 0.8F && !player.onGround()) {
            player.addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING, 30, 0, true, false, true));
        }
        boolean radiant = PufferfishItems.isRadiant(stored);
        if (radiant && player.getData(PufferfishPlease.RADIANT_LEASHES).add(fish)) {
            RadiantNightVision.refresh(player);
        }
        if (fish.tickCount % 20 != 0) return;
        if (!radiant && genes.hasTrait(PufferfishTrait.LUMINOUS)) {
            @Nullable var current = player.getEffect(MobEffects.NIGHT_VISION);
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
    static void tickFenceAlerts(ServerLevel server, Pufferfish fish, Entity holder, ItemStack stored) {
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
    static LivingEntity findGuardTarget(ServerLevel server, Pufferfish fish, Entity holder) {
        var box = fish.getBoundingBox().inflate(GUARD_RADIUS);
        double radiusSq = GUARD_RADIUS * GUARD_RADIUS;
        @Nullable LivingEntity best = null;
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
    static boolean isValidGuardTarget(LivingEntity entity, Entity holder) {
        return !(entity instanceof Creeper) && PufferfishTargetPredicates.isHostileMob(entity, holder);
    }

    /// Launches a brief yo-yo guard strike carrying material and gene effects against the attacker.
    static void triggerGuardStrike(ServerLevel server, Pufferfish fish, Entity holder, LivingEntity target) {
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
    static int guardCooldownFor(PufferfishGenes genes) {
        return genes.hasTrait(PufferfishTrait.SWIFT) ? 35 : 50;
    }
}
