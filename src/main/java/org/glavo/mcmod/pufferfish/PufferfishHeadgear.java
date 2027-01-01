// Copyright (c) 2026 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.enchantment.EnchantedItemInUse;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import net.minecraft.tags.FluidTags;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;

/// Passive benefits and retaliation for fish in the active head slot.
@NotNullByDefault
public final class PufferfishHeadgear {
    /// Static event handlers only.
    private PufferfishHeadgear() {}

    /// Checks the head slot of a supported wearer.
    public static boolean isWearing(LivingEntity entity) {
        return ((entity instanceof Player player && !player.isSpectator())
                || entity.getType() == EntityType.ZOMBIE || entity instanceof IronGolem)
                && PufferfishItems.isPufferfish(entity.getItemBySlot(EquipmentSlot.HEAD));
    }

    /// Updates the player even after removing the last fish.
    public static void breathe(PlayerTickEvent.Post event) {
        breathe(event.getEntity());
    }

    /// Updates supported non-player wearers.
    public static void breatheMob(EntityTickEvent.Post event) {
        if (event.getEntity().getType() == EntityType.ZOMBIE || event.getEntity() instanceof IronGolem) {
            breathe((LivingEntity) event.getEntity());
        }
    }

    /// Refreshes air breathing, radiant night vision, and sculk darkness immunity or sonar pulses.
    private static void breathe(LivingEntity wearer) {
        if (wearer.level().isClientSide()) return;
        RadiantNightVision.refresh(wearer);
        if (wearer.hasEffect(MobEffects.DARKNESS) && SculkPufferfishBehavior.hasDarknessImmunity(wearer)) {
            wearer.removeEffect(MobEffects.DARKNESS);
        }
        if (!isWearing(wearer)) return;
        var head = wearer.getItemBySlot(EquipmentSlot.HEAD);
        if (head.is(PufferfishItems.SCULK.get())
                && wearer.tickCount % SculkPufferfishBehavior.SONAR_INTERVAL_TICKS == 0
                && wearer.level() instanceof ServerLevel server) {
            SculkPufferfishBehavior.sonarPulse(server, wearer.blockPosition(), wearer, SculkPufferfishBehavior.DEFAULT_SONAR_RADIUS);
        }
        if (!wearer.isEyeInFluid(FluidTags.WATER)) {
            @Nullable var breathing = wearer.getEffect(MobEffects.WATER_BREATHING);
            if (breathing == null || breathing.endsWithin(180)) {
                wearer.addEffect(new MobEffectInstance(MobEffects.WATER_BREATHING, 200, 0, false, false, true));
            }
        }
    }

    /// Applies thorns and equipment wear on eligible hits.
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
