// Copyright (c) 2026 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish;

import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.Cat;
import net.minecraft.world.item.ArmorItem;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import org.glavo.mcmod.pufferfish.entity.MaterialPufferfish;
import org.jetbrains.annotations.NotNullByDefault;

/// Blast protection from sturdy pufferfish and their skins.
@NotNullByDefault
final class PufferfishBlastProtection {
    /// Only damage events apply the protection.
    private PufferfishBlastProtection() {}

    /// Applies shell and equipment reductions to the damage remaining after armor.
    static void reduceDamage(LivingDamageEvent.Pre event) {
        if (!event.getSource().is(DamageTypeTags.IS_EXPLOSION)) return;
        var target = event.getEntity();
        if (target.isSpectator()) return;

        float damage = event.getNewDamage();
        if (target instanceof MaterialPufferfish fish && fish.getPuffState() == 1
                && fish.kind() == PufferfishMobConfig.Kind.STURDY) {
            damage *= 0.5F;
        } else if (target instanceof Cat cat && cat.getBodyArmorItem().getItem() instanceof PufferfishCatArmorItem
                && PufferfishVariant.of(cat.getBodyArmorItem()) == PufferfishVariant.STURDY) {
            damage *= 0.5F;
        } else if (PufferfishHeadgear.isWearing(target) && target.getItemBySlot(EquipmentSlot.HEAD).is(PufferfishItems.STURDY.get())) {
            damage *= 0.75F;
        }
        damage *= 1 - 0.1F * armorPieces(target);
        if (target.getVehicle() instanceof org.glavo.mcmod.pufferfish.entity.PufferfishChariot chariot) {
            damage *= chariot.specs().riderExplosionMultiplier();
        } else if (target.getVehicle() instanceof org.glavo.mcmod.pufferfish.entity.PufferfishBalloon balloon
                && balloon.specs().sturdy()) {
            damage *= 0.5F;
        }
        if (damage != event.getNewDamage()) event.setNewDamage(damage);
    }

    /// Each correctly equipped sturdy skin piece adds ten percentage points of protection.
    private static int armorPieces(LivingEntity wearer) {
        int pieces = 0;
        for (var type : PufferfishArmor.TYPES) {
            var stack = wearer.getItemBySlot(type.getSlot());
            if (stack.getItem() instanceof ArmorItem armor && armor.getType() == type
                    && PufferfishVariant.of(stack) == PufferfishVariant.STURDY) pieces++;
        }
        return pieces;
    }
}
