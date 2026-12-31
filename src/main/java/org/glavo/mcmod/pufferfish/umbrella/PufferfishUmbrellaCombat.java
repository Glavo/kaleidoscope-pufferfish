// Copyright (c) 2026 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish.umbrella;

import static org.glavo.mcmod.pufferfish.umbrella.PufferfishUmbrellaBehavior.*;
import static org.glavo.mcmod.pufferfish.umbrella.PufferfishUmbrellaConfig.*;

import org.glavo.mcmod.pufferfish.AmethystResonance;
import org.glavo.mcmod.pufferfish.PufferfishEnchantments;
import org.glavo.mcmod.pufferfish.PufferfishMaterial;
import org.glavo.mcmod.pufferfish.PufferfishPoison;
import org.glavo.mcmod.pufferfish.RedstonePufferfishBehavior;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.ProjectileImpactEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.Cat;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.ProjectileDeflection;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;

/// One-shot spear hits, passive canopy deflection and timed opening gusts.
@NotNullByDefault
public final class PufferfishUmbrellaCombat {
    /// Shared across hands so swapping stacks cannot skip a recovery period.
    private static final Map<Player, Long> LUNGES = new WeakHashMap<>();
    /// Folding ends the sweep without resetting its cooldown.
    private static final Map<Player, Long> NEXT_GUST = new WeakHashMap<>();
    /// Each player can have only one opening gust.
    private static final Map<Player, Gust> GUSTS = new WeakHashMap<>();
    /// Marker for reflected projectiles used by friendly-fire checks.
    public static final String REFLECTED = "pufferfish_please:umbrella_reflected";

    /// Tracks targets already affected by one opening.
    @NotNullByDefault
    private record Gust(ItemStack stack, long started, Set<Integer> affected) {}

    /// Static event handlers only.
    private PufferfishUmbrellaCombat() {}

    /// Clears active lunge cooldowns and opening gusts on server stop.
    public static void clearAll() {
        PufferfishUmbrellaItem.clearPresses();
        UmbrellaChain.clear();
        LUNGES.clear();
        GUSTS.clear();
        NEXT_GUST.clear();
    }

