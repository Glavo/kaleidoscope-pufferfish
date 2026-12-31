// Copyright (c) 2026 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.glavo.mcmod.pufferfish.AmethystResonance;
import org.glavo.mcmod.pufferfish.PufferfishAwakening;
import org.glavo.mcmod.pufferfish.PufferfishChanneling;
import org.glavo.mcmod.pufferfish.PufferfishChariotConfig;
import org.glavo.mcmod.pufferfish.PufferfishChariots;
import org.glavo.mcmod.pufferfish.PufferfishCombat;
import org.glavo.mcmod.pufferfish.PufferfishEnchantments;
import org.glavo.mcmod.pufferfish.PufferfishItems;
import org.glavo.mcmod.pufferfish.PufferfishTargetPredicates;
import org.glavo.mcmod.pufferfish.PufferfishWindBurst;
import org.glavo.mcmod.pufferfish.SculkPufferfishBehavior;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;

/// Ramming impacts, heavy-wheel landing shockwaves, and crushable block destruction for pufferfish chariots.
@NotNullByDefault
final class ChariotCombat {
    /// Per-target ramming hit cooldown in ticks.
    static final int RAM_COOLDOWN_TICKS = 15;
    /// Minimum horizontal speed (blocks/tick) required to ram entities.
    static final double RAM_SPEED_THRESHOLD = 0.22;
    /// Minimum horizontal speed (blocks/tick) required to crush weak tagged blocks.
    static final double CRUSH_SPEED_THRESHOLD = 0.25;

    /// Static chariot combat helper class only.
    private ChariotCombat() {}

    /// Triggers heavy-wheel landing shockwaves and Wind Burst rebounds when falling from height.
    static void handleLanding(PufferfishChariot chariot, ServerLevel server, float distance) {
        var specs = chariot.specs();
        if (specs.heavyCount() >= 2 && distance > 2.5F) {
            float damageScale = PufferfishChariotConfig.value(PufferfishChariotConfig.RAM_DAMAGE_MULTIPLIER).floatValue();
            float heavyRatio = (float) specs.heavyCount() / PufferfishChariot.WHEEL_COUNT;
            var heavyWheel = chariot.firstMatchingWheel(ChariotSpecs::isHeavyWheel);
            float bonus = heavyWheel.isEmpty() ? 0.0F : PufferfishCombat.smashBonus(heavyWheel, distance) * heavyRatio * damageScale;
            var sound = distance > 5.0F ? SoundEvents.MACE_SMASH_GROUND_HEAVY : SoundEvents.MACE_SMASH_GROUND;
            server.playSound(null, chariot.getX(), chariot.getY(), chariot.getZ(), sound, chariot.getSoundSource(), 1.0F, 1.0F);
            server.levelEvent(2013, chariot.getOnPos(), 750);
            var driver = chariot.getControllingPassenger();
            var source = chariot.ramDamageSource(server, driver);
            double radius = 3.5;
            for (var nearby : server.getEntitiesOfClass(LivingEntity.class, chariot.getBoundingBox().inflate(radius),
                    entity -> isValidCombatTarget(chariot, entity, driver) && chariot.distanceToSqr(entity) <= radius * radius)) {
                var dir = nearby.position().subtract(chariot.position());
                double strength = (radius - dir.length()) * 0.7 * (distance > 5.0F ? 2.0 : 1.0)
                        * (1.0 - nearby.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE));
                if (bonus > 0.0F) {
                    nearby.hurt(source, bonus);
                }
                if (strength > 0.0 && dir.horizontalDistanceSqr() > 1.0E-6) {
                    var impulse = dir.multiply(1.0, 0.0, 1.0).normalize().scale(strength);
                    nearby.push(impulse.x, 0.55, impulse.z);
                    if (nearby instanceof ServerPlayer pushed) {
                        pushed.connection.send(new ClientboundSetEntityMotionPacket(pushed));
                    }
                }
            }
        }

