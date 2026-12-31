// Copyright (c) 2026 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish.umbrella;

import static org.glavo.mcmod.pufferfish.umbrella.PufferfishUmbrellaConfig.*;

import org.glavo.mcmod.pufferfish.PufferfishMaterial;
import org.glavo.mcmod.pufferfish.PufferfishTargetPredicates;
import org.glavo.mcmod.pufferfish.SculkPufferfishBehavior;
import org.glavo.mcmod.pufferfish.weather.PufferfishWeather;
import org.glavo.mcmod.pufferfish.weather.PufferfishWeatherType;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingFallEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/// Common movement prediction and server-only weather and landing effects.
@NotNullByDefault
public final class PufferfishUmbrellaBehavior {
    /// Shared event handlers only.
    private PufferfishUmbrellaBehavior() {}

    /// Installs both logical sides on the game bus.
    static void register() {
        NeoForge.EVENT_BUS.addListener(PufferfishUmbrellaBehavior::tick);
        NeoForge.EVENT_BUS.addListener(PufferfishUmbrellaBehavior::fall);
    }

    /// Checks both hands without giving duplicate canopies a second tick.
    public static boolean hasOpen(LivingEntity holder, PufferfishMaterial material) {
        return matches(holder, holder.getMainHandItem(), material) || matches(holder, holder.getOffhandItem(), material);
    }

    /// Matches an open canopy of one material.
    private static boolean matches(LivingEntity holder, ItemStack stack, PufferfishMaterial material) {
        return stack.getItem() instanceof PufferfishUmbrellaItem item && item.variant.material() == material
                && PufferfishUmbrellaItem.isEffectivelyOpen(holder, stack);
    }

    /// Selects one protective canopy, preferring obsidian plates.
    public static ItemStack shelter(LivingEntity holder) {
        var main = holder.getMainHandItem();
        var off = holder.getOffhandItem();
        if (matches(holder, off, PufferfishMaterial.STURDY)) return off;
        if (PufferfishUmbrellaItem.isEffectivelyOpen(holder, main)) return main;
        return PufferfishUmbrellaItem.isEffectivelyOpen(holder, off) ? off : ItemStack.EMPTY;
    }

    /// Charges wear to the hand that actually blocked the impact.
    public static void block(LivingEntity holder, ItemStack stack) {
        if (stack.isEmpty()) return;
        if (!matches(holder, stack, PufferfishMaterial.STURDY)) {
            stack.hurtAndBreak(1, holder, holder.getMainHandItem() == stack ? EquipmentSlot.MAINHAND : EquipmentSlot.OFFHAND);
        }
        holder.level().playSound(null, holder.blockPosition(), SoundEvents.SHIELD_BLOCK, SoundSource.PLAYERS, 0.7F, 1.6F);
    }

    /// Keeps cats, living fish, teammates and tamed pets out of area attacks.
    static boolean hostileTarget(Player player, LivingEntity target) {
        return PufferfishTargetPredicates.canAreaHarm(target, player)
                && !(target instanceof net.minecraft.world.entity.animal.Pufferfish)
                && !(target instanceof TamableAnimal pet && pet.isTame())
                && (!(target instanceof Player other) || player.canHarmPlayer(other));
    }

    /// Returns the best descent rate, using heavy mode only when no glider is open.
    private static double descent(Player player, ItemStack stack) {
        if (!(stack.getItem() instanceof PufferfishUmbrellaItem item)
                || !PufferfishUmbrellaItem.isEffectivelyOpen(player, stack)) return Double.POSITIVE_INFINITY;
        return switch (item.variant.material()) {
            case HEAVY -> 1.6;
            case GOLDEN, RADIANT, VOID -> 0.12;
            case DIAMOND, NETHERITE, AMETHYST, SCULK -> 0.14;
            default -> 0.16;
        };
    }

    /// Selects a single movement mode across both hands.
    private static double descent(Player player) {
        return Math.min(descent(player, player.getMainHandItem()), descent(player, player.getOffhandItem()));
    }

