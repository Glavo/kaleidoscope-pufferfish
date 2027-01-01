// Copyright (c) 2027 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish;

import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.Cat;
import net.minecraft.world.entity.player.Player;
import net.neoforged.neoforge.common.EffectCure;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import org.glavo.mcmod.pufferfish.entity.PufferfishBalloon;
import org.glavo.mcmod.pufferfish.entity.PufferfishChariot;
import org.glavo.mcmod.pufferfish.umbrella.PufferfishUmbrellaBehavior;
import org.glavo.mcmod.pufferfish.walking.PufferfishWalking;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;

/// Shares one removable night vision effect across all active radiant sources.
@NotNullByDefault
public final class RadiantNightVision {
    /// NeoForge persists instance-specific cures, unlike the identity of the original effect object.
    private static final EffectCure UNEQUIP = EffectCure.get(PufferfishPlease.MODID + ":radiant_unequip");

    /// Access to the ordinary effects that vanilla counts down beneath the radiant effect.
    @NotNullByDefault
    public interface Layer {
        /// Returns the first unexpired effect in the hidden chain.
        @Nullable MobEffectInstance pufferfishPlease$remainingVision();
    }

    /// Static effect management only.
    private RadiantNightVision() {}

    /// Identifies only the infinite effect granted here, including after a save and reload.
    public static boolean owns(MobEffectInstance effect) {
        return effect.is(MobEffects.NIGHT_VISION) && effect.isInfiniteDuration() && effect.getCures().contains(UNEQUIP);
    }

    /// Rechecks riders when a seat or radiant component changes.
    public static void refreshPassenger(Entity passenger) {
        if (passenger instanceof LivingEntity living) refresh(living);
    }

    /// A non-player rider may load without its original vehicle and never receive another dismount.
    public static void onJoin(EntityJoinLevelEvent event) {
        if (!event.getLevel().isClientSide() && event.getEntity() instanceof LivingEntity living
                && !(living instanceof Player) && living.hasEffect(MobEffects.NIGHT_VISION)) {
            refresh(living);
        }
    }

    /// Checks every supported radiant source, pruning detached leashes even when another source is active.
    private static boolean active(LivingEntity wearer) {
        if (wearer instanceof Player player && PufferfishWalking.hasRadiantLeash(player)) return true;
        @Nullable var vehicle = wearer.getVehicle();
        if (vehicle instanceof PufferfishChariot chariot && !(wearer instanceof Cat) && chariot.specs().hasRadiant()) return true;
        if (vehicle instanceof PufferfishBalloon balloon && balloon.specs().radiant()) return true;
        if (wearer.getItemBySlot(EquipmentSlot.HEAD).is(PufferfishItems.RADIANT.get()) && PufferfishHeadgear.isWearing(wearer)) {
            return true;
        }
        return wearer instanceof Player player && !player.isSpectator()
                && PufferfishUmbrellaBehavior.hasOpen(player, PufferfishMaterial.RADIANT);
    }

    /// Apply only on transitions. A potion underneath keeps its original flags and remaining duration.
    public static void refresh(LivingEntity wearer) {
        if (wearer.level().isClientSide()) return;
        @Nullable var current = wearer.getEffect(MobEffects.NIGHT_VISION);
        if (wearer.isAlive() && active(wearer)) {
            if (current != null && current.isInfiniteDuration()) return;
            var vision = new MobEffectInstance(MobEffects.NIGHT_VISION, MobEffectInstance.INFINITE_DURATION,
                    0, false, false, true, current);
            vision.getCures().add(UNEQUIP);
            if (current == null) wearer.addEffect(vision);
            else wearer.forceAddEffect(vision, null);
        } else if (current != null && owns(current)) {
            @Nullable var remaining = ((Layer) current).pufferfishPlease$remainingVision();
            if (remaining != null) wearer.forceAddEffect(remaining, null);
            else wearer.removeEffect(MobEffects.NIGHT_VISION);
        }
    }
}
