// Copyright (c) 2026 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.enchantment.EnchantedItemInUse;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import net.minecraft.tags.FluidTags;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;

public final class PufferfishHeadgear {
    private PufferfishHeadgear() {}

    public static boolean isWearing(LivingEntity entity) {
        return ((entity instanceof Player player && !player.isSpectator())
                || entity.getType() == EntityType.ZOMBIE || entity instanceof IronGolem)
                && PufferfishItems.isPufferfish(entity.getItemBySlot(EquipmentSlot.HEAD));
    }

    /// Reduces blast damage after armor for half-inflated sturdy fish and eligible head-slot wearers.
    public static void reduceBlastDamage(LivingDamageEvent.Pre event) {
        if (!event.getSource().is(net.minecraft.tags.DamageTypeTags.IS_EXPLOSION)) return;
        var target = event.getEntity();
        if (target instanceof org.glavo.mcmod.pufferfish.entity.MaterialPufferfish fish
                && fish.getPuffState() == 1 && fish.kind() == PufferfishMobConfig.Kind.STURDY) {
            event.setNewDamage(event.getNewDamage() * 0.5F);
        } else if (isWearing(target) && target.getItemBySlot(EquipmentSlot.HEAD).is(PufferfishItems.STURDY.get())) {
            event.setNewDamage(event.getNewDamage() * 0.75F);
        }
    }

    public static void breathe(PlayerTickEvent.Post event) {
        breathe(event.getEntity());
    }

    public static void breatheMob(EntityTickEvent.Post event) {
        if (event.getEntity() instanceof Zombie || event.getEntity() instanceof IronGolem) {
            breathe((LivingEntity) event.getEntity());
        }
    }

    /// Refreshes air breathing and the radiant variant's night vision for eligible wearers.
    private static void breathe(LivingEntity wearer) {
        if (wearer.level().isClientSide() || !isWearing(wearer)) return;
        if (wearer.getItemBySlot(EquipmentSlot.HEAD).is(PufferfishItems.RADIANT.get())) {
            wearer.addEffect(new MobEffectInstance(MobEffects.NIGHT_VISION, 300, 0, false, false, true));
        }
        if (!wearer.isEyeInFluid(FluidTags.WATER)) {
            wearer.addEffect(new MobEffectInstance(MobEffects.WATER_BREATHING, 200, 0, false, false, true));
        }
    }

    public static void retaliate(LivingDamageEvent.Post event) {
        var wearer = event.getEntity();
        var source = event.getSource();
        if (!(wearer.level() instanceof ServerLevel level) || !isWearing(wearer)
                || !PufferfishRetaliation.canRetaliate(event)) {
            return;
        }
        int strength = PufferfishRetaliation.thornsLevel(wearer.getItemBySlot(EquipmentSlot.HEAD));
        if (!wearer.hasInfiniteMaterials()) PufferfishDurability.activate(wearer.getItemBySlot(EquipmentSlot.HEAD));
        PufferfishRetaliation.thorns(level, strength,
                new EnchantedItemInUse(wearer.getItemBySlot(EquipmentSlot.HEAD), EquipmentSlot.HEAD, wearer), wearer, source);
    }
}