    /// True when at least one hand has an open canopy that slows a fall instead of accelerating it.
    public static boolean canGlide(Player player) {
        return descent(player) < 1.6;
    }

    /// Applies matching client prediction and server fall protection.
    public static void move(Player player) {
        if (player.isPassenger() || player.isInLava() || player.isFallFlying()
                || player.getAbilities().flying || player.isSpectator()) return;
        if (player.isInWater() && PufferfishUmbrellaSpin.heavy(player)) {
            var forward = player.getLookAngle();
            double headroom = 0.55 - player.getDeltaMovement().dot(forward);
            if (headroom > 0) player.setDeltaMovement(player.getDeltaMovement().add(forward.scale(Math.min(headroom, 0.075))));
            return;
        }
        if (player.onGround() || player.isInWater()) return;
        double rate = descent(player);
        if (!Double.isFinite(rate)) return;
        var velocity = player.getDeltaMovement();
        if (rate == 1.6) {
            player.setDeltaMovement(velocity.x, Math.max(-rate, velocity.y - 0.06), velocity.z);
            return;
        }
        boolean thermal = hasOpen(player, PufferfishMaterial.NETHERITE) && overLava(player);
        if (!thermal && velocity.y >= 0) return;
        player.resetFallDistance();
        boolean spinning = PufferfishUmbrellaItem.isSpinning(player, player.getUseItem());
        if (spinning) rate *= 0.75;
        double vy = thermal ? Math.max(0.10, velocity.y) : Math.max(-rate * value(GLIDE_SPEED), velocity.y);
        var input = new Vec3(player.xxa, 0, player.zza).normalize().yRot(-player.getYRot() * Mth.DEG_TO_RAD);
        double speed = 0.32 * 0.16 / rate;
        var wind = spinning ? Vec3.ZERO : PufferfishWeather.squallWind(player.level());
        double alignment = input.dot(wind);
        if (alignment > 0) speed *= 1.35;
        if (alignment < 0) wind = wind.scale(0.35);
        var next = new Vec3(velocity.x, vy, velocity.z).add(wind);
        if (input.lengthSqr() > 0 && next.dot(input) < speed) {
            next = next.add(input.scale(Math.min(0.025, speed - next.dot(input))));
        }
        player.setDeltaMovement(next);
    }

    /// Solid blocks interrupt a Nether lava updraft.
    private static boolean overLava(Player player) {
        var level = player.level();
        if (level.dimension() != Level.NETHER) return false;
        var pos = player.blockPosition().mutable();
        for (int i = 0; i < 10; i++) {
            pos.move(0, -1, 0);
            var state = level.getBlockState(pos);
            if (state.is(Blocks.LAVA)) return true;
            if (!state.getCollisionShape(level, pos).isEmpty()) break;
        }
        return false;
    }

    /// Handles fall damage before vanilla computes the landing hit.
    public static void fall(LivingFallEvent event) {
        if (!(event.getEntity() instanceof Player player) || player.isPassenger() || player.isFallFlying()
                || player.isSpectator() || player.getAbilities().flying) return;
        double rate = descent(player);
        if (!Double.isFinite(rate)) return;
        if (rate < 1.6) {
            event.setDamageMultiplier(0);
            return;
        }
        if (event.getDistance() <= 2.5F) return;
        event.setDamageMultiplier(event.getDamageMultiplier() * 0.25F);
        if (!(player.level() instanceof ServerLevel level)) return;
        double power = Math.min(16, event.getDistance() * 1.5) * value(SLAM_DAMAGE);
        boolean spinning = PufferfishUmbrellaSpin.heavy(player);
        double radius = spinning ? 4.5 : 3.5;
        if (spinning) power *= 1.2;
        var origin = player.position();
        var umbrellaDamage = PufferfishUmbrellas.damageSource(level, player);
        for (var target : level.getEntitiesOfClass(LivingEntity.class, player.getBoundingBox().inflate(radius),
                e -> hostileTarget(player, e) && e.distanceToSqr(player) <= radius * radius)) {
            if (target.hurt(umbrellaDamage, (float) power)) {
                target.knockback(1.2, origin.x - target.getX(), origin.z - target.getZ());
                target.hurtMarked = true;
            }
        }
        level.playSound(null, player.blockPosition(), SoundEvents.MACE_SMASH_GROUND_HEAVY, SoundSource.PLAYERS, 1, 0.8F);
        level.sendParticles(ParticleTypes.GUST, origin.x, origin.y + 0.2, origin.z, 12, 1.6, 0.1, 1.6, 0.02);
        player.displayClientMessage(Component.translatable("message.pufferfish_please.umbrella.slam"), true);
    }

