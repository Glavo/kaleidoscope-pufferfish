// Copyright (c) 2026 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish;

import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.glavo.mcmod.pufferfish.genetics.PufferfishGenes;
import org.glavo.mcmod.pufferfish.genetics.PufferfishTrait;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;

/// Shared inflation repair, burst damage, and post-burst depletion helpers for pumps and pufferfish vehicles.
@NotNullByDefault
public final class PufferfishOverpressureHelper {
    /// Static overpressure utility class only.
    private PufferfishOverpressureHelper() {}

    /// Computes one pump press repair amount adjusted by volatile and thick-skinned gene traits.
    public static int repairAmount(ItemStack stack) {
        int repair = (stack.getMaxDamage() + 9) / 10;
        if (PufferfishGenes.hasTrait(stack, PufferfishTrait.VOLATILE)) {
            repair *= 2;
        }
        int thick = PufferfishGenes.traitGrade(stack, PufferfishTrait.THICK_SKINNED);
        if (thick == 2) return Math.max(1, (int) Math.round(repair * 0.70));
        if (thick == 1) return Math.max(1, (int) Math.round(repair * 0.80));
        return repair;
    }

    /// Activates managed durability and sets the burst fish to roughly 10% remaining durability for recovery.
    public static void depleteForBurst(ItemStack stack) {
        PufferfishDurability.activate(stack);
        int maxDamage = stack.getMaxDamage();
        stack.setDamageValue(maxDamage - Math.max(1, maxDamage / 10));
    }

    /// Creates the attributed explosion damage source used by overpressurized pumps, wheels, and balloons.
    public static DamageSource burstDamageSource(ServerLevel server, @Nullable Player player, Vec3 center) {
        return new DamageSource(server.registryAccess().registryOrThrow(Registries.DAMAGE_TYPE)
                .getHolderOrThrow(DamageTypes.EXPLOSION), null, player, center) {
            @Override
            public Component getLocalizedDeathMessage(LivingEntity victim) {
                String key = "death.attack.pufferfish_please.pufferfish_burst";
                return player == null || player == victim
                        ? Component.translatable(key, victim.getDisplayName())
                        : Component.translatable(key + ".player", victim.getDisplayName(), player.getDisplayName());
            }
        };
    }

    /// Applies a line-of-sight-attenuated burst shockwave used by pumps and chariot wheels.
    public static void applyShockwaveBurst(ServerLevel server, Vec3 center, double radius,
                                           @Nullable Player blame, Entity effectSource, ItemStack releasedFish) {
        var source = burstDamageSource(server, blame, center);
        for (var target : server.getEntitiesOfClass(LivingEntity.class, new AABB(center, center).inflate(radius),
                entity -> PufferfishTargetPredicates.canAreaHarm(entity, null))) {
            double strength = (1.0 - Math.sqrt(target.distanceToSqr(center)) / radius)
                    * Explosion.getSeenPercent(center, target);
            if (strength <= 0.0 || !target.hurt(source, (float) (6.0 * strength))) continue;
            PufferfishCombat.applyPassiveEffect(releasedFish, target, effectSource);
            var direction = target.position().subtract(center);
            target.knockback(strength, -direction.x, -direction.z);
            target.hurtMarked = true;
        }
    }

    /// Applies a radial burst without line-of-sight occlusion, sparing passengers of the excluded vehicle.
    public static void applyRadialBurst(ServerLevel server, Vec3 center, double radius, @Nullable Entity excludedVehicle,
                                        @Nullable Player blame, Entity effectSource, ItemStack releasedFish,
                                        @Nullable PufferfishPoison poison) {
        var source = burstDamageSource(server, blame, center);
        for (var target : server.getEntitiesOfClass(LivingEntity.class, new AABB(center, center).inflate(radius),
                entity -> (excludedVehicle == null || entity.getVehicle() != excludedVehicle)
                        && PufferfishTargetPredicates.canAreaHarm(entity, null))) {
            double dist = Math.sqrt(target.distanceToSqr(center));
            double strength = Math.max(0.0, 1.0 - dist / radius);
            if (strength <= 0.0) continue;
            if (target.hurt(source, (float) (6.0 * strength))) {
                if (PufferfishItems.isRadiant(releasedFish)) {
                    PufferfishCombat.applyPassiveEffect(releasedFish, target, effectSource);
                } else if (poison != null) {
                    poison.apply(target, effectSource, PufferfishCombat.STATUS_EFFECT_DURATION_TICKS);
                }
            }
            var push = target.position().subtract(center);
            if (push.lengthSqr() > 1.0E-5) {
                push = push.normalize().scale(0.85 * strength);
                target.push(push.x, 0.35 * strength, push.z);
                target.hurtMarked = true;
            }
        }
    }
}
