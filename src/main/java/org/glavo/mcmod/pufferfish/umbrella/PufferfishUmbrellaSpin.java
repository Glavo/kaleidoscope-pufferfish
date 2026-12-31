// Copyright (c) 2027 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish.umbrella;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.entity.living.LivingKnockBackEvent;
import org.glavo.mcmod.pufferfish.AmethystResonance;
import org.glavo.mcmod.pufferfish.PufferfishMaterial;
import org.glavo.mcmod.pufferfish.RedstonePufferfishBehavior;
import org.glavo.mcmod.pufferfish.SculkPufferfishBehavior;
import org.jetbrains.annotations.NotNullByDefault;

import static org.glavo.mcmod.pufferfish.umbrella.PufferfishUmbrellaBehavior.hostileTarget;

/// Server-side guard, release and elemental effects of a sustained spin.
@NotNullByDefault
final class PufferfishUmbrellaSpin {
    /// Static combat operations only.
    private PufferfishUmbrellaSpin() {}

    /// A horizontal guard also covers the legs at point-blank range.
    static boolean inFront(Player player, Vec3 offset, double degrees) {
        var direction = offset.multiply(1, 0, 1).normalize();
        return Vec3.directionFromRotation(0, player.getYRot()).dot(direction) >= Math.cos(Math.toRadians(degrees / 2));
    }

    /// Returns true only while bracing with a heavy canopy.
    static boolean heavy(Player player) {
        var stack = player.getUseItem();
        return PufferfishUmbrellaItem.isSpinning(player, stack)
                && stack.getItem() instanceof PufferfishUmbrellaItem item && item.style() == PufferfishUmbrellaStyle.TITAN;
    }

    /// Suppresses frontal knockback while the heavy wielder has a firm stance.
    static void brace(LivingKnockBackEvent event) {
        if (event.getEntity() instanceof Player player && player.onGround() && heavy(player)
                && inFront(player, new Vec3(event.getRatioX(), 0, event.getRatioZ()), 160)) {
            event.setStrength(event.getStrength() * 0.15F);
        }
    }

    /// Returns visible enemies in a horizontal sector, or a full circle for radial attacks.
    static java.util.List<LivingEntity> enemies(ServerLevel level, Player player, double radius, double degrees) {
        return level.getEntitiesOfClass(LivingEntity.class, player.getBoundingBox().inflate(radius),
                e -> e instanceof Enemy && hostileTarget(player, e) && player.distanceToSqr(e) <= radius * radius
                        && (degrees >= 360 || inFront(player, e.position().subtract(player.position()), degrees))
                        && player.hasLineOfSight(e));
    }

    /// Updates a single active hand, with no inventory scans or damage on ordinary guard ticks.
    static void tick(ServerLevel level, Player player, ItemStack stack, PufferfishUmbrellaItem item, int held) {
        if ((held - PufferfishUmbrellaConfig.value(PufferfishUmbrellaConfig.SPIN_HOLD_TICKS)) % 10 == 0) {
            for (var enemy : enemies(level, player, 2.4, 160)) {
                PufferfishUmbrellaCombat.repel(player, enemy, player.isInWater() ? 0.55 : 0.3);
            }
        }
        if (item.variant.material() == PufferfishMaterial.REDSTONE && held % 8 == 0) {
            // Track pulses last ten ticks, so refresh just before they expire.
            for (int i = 1; i <= 3; i++) {
                RedstonePufferfishBehavior.energizeTrack(level, BlockPos.containing(player.position().add(player.getLookAngle().scale(i))));
            }
        }
        if (held == item.style().chargeTicks()) {
            level.playSound(null, player.blockPosition(), SoundEvents.TRIDENT_RETURN, SoundSource.PLAYERS, 0.6F, 1.4F);
            if (item.variant.material() == PufferfishMaterial.AMETHYST) {
                AmethystResonance.trigger(level, player.blockPosition(), player);
            }
        }
        if (held % 20 != 0) return;
        switch (item.variant.material()) {
            case COPPER -> {
                if (PufferfishUmbrellaState.of(stack).lightningChargeTicks() > 0) arc(level, player);
            }
            case SCULK -> SculkPufferfishBehavior.sonarPulse(level, player.blockPosition(), player, 24);
            case RADIANT -> {
                player.removeEffect(MobEffects.BLINDNESS);
                player.removeEffect(MobEffects.DARKNESS);
                for (var enemy : enemies(level, player, 2.8, 360)) {
                    enemy.addEffect(new MobEffectInstance(MobEffects.GLOWING, 60), player);
                    enemy.addEffect(new MobEffectInstance(MobEffects.WITHER, 50), player);
                }
            }
            default -> {}
        }
    }

    /// Discharges into nearby enemies without triggering ordinary melee enchantments.
    static void arc(ServerLevel level, Player player) {
        var source = PufferfishUmbrellas.damageSource(level, player);
        for (var enemy : enemies(level, player, 2.6, 360)) {
            enemy.hurt(source, 1.5F);
        }
        level.sendParticles(ParticleTypes.ELECTRIC_SPARK, player.getX(), player.getY(0.5), player.getZ(),
                18, 1, 0.3, 1, 0.07);
    }

    /// Converts charge to momentum or releases a grounded heavy shockwave once.
    static void release(ServerLevel level, Player player, ItemStack stack, PufferfishUmbrellaItem item, int held) {
        if (item.style() != PufferfishUmbrellaStyle.TITAN) {
            if (item.variant.material() == PufferfishMaterial.VOID) UmbrellaChain.of(player).wind(player, false);
            else if (held >= item.style().chargeTicks()) UmbrellaChain.of(player).wind(player, true);
            return;
        }
        if (held < item.style().chargeTicks() || !player.onGround() || player.isInWater() || player.isPassenger()) return;
        // A main-hand umbrella already has the open-stance multiplier in its attribute.
        float base = player.getMainHandItem() == stack ? (float) player.getAttributeValue(Attributes.ATTACK_DAMAGE) / 0.60F
                : (float) item.baseDamage(stack);
        var source = PufferfishUmbrellas.damageSource(level, player);
        for (var enemy : enemies(level, player, 3.2, 150)) {
            if (enemy.hurt(source, base * 0.85F)) PufferfishUmbrellaCombat.repel(player, enemy, 1.45);
        }
        if (player.getMainHandItem() == stack) {
            UmbrellaActionPayload.send(player, item.style(), PufferfishUmbrellaMove.OPEN_SWEEP, (byte) 0, true);
        }
        level.playSound(null, player.blockPosition(), SoundEvents.MACE_SMASH_GROUND_HEAVY, SoundSource.PLAYERS, 1, 0.9F);
        level.sendParticles(ParticleTypes.GUST, player.getX(), player.getY(0.5), player.getZ(), 8, 1, 0.2, 1, 0.08);
        stack.hurtAndBreak(2, player, player.getMainHandItem() == stack ? EquipmentSlot.MAINHAND : EquipmentSlot.OFFHAND);
    }
}