    /// Ticks movement and each distinct material benefit at most once.
    private static void tick(PlayerTickEvent.Post event) {
        var player = event.getEntity();
        if (!player.level().isClientSide()) UmbrellaChain.tick(player);
        if (player.isSpectator() || !player.isAlive() || shelter(player).isEmpty()) return;
        if (!player.level().isClientSide() || player.isLocalPlayer()) move(player);
        if (!(player.level() instanceof ServerLevel level)) return;
        var pos = player.blockPosition().above();
        PufferfishUmbrellaCombat.sweep(player, level);
        int age = player.tickCount;
        if (hasOpen(player, PufferfishMaterial.SCULK)) {
            player.removeEffect(MobEffects.DARKNESS);
            if (age % 100 == 0) SculkPufferfishBehavior.sonarPulse(level, player.blockPosition(), player, 20);
        }
        if (hasOpen(player, PufferfishMaterial.RADIANT)) {
            @Nullable var vision = player.getEffect(MobEffects.NIGHT_VISION);
            if (vision == null || vision.endsWithin(240)) {
                player.addEffect(new MobEffectInstance(MobEffects.NIGHT_VISION, 300, 0, true, false, false));
            }
            if (age % 5 == 0) level.sendParticles(ParticleTypes.END_ROD, player.getX(), player.getEyeY() + 0.65,
                    player.getZ(), 1, 0.4, 0.08, 0.4, 0.01);
        }
        if (age % 6 != 0 && age % 100 != 0) return;
        boolean rain = level.isRainingAt(pos) || PufferfishWeather.isActive(level, PufferfishWeatherType.PUFFERFISH_RAIN)
                && PufferfishWeather.isSkyExposed(level, pos);
        if (!rain) return;
        if (age % 6 == 0) level.sendParticles(ParticleTypes.SPLASH, player.getX(), player.getEyeY() + 0.65,
                player.getZ(), 5, 0.4, 0.05, 0.4, 0.03);
        if (age % 100 == 0) {
            if (!weatherCopper(level, player, InteractionHand.MAIN_HAND, pos)) {
                weatherCopper(level, player, InteractionHand.OFF_HAND, pos);
            }
        }
    }

    /// Handles one exposed copper canopy per weather roll. Cosmetic lightning cannot ignite the owner or pets.
    private static boolean weatherCopper(ServerLevel level, Player player, InteractionHand hand, BlockPos pos) {
        var stack = player.getItemInHand(hand);
        if (!matches(player, stack, PufferfishMaterial.COPPER)) return false;
        var variant = ((PufferfishUmbrellaItem) stack.getItem()).variant;
        if (variant.waxed()) return false;
        if (level.isThundering() && level.random.nextDouble() < value(LIGHTNING_CHANCE)) {
            @Nullable var bolt = EntityType.LIGHTNING_BOLT.create(level);
            if (bolt != null) {
                bolt.moveTo(player.getX(), player.getEyeY() + 0.65, player.getZ());
                bolt.setVisualOnly(true);
                level.addFreshEntity(bolt);
            }
            new PufferfishUmbrellaState(PufferfishUmbrellaState.of(stack).open(), PufferfishUmbrellaState.CHARGE).store(stack);
            player.displayClientMessage(Component.translatable("message.pufferfish_please.umbrella.charge"), true);
        } else if (variant.oxidation() < 3 && level.random.nextDouble() < 0.01 * PufferfishWeather.oxidationMultiplier(level, pos)) {
            player.setItemInHand(hand, PufferfishUmbrellaItem.copper(stack, variant.copperIndex() + 1));
        }
        return true;
    }
}