    /// Installs melee and defensive hooks.
    static void register() {
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.entity.player.PlayerEvent.PlayerLoggedOutEvent event) -> {
            var player = event.getEntity();
            if (player.level().isClientSide()) return;
            PufferfishUmbrellaItem.forget(player);
            UmbrellaChain.forget(player);
            LUNGES.remove(player);
            NEXT_GUST.remove(player);
            GUSTS.remove(player);
        });
        NeoForge.EVENT_BUS.addListener(PufferfishUmbrellaSpin::brace);
        NeoForge.EVENT_BUS.addListener(PufferfishUmbrellaCombat::damage);
        NeoForge.EVENT_BUS.addListener(PufferfishUmbrellaCombat::hit);
        NeoForge.EVENT_BUS.addListener(PufferfishUmbrellaCombat::impact);
    }

    /// Returns whether the server will empower the next charged folded attack.
    public static boolean hasMomentum(Player player) {
        return UmbrellaChain.hasWind(player);
    }

    /// Tests full-strength sprint attacks before vanilla clears the sprint flag.
    private static boolean lunging(Player player) {
        return player.isSprinting() && player.getAttackStrengthScale(0.5F) >= 0.85F
                && player.level().getGameTime() >= LUNGES.getOrDefault(player, 0L);
    }

    /// Adjusts incoming blasts and thrusts before armor is applied.
    private static void damage(LivingIncomingDamageEvent event) {
        if (!enabled()) return;
        var source = event.getSource();
        var target = event.getEntity();
        if (source.is(DamageTypeTags.IS_EXPLOSION) && hasOpen(target, PufferfishMaterial.STURDY)) {
            @Nullable var origin = source.getSourcePosition();
            if (origin != null && origin.y >= target.getY(0.5)) event.setAmount(event.getAmount() * 0.25F);
        }
        if (!source.is(DamageTypes.PLAYER_ATTACK) || !(source.getDirectEntity() instanceof Player player)) return;
        var stack = player.getMainHandItem();
        if (!(stack.getItem() instanceof PufferfishUmbrellaItem) || PufferfishUmbrellaItem.isEffectivelyOpen(player, stack)) return;
        if (lunging(player)) event.setAmount((float) (event.getAmount() * (1 + value(LUNGE_BONUS))));
        if (PufferfishUmbrellaState.of(stack).lightningChargeTicks() > 0) event.setAmount(event.getAmount() + 4);
    }

    /// Spends cooldown and charge only when a strike actually connects.
    private static void hit(LivingDamageEvent.Post event) {
        if (!enabled() || !event.getSource().is(DamageTypes.PLAYER_ATTACK)
                || !(event.getSource().getDirectEntity() instanceof Player player)
                || !(player.level() instanceof ServerLevel level)
                || event.getNewDamage() + event.getReduction(net.neoforged.neoforge.common.damagesource.DamageContainer.Reduction.ABSORPTION) <= 0) return;
        var stack = player.getMainHandItem();
        if (!(stack.getItem() instanceof PufferfishUmbrellaItem item)) return;
        var target = event.getEntity();
        if (target instanceof Cat) return;
        if (PufferfishUmbrellaItem.isEffectivelyOpen(player, stack)) {
            repel(player, target, 1.1);
            level.playSound(null, target.blockPosition(), SoundEvents.BAT_TAKEOFF, SoundSource.PLAYERS, 1, 0.65F);
            return;
        }
        pierce(level, player, stack, target);
        if (PufferfishUmbrellaState.of(stack).lightningChargeTicks() > 0) {
            PufferfishUmbrellaState.CLOSED.store(stack);
            level.sendParticles(ParticleTypes.ELECTRIC_SPARK, target.getX(), target.getY(0.5), target.getZ(), 24, 0.4, 0.6, 0.4, 0.12);
        }
        boolean lunge = lunging(player);
        if (lunge && item.variant.material() == PufferfishMaterial.VOID) {
            LUNGES.put(player, level.getGameTime() + 40);
            org.glavo.mcmod.pufferfish.VoidPufferfishBehavior.thrust(level, player, target);
        } else if (lunge) {
            LUNGES.put(player, level.getGameTime() + value(LUNGE_COOLDOWN));
            if (player.onGround() || player.isInWater() || player.fallDistance < 1 && !player.isFallFlying() && !player.getAbilities().flying) {
                var step = player.getLookAngle().multiply(1, 0, 1).normalize().scale(0.28);
                if (level.noCollision(player, player.getBoundingBox().expandTowards(step))) {
                    player.push(step.x, 0, step.z);
                    player.hurtMarked = true;
                }
            }
            level.playSound(null, target.blockPosition(), SoundEvents.TRIDENT_HIT, SoundSource.PLAYERS, 1, 1.3F);
        }
        if (item.variant.material() == PufferfishMaterial.AMETHYST && (lunge || player.fallDistance > 0
                && player.getAttackStrengthScale(0.5F) > 0.9F && !player.isSprinting() && !player.isInWater()
                && !player.onGround() && !player.onClimbable() && !player.isPassenger() && !player.hasEffect(MobEffects.BLINDNESS))) {
            AmethystResonance.trigger(level, target.blockPosition(), player);
        }
        sting(stack, player, target);
    }

    /// Continues a charged hit along the actual aim ray, stopping at solid cover and the player's reach.
    private static void pierce(ServerLevel level, Player player, ItemStack stack, LivingEntity first) {
        var start = player.getEyePosition();
        var aim = start.add(player.getLookAngle().scale(player.entityInteractionRange()));
        var end = level.clip(new ClipContext(start, aim, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player)).getLocation();
        var impact = first.getBoundingBox().inflate(0.1).clip(start, end);
        if (impact.isEmpty()) return;
        boolean charged = player.getAttackStrengthScale(0.5F) >= 0.85F;
        var tip = impact.get();
        if (charged) {
            // A separate damage type prevents recursion and spends the lunge and copper charge only once.
            float damage = (float) player.getAttributeValue(Attributes.ATTACK_DAMAGE) * 0.5F;
            var source = PufferfishUmbrellas.damageSource(level, player);
            for (var mob : level.getEntitiesOfClass(LivingEntity.class, new AABB(impact.get(), end).inflate(0.1),
                    e -> e != first && e instanceof Enemy && hostileTarget(player, e))) {
                var hit = mob.getBoundingBox().inflate(0.08).clip(impact.get(), end);
                if (hit.isEmpty() || !mob.hurt(source, damage)) continue;
                sting(stack, player, mob);
                if (start.distanceToSqr(hit.get()) > start.distanceToSqr(tip)) tip = hit.get();
            }
        }
        var grip = start.add(0, -0.24, 0);
        int count = charged ? 8 : 4;
        for (int i = 1; i <= count; i++) {
            var point = grip.lerp(tip, (double) i / count);
            level.sendParticles(ParticleTypes.CRIT, point.x, point.y, point.z, 1, 0.015, 0.015, 0.015, 0.01);
        }
    }

    /// Applies the skin's poison or radiant effects.
    private static void sting(ItemStack stack, Player player, LivingEntity target) {
        if (target instanceof Cat || target instanceof net.minecraft.world.entity.animal.Pufferfish) return;
        if (stack.getItem() instanceof PufferfishUmbrellaItem item && item.variant.material() == PufferfishMaterial.RADIANT) {
            target.addEffect(new MobEffectInstance(MobEffects.WITHER, 80), player);
            target.addEffect(new MobEffectInstance(MobEffects.GLOWING, 100), player);
        } else {
            @Nullable var poison = PufferfishPoison.of(stack);
            if (poison != null) poison.apply(target, player, 100);
        }
    }

    /// Pushes a target away from the center of the canopy.
    static void repel(Player player, LivingEntity target, double strength) {
        target.knockback(strength, player.getX() - target.getX(), player.getZ() - target.getZ());
        target.hurtMarked = true;
    }

    /// Begins a sweep only if the server accepted this parry.
    static boolean open(Player player, ItemStack stack) {
        if (!(player.level() instanceof ServerLevel level)) return false;
        long now = level.getGameTime();
        if (now < NEXT_GUST.getOrDefault(player, 0L)) return false;
        NEXT_GUST.put(player, now + value(PARRY_COOLDOWN));
        GUSTS.put(player, new Gust(stack, now, new HashSet<>()));
        var point = player.getEyePosition().add(player.getLookAngle());
        level.sendParticles(ParticleTypes.GUST, point.x, point.y, point.z, 3, 0.4, 0.2, 0.4, 0.05);
        if (matchesRedstone(stack)) {
            RedstonePufferfishBehavior.staticBurst(level, player.blockPosition(), null);
            for (int i = 0; i <= 3; i++) {
                var pos = net.minecraft.core.BlockPos.containing(player.position().add(player.getLookAngle().scale(i)));
                RedstonePufferfishBehavior.energizeTrack(level, pos);
            }
        }
        sweep(player, level);
        return true;
    }

    /// Prevents a quick reopen from reviving the previous parry window.
    static void close(Player player, ItemStack stack) {
        if (player.level().isClientSide()) return;
        @Nullable var gust = GUSTS.get(player);
        if (gust != null && gust.stack == stack) GUSTS.remove(player);
    }

    /// Identifies the conductive canopy currently being shaken.
    private static boolean matchesRedstone(ItemStack stack) {
        return stack.getItem() instanceof PufferfishUmbrellaItem item && item.variant.material() == PufferfishMaterial.REDSTONE;
    }

    /// Tests the three-dimensional 140-degree cone around the player's aim.
    private static boolean inCone(Player player, Entity entity) {
        var delta = entity.getBoundingBox().getCenter().subtract(player.getBoundingBox().getCenter());
        return delta.lengthSqr() <= 2.8 * 2.8 && player.getLookAngle().dot(delta.normalize()) >= 0.3420201433;
    }

    /// Sweeps newly arrived targets once per opening and never hits allies.
    static void sweep(Player player, ServerLevel level) {
        @Nullable var gust = GUSTS.get(player);
        if (gust == null) return;
        if (level.getGameTime() - gust.started >= value(PARRY_WINDOW)
                || player.getMainHandItem() != gust.stack && player.getOffhandItem() != gust.stack
                || !PufferfishUmbrellaItem.isEffectivelyOpen(player, gust.stack)) {
            GUSTS.remove(player);
            return;
        }
        boolean success = false;
        for (var entity : level.getEntities(player, player.getBoundingBox().inflate(2.8),
                e -> (e instanceof Projectile || e instanceof LivingEntity) && !gust.affected.contains(e.getId())
                        && inCone(player, e) && player.hasLineOfSight(e))) {
            if (entity instanceof Projectile shot) {
                if (shot.getDeltaMovement().dot(player.getBoundingBox().getCenter().subtract(shot.position())) <= 0
                        || !reflect(shot, player, gust.stack)) continue;
            } else if (entity instanceof LivingEntity target && hostileTarget(player, target)) {
                int thorns = PufferfishEnchantments.storedLevel(gust.stack, Enchantments.THORNS);
                var item = (PufferfishUmbrellaItem) gust.stack.getItem();
                repel(player, target, 0.85);
                if (target.hurt(PufferfishUmbrellas.damageSource(level, player), item.variant.material().skinThorns() + thorns)) {
                    sting(gust.stack, player, target);
                }
            } else continue;
            gust.affected.add(entity.getId());
            success = true;
        }
        if (success) UmbrellaChain.of(player).wind(player, false);
        if (success && gust.stack.getItem() instanceof PufferfishUmbrellaItem item
                && item.variant.material() == PufferfishMaterial.AMETHYST) {
            AmethystResonance.trigger(level, player.blockPosition(), player);
        }
    }

    /// Redirects incoming, non-piercing projectiles and transfers their ownership.
    private static boolean reflect(Projectile shot, LivingEntity holder, ItemStack stack) {
        if (shot.getOwner() == holder || shot instanceof AbstractArrow arrow && arrow.getPierceLevel() > 0
                || shot.getDeltaMovement().lengthSqr() < 1.0E-6) return false;
        @Nullable var shooter = shot.getOwner();
        double speed = shot.getDeltaMovement().length();
        if (!shot.deflect(ProjectileDeflection.REVERSE, holder, holder, true)) return false;
        if (shooter != null && shooter.isAlive() && stack.getItem() instanceof PufferfishUmbrellaItem item
                && item.variant.material() == PufferfishMaterial.VOID) {
            shot.setDeltaMovement(shooter.getBoundingBox().getCenter().subtract(shot.position()).normalize().scale(speed));
        }
        shot.hurtMarked = true;
        shot.getPersistentData().putBoolean(REFLECTED, true);
        return true;
    }

    /// A spinning guard covers the full frontal sector. Passive shelter blocks high and descending shots.
    private static void impact(ProjectileImpactEvent event) {
        if (!(event.getRayTraceResult() instanceof EntityHitResult hit)
                || !(hit.getEntity() instanceof LivingEntity holder) || holder.level().isClientSide()) return;
        var shot = event.getProjectile();
        if (shot.getPersistentData().getBoolean(REFLECTED) && shot.getOwner() instanceof Player player
                && !hostileTarget(player, holder)) {
            event.setCanceled(true);
            return;
        }
        var active = holder.getUseItem();
        if (holder instanceof Player player && PufferfishUmbrellaItem.isSpinning(player, active)) {
            var towardsShooter = shot.getDeltaMovement().reverse();
            if (!PufferfishUmbrellaSpin.inFront(player, towardsShooter, 160) || !reflect(shot, holder, active)) return;
            event.setCanceled(true);
            var item = (PufferfishUmbrellaItem) active.getItem();
            UmbrellaChain.of(player).wind(player, false);
            if (item.variant.material() == PufferfishMaterial.AMETHYST && holder.level() instanceof ServerLevel level) {
                AmethystResonance.trigger(level, holder.blockPosition(), holder);
            }
            boolean explosive = shot instanceof net.minecraft.world.entity.projectile.Fireball
                    || shot instanceof net.minecraft.world.entity.projectile.WitherSkull
                    || shot instanceof net.minecraft.world.entity.projectile.FireworkRocketEntity;
            if (item.variant.material() != PufferfishMaterial.STURDY || !explosive) {
                active.hurtAndBreak(1, player, LivingEntity.getSlotForHand(player.getUsedItemHand()));
            }
            holder.level().playSound(null, holder.blockPosition(), SoundEvents.SHIELD_BLOCK, SoundSource.PLAYERS, 0.7F, 1.6F);
            return;
        }
        if (hit.getLocation().y < holder.getY(0.5) && shot.getDeltaMovement().y >= 0) return;
        var stack = shelter(holder);
        if (stack.isEmpty() || !reflect(shot, holder, stack)) return;
        event.setCanceled(true);
        block(holder, stack);
    }
}