        // Check for Wind Burst enchanted heavy wheels on drops above two blocks.
        if (distance > 2.0F) {
            for (int i = 0; i < PufferfishChariot.WHEEL_COUNT; i++) {
                var stack = chariot.wheelRaw(i);
                if (!ChariotSpecs.isHeavyWheel(stack)) continue;
                int rank = PufferfishEnchantments.storedLevel(stack, Enchantments.WIND_BURST);
                if (rank > 0) {
                    PufferfishWindBurst.burst(chariot, stack, chariot.position());
                    double rebound = 0.52 + 0.08 * Math.min(rank, 3);
                    chariot.setDeltaMovement(chariot.getDeltaMovement().x,
                            Math.max(chariot.getDeltaMovement().y, rebound), chariot.getDeltaMovement().z);
                    chariot.hasImpulse = true;
                    chariot.hurtMarked = true;
                    break;
                }
            }
        }
    }

    /// Rams valid living entities inside the expanded chariot hitbox when moving fast enough.
    static void ramEntities(PufferfishChariot chariot, ServerLevel server, double horizSpeed) {
        var specs = chariot.specs();
        var driver = chariot.getControllingPassenger();
        var targets = server.getEntitiesOfClass(LivingEntity.class, chariot.getBoundingBox().inflate(0.25, 0.1, 0.25),
                entity -> isValidCombatTarget(chariot, entity, driver) && !chariot.isOnRamCooldown(entity));
        if (targets.isEmpty()) return;

        double t = Mth.clamp((horizSpeed - RAM_SPEED_THRESHOLD) / (0.55 - RAM_SPEED_THRESHOLD), 0.0, 1.0);
        double speedFactor = Mth.lerp(t, 0.65, 1.45);
        double damageMult = PufferfishChariotConfig.value(PufferfishChariotConfig.RAM_DAMAGE_MULTIPLIER);
        float damage = (float) ((specs.avgRamDamage() * speedFactor + specs.avgDensityBonus()) * damageMult);
        var source = chariot.ramDamageSource(server, driver);
        var channelingWheel = chariot.firstMatchingWheel(stack -> PufferfishEnchantments.storedLevel(stack, Enchantments.CHANNELING) > 0);
        double knockbackBase = 0.45 + 0.18 * specs.heavyCount() + 0.45 * specs.maxPunchLevel();
        double rad = chariot.getYRot() * Mth.DEG_TO_RAD;
        var forward = new Vec3(-Math.sin(rad), 0.0, Math.cos(rad));

        for (var target : targets) {
            chariot.ramCooldowns.put(target.getUUID(), chariot.tickCount + RAM_COOLDOWN_TICKS);
            int wearSlot = chariot.nextOccupiedSlot();
            var wearStack = wearSlot >= 0 ? chariot.wheel(wearSlot) : ItemStack.EMPTY;
            Entity effectOwner = driver != null ? driver : chariot;
            boolean hurt = !wearStack.isEmpty()
                    ? PufferfishAwakening.track(wearStack, effectOwner, target, source, () -> target.hurt(source, damage))
                    : target.hurt(source, damage);
            if (!hurt) continue;

            if (wearSlot >= 0 && !ItemStack.isSameItemSameComponents(wearStack, chariot.wheelRaw(wearSlot))) {
                // Save awakening granted during the ramming hit.
                chariot.storeWheelData(wearSlot, wearStack);
            }

            if (specs.hasRadiant()) {
                target.addEffect(new MobEffectInstance(MobEffects.WITHER, PufferfishCombat.STATUS_EFFECT_DURATION_TICKS), effectOwner);
                PufferfishCombat.applyRadiantGlow(target, effectOwner);
            } else if (specs.strongestPoison() != null) {
                specs.strongestPoison().apply(target, effectOwner, PufferfishCombat.STATUS_EFFECT_DURATION_TICKS);
            }

            double resist = Math.max(0.0, 1.0 - target.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE));
            if (resist > 0.0) {
                var pushDir = target.position().subtract(chariot.position()).multiply(1.0, 0.0, 1.0);
                if (pushDir.lengthSqr() < 1.0E-5) pushDir = forward;
                var push = pushDir.normalize().scale(knockbackBase * speedFactor * resist);
                target.push(push.x, 0.22 * resist, push.z);
                if (target instanceof ServerPlayer pushed) {
                    pushed.connection.send(new ClientboundSetEntityMotionPacket(pushed));
                }
            }

            if (!channelingWheel.isEmpty()) {
                PufferfishChanneling.hitEntity(chariot, driver, channelingWheel, target);
            }
            if (!chariot.firstMatchingWheel(stack -> stack.is(PufferfishItems.AMETHYST.get())).isEmpty()) {
                AmethystResonance.trigger(server, chariot.blockPosition(), effectOwner);
            }
            if (chariot.firstSculkWheelSlot() >= 0) {
                SculkPufferfishBehavior.sonarPulse(
                        server, chariot.blockPosition(), effectOwner, SculkPufferfishBehavior.DEFAULT_SONAR_RADIUS);
            }
            if (wearSlot >= 0) {
                chariot.damageWheel(server, wearSlot);
            }
        }
    }

    /// Crushes tagged decorative blocks ahead of the chariot when reinforced wheels travel fast.
    static void crushWeakBlocks(PufferfishChariot chariot, ServerLevel server) {
        if (!PufferfishChariotConfig.value(PufferfishChariotConfig.CRUSH_WEAK_BLOCKS)
                || !chariot.specs().canCrushWeakBlocks()) return;
        if (!(chariot.getControllingPassenger() instanceof Player driver) || !driver.mayBuild()) return;
        boolean allowLeaves = PufferfishChariotConfig.value(PufferfishChariotConfig.CRUSH_LEAVES);
        double rad = chariot.getYRot() * Mth.DEG_TO_RAD;
        var forward = new Vec3(-Math.sin(rad), 0.0, Math.cos(rad));
        var box = chariot.getBoundingBox().deflate(0.15, 0.0, 0.15).move(forward.scale(0.55));
        int minX = Mth.floor(box.minX);
        int maxX = Mth.floor(box.maxX);
        int minY = Mth.floor(chariot.getY());
        int maxY = Mth.floor(chariot.getY() + 1.0);
        int minZ = Mth.floor(box.minZ);
        int maxZ = Mth.floor(box.maxZ);
        var pos = new BlockPos.MutableBlockPos();
        for (int x = minX; x <= maxX; x++) {
            for (int y = minY; y <= maxY; y++) {
                for (int z = minZ; z <= maxZ; z++) {
                    pos.set(x, y, z);
                    BlockState state = server.getBlockState(pos);
                    if (state.isAir() || state.hasBlockEntity() || !state.is(PufferfishChariots.CRUSHABLE_BLOCKS)) continue;
                    if (!allowLeaves && state.is(BlockTags.LEAVES)) continue;
                    if (!server.mayInteract(driver, pos)) continue;
                    server.destroyBlock(pos, true, driver);
                }
            }
        }
    }

    /// Returns whether the target entity may be damaged or repelled by chariot combat.
    private static boolean isValidCombatTarget(PufferfishChariot chariot, LivingEntity entity, @Nullable LivingEntity driver) {
        return entity.getVehicle() != chariot
                && PufferfishTargetPredicates.canAreaHarm(entity, driver);
    }
}
