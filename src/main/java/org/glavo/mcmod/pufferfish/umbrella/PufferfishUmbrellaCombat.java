// Copyright (c) 2026 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish.umbrella;

import static org.glavo.mcmod.pufferfish.umbrella.PufferfishUmbrellaBehavior.*;
import static org.glavo.mcmod.pufferfish.umbrella.PufferfishUmbrellaConfig.*;
import static org.glavo.mcmod.pufferfish.umbrella.PufferfishUmbrellaMove.*;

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

/// Authoritative melee, timed gusts and projectile deflection.
@NotNullByDefault
public final class PufferfishUmbrellaCombat {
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
            NEXT_GUST.remove(player);
            GUSTS.remove(player);
        });
        NeoForge.EVENT_BUS.addListener(PufferfishUmbrellaCombat::protect);
        NeoForge.EVENT_BUS.addListener(PufferfishUmbrellaSpin::brace);
        NeoForge.EVENT_BUS.addListener(PufferfishUmbrellaCombat::damage);
        NeoForge.EVENT_BUS.addListener(PufferfishUmbrellaCombat::hit);
        NeoForge.EVENT_BUS.addListener(PufferfishUmbrellaCombat::impact);
    }

    /// Returns whether the server will empower the next charged folded attack.
    public static boolean hasMomentum(Player player) {
        return UmbrellaChain.hasWind(player);
    }

    /// Never let vanilla resolve a primary umbrella attack against a protected companion.
    private static void protect(net.neoforged.neoforge.event.entity.player.AttackEntityEvent event) {
        var player = event.getEntity();
        if (player.getMainHandItem().getItem() instanceof PufferfishUmbrellaItem
                && event.getTarget() instanceof LivingEntity target && !hostileTarget(player, target)) {
            event.setCanceled(true);
        }
    }

    /// Records input before vanilla resolves the hit. Only misses may advance directly from a packet.
    public static void swing(Player player, byte bits) {
        if (!(player.level() instanceof ServerLevel) || !enabled()
                || !player.isAlive() || player.isSpectator() || player.isUsingItem()
                || !(player.getMainHandItem().getItem() instanceof PufferfishUmbrellaItem item)) return;
        UmbrellaChain.of(player).swing(player, item, bits);
    }

    /// Only a sprinting opener or void attack can spend the shared lunge cooldown.
    private static boolean lunging(Player player, PufferfishMaterial material, PufferfishUmbrellaMove move) {
        return player.isSprinting() && material != PufferfishMaterial.HEAVY
                && (move == COMBO_1 || material == PufferfishMaterial.VOID && (move == COMBO_2 || move == COMBO_3))
                && player.level().getGameTime() >= UmbrellaChain.of(player).nextLunge;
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
        if (!(stack.getItem() instanceof PufferfishUmbrellaItem item) || player.level().isClientSide()) return;
        if (!hostileTarget(player, target)) {
            event.setCanceled(true);
            return;
        }
        var move = UmbrellaChain.of(player).select(player, item, false);
        float amount = event.getAmount() * move.multiplier(item.style());
        if (lunging(player, item.variant.material(), move)) amount *= (float) (1 + value(LUNGE_BONUS));
        if (move.finisher() && PufferfishUmbrellaState.of(stack).lightningChargeTicks() > 0) amount += 4;
        event.setAmount(amount);
    }

    /// Only a successful primary hit commits the move, spends momentum and initiates footwork.
    private static void hit(LivingDamageEvent.Post event) {
        if (!enabled() || !event.getSource().is(DamageTypes.PLAYER_ATTACK)
                || !(event.getSource().getDirectEntity() instanceof Player player)
                || !(player.level() instanceof ServerLevel level)
                || event.getNewDamage() + event.getReduction(net.neoforged.neoforge.common.damagesource.DamageContainer.Reduction.ABSORPTION) <= 0) return;
        var stack = player.getMainHandItem();
        if (!(stack.getItem() instanceof PufferfishUmbrellaItem item)) return;
        var target = event.getEntity();
        var chain = UmbrellaChain.of(player);
        var move = chain.select(player, item, false);
        byte bits = chain.takeDirections(player);
        boolean heavy = item.style() == PufferfishUmbrellaStyle.TITAN;
        boolean lunge = lunging(player, item.variant.material(), move);
        chain.advance(player, item, move, bits);
        if (move == LIGHT_POKE) return;
        float damage = (float) player.getAttributeValue(Attributes.ATTACK_DAMAGE);
        int hits = target instanceof Enemy ? 1 : 0;
        switch (move) {
            case OPEN_SWEEP -> {
                repel(player, target, heavy ? 1.4 : 1);
                wave(level, player, target, 2.8, 140, 0, heavy ? 1.4 : 1);
            }
            case COMBO_1, COMBO_2 -> {
                if (heavy && move == COMBO_1) repel(player, target, 0.75);
                if (item.style().sweeps(move)) hits += sweepArc(level, player, stack, target, item.style(), move, damage);
            }
            case COMBO_3, RIPOSTE -> {
                if (heavy) {
                    wave(level, player, target, move == RIPOSTE ? 3.5 : 3, 180, damage * 0.55F, 1.1);
                    repel(player, target, 1.1);
                } else {
                    double extra = item.variant.material() == PufferfishMaterial.RADIANT ? 1.5 : 0;
                    pierce(level, player, stack, target, damage * (move == RIPOSTE ? 0.8F : 0.6F), extra);
                    wave(level, player, target, 2.4, 360, 0, 0.4);
                }
            }
            case AIR_VAULT -> {
                if (!heavy) pierce(level, player, stack, target, damage * 0.6F, 0);
            }
            default -> {}
        }
        if (move != OPEN_SWEEP) {
            sting(stack, player, target);
            element(level, player, stack, item.variant.material(), target, move, hits, lunge);
        }
        PufferfishUmbrellaFootwork.apply(level, player, item, target, chain, move, bits, lunge);
    }

    /// Distributes secondary damage without recursively triggering melee, thorns or additional weapon wear.
    private static int sweepArc(ServerLevel level, Player player, ItemStack stack, LivingEntity first,
                                PufferfishUmbrellaStyle style, PufferfishUmbrellaMove move, float damage) {
        var source = PufferfishUmbrellas.damageSource(level, player);
        int hits = 0;
        boolean right = player.getMainArm() == net.minecraft.world.entity.HumanoidArm.RIGHT;
        float angle = style.reverseCut(move) == right ? 90 : -90;
        var lateral = net.minecraft.world.phys.Vec3.directionFromRotation(0, player.getYRot() + angle);
        for (var mob : PufferfishUmbrellaSpin.enemies(level, player, style.sweepRadius, style.sweepDegrees)) {
            if (mob == first || !mob.hurt(source, damage * style.sweepDamage)) continue;
            hits++;
            mob.knockback(style.sweepKnockback, -lateral.x, -lateral.z);
            mob.hurtMarked = true;
            sting(stack, player, mob);
        }
        return hits;
    }

    /// Pushes nearby enemies without dealing a second hit to the primary target.
    private static void wave(ServerLevel level, Player player, LivingEntity first, double radius,
                             double degrees, float damage, double strength) {
        for (var mob : PufferfishUmbrellaSpin.enemies(level, player, radius, degrees)) {
            if (mob == first) continue;
            if (damage > 0) mob.hurt(PufferfishUmbrellas.damageSource(level, player), damage);
            repel(player, mob, strength);
        }
    }

    /// Continues the actual aim ray from the primary impact to the first solid block.
    private static void pierce(ServerLevel level, Player player, ItemStack stack, LivingEntity first,
                               float damage, double extraReach) {
        var start = player.getEyePosition();
        var aim = start.add(player.getLookAngle().scale(player.entityInteractionRange() + extraReach));
        var end = level.clip(new ClipContext(start, aim, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player)).getLocation();
        var impact = first.getBoundingBox().inflate(0.1).clip(start, end);
        if (impact.isEmpty()) return;
        var source = PufferfishUmbrellas.damageSource(level, player);
        for (var mob : level.getEntitiesOfClass(LivingEntity.class, new AABB(impact.get(), end).inflate(0.1),
                e -> e != first && e instanceof Enemy && hostileTarget(player, e))) {
            if (mob.getBoundingBox().inflate(0.08).clip(impact.get(), end).isPresent() && mob.hurt(source, damage)) {
                sting(stack, player, mob);
            }
        }
    }

    /// Resonance also rewards multi-target sweeps. Other charges are saved for finishers.
    private static void element(ServerLevel level, Player player, ItemStack stack, PufferfishMaterial material,
                                LivingEntity target, PufferfishUmbrellaMove move, int hits, boolean lunge) {
        if (material == PufferfishMaterial.AMETHYST && (move.finisher() || move == COMBO_2 && hits >= 2
                || lunge || move == AIR_VAULT)) {
            AmethystResonance.trigger(level, target.blockPosition(), player);
        }
        if (!move.finisher()) return;
        switch (material) {
            case REDSTONE -> RedstonePufferfishBehavior.staticBurst(level, target.blockPosition(), target);
            case SCULK -> org.glavo.mcmod.pufferfish.SculkPufferfishBehavior.sonarPulse(level, player.blockPosition(), player, 16);
            case COPPER -> {
                if (PufferfishUmbrellaState.of(stack).lightningChargeTicks() > 0) {
                    PufferfishUmbrellaState.CLOSED.store(stack);
                    PufferfishUmbrellaSpin.arc(level, player);
                }
            }
            default -> {}
        }
    }

    /// Applies the skin's poison or radiant effects.
    private static void sting(ItemStack stack, Player player, LivingEntity target) {
        if (!hostileTarget(player, target)) return;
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
        UmbrellaChain.of(player).reset();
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
