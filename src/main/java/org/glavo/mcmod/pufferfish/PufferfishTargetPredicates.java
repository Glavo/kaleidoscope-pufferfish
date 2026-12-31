// Copyright (c) 2026 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.animal.Cat;
import net.minecraft.world.entity.animal.Pufferfish;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.decoration.LeashFenceKnotEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import org.glavo.mcmod.pufferfish.duel.PufferfishDuels;
import org.glavo.mcmod.pufferfish.walking.PufferfishWalking;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;

/// Shared target-filtering predicates preventing friendly fire against cats, pufferfish, owners and tamed pets.
@NotNullByDefault
public final class PufferfishTargetPredicates {
    /// Static predicate utility class only.
    private PufferfishTargetPredicates() {}

    /// Returns whether an entity is an alive non-spectator living target other than a marker armor stand.
    public static boolean isEligibleLiving(Entity target) {
        return target instanceof LivingEntity living
                && living.isAlive()
                && !living.isSpectator()
                && !(living instanceof ArmorStand stand && stand.isMarker());
    }

    /// Returns whether a target must be spared as a cat, non-opponent pufferfish, owner, ally, or protected pet.
    public static boolean isProtectedCompanion(LivingEntity target, @Nullable Entity owner) {
        if (target instanceof Cat) return true;
        if (target instanceof Pufferfish) {
            return owner == null || !PufferfishDuels.areOpponents(owner, target);
        }
        if (owner == null) return false;
        if (target == owner || owner.isAlliedTo(target)) return true;
        if (target instanceof TamableAnimal pet && pet.isTame() && owner.getUUID().equals(pet.getOwnerUUID())) {
            return true;
        }
        if (owner instanceof Pufferfish fish && PufferfishWalking.protects(fish, target)) {
            return true;
        }
        return owner instanceof LeashFenceKnotEntity
                && (target instanceof Player || target instanceof TamableAnimal pet && pet.isTame());
    }

    /// Returns whether area attacks or bursts initiated by owner may harm target.
    public static boolean canAreaHarm(LivingEntity target, @Nullable Entity owner) {
        return isEligibleLiving(target) && !isProtectedCompanion(target, owner);
    }

    /// Returns whether target is an eligible hostile mob outside the owner's protected companions.
    public static boolean isHostileMob(LivingEntity target, @Nullable Entity owner) {
        return target instanceof Enemy && canAreaHarm(target, owner);
    }
}
