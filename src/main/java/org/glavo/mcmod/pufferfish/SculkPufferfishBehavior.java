// Copyright (c) 2026 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.IntConsumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.Cat;
import net.minecraft.world.entity.animal.Pufferfish;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.MobEffectEvent;
import org.glavo.mcmod.pufferfish.entity.MaterialPufferfish;
import org.glavo.mcmod.pufferfish.entity.PufferfishChariot;
import org.glavo.mcmod.pufferfish.weather.PufferfishWeather;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;

/// Server-authoritative sonar, darkness immunity and soul-devouring cultivation mechanics for sculk pufferfish.
@NotNullByDefault
public final class SculkPufferfishBehavior {
    /// Standard through-wall sonar pulse radius in blocks.
    public static final double DEFAULT_SONAR_RADIUS = 20.0;
    /// Gentle underwater sonar radius emitted by sculk skin boats.
    public static final double BOAT_SONAR_RADIUS = 16.0;
    /// Hostile detection radius around placed sculk pufferfish displays.
    public static final double PLACED_TRIGGER_RADIUS = 8.0;
    /// Maximum distance from a dying mob for sculk pufferfish to siphon experience souls.
    public static final double SOUL_DEVOUR_RADIUS = 8.0;
    /// Duration of the glowing sonar highlight in ticks (8 seconds).
    public static final int SONAR_GLOW_TICKS = 160;
    /// Duration of Darkness inflicted by sculk attacks in ticks (4 seconds).
    public static final int DARKNESS_TICKS = 80;
    /// Interval between passive sonar pulses from headgear, boats and placed displays.
    public static final int SONAR_INTERVAL_TICKS = 100;
    /// Chance for sculk hits to inflict brief Darkness on non-cat targets.
    private static final float DARKNESS_CHANCE = 0.35F;
    /// Chance for an unawakened sculk pufferfish to awaken when devouring a soul.
    private static final double AWAKEN_CHANCE = 0.10;
    /// Maximum number of nearby sculk recipients rewarded per mob death.
    private static final int MAX_SOUL_RECIPIENTS = 2;

    /// Static sculk behavior utility class.
    private SculkPufferfishBehavior() {}

    /// Emits a through-wall sonar pulse that highlights nearby enemies with Glowing, sparing cats and pufferfish.
    public static int sonarPulse(ServerLevel level, BlockPos origin, @Nullable Entity source, double radius) {
        var center = origin.getCenter();
        level.playSound(null, origin, SoundEvents.SCULK_CLICKING, SoundSource.PLAYERS, 0.9F, 0.7F);
        emitSonarRing(level, center);
        double radiusSq = radius * radius;
        var box = new AABB(center, center).inflate(radius);
        int marked = 0;
        for (var entity : level.getEntitiesOfClass(LivingEntity.class, box,
                candidate -> candidate instanceof Enemy
                        && candidate.isAlive()
                        && !candidate.isSpectator()
                        && !(candidate instanceof Cat)
                        && !(candidate instanceof Pufferfish)
                        && candidate != source)) {
            if (entity.distanceToSqr(center) > radiusSq) continue;
            entity.addEffect(new MobEffectInstance(MobEffects.GLOWING, SONAR_GLOW_TICKS), source);
            marked++;
        }
        return marked;
    }

    /// Returns whether any alive enemy eligible for sonar marking lies within radius of the origin block.
    public static boolean hasEnemyWithin(ServerLevel level, BlockPos origin, double radius) {
        var center = origin.getCenter();
        double radiusSq = radius * radius;
        var box = new AABB(center, center).inflate(radius);
        for (var entity : level.getEntitiesOfClass(LivingEntity.class, box,
                candidate -> candidate instanceof Enemy
                        && candidate.isAlive()
                        && !candidate.isSpectator()
                        && !(candidate instanceof Cat)
                        && !(candidate instanceof Pufferfish))) {
            if (entity.distanceToSqr(center) <= radiusSq) return true;
        }
        return false;
    }

    /// Returns whether the entity wears a sculk pufferfish headgear or at least two pieces of sculk skin armor.
    public static boolean hasDarknessImmunity(LivingEntity entity) {
        if (org.glavo.mcmod.pufferfish.umbrella.PufferfishUmbrellaBehavior.hasOpen(entity, PufferfishMaterial.SCULK)) return true;
        if (PufferfishHeadgear.isWearing(entity)) {
            @Nullable var head = PufferfishVariant.of(entity.getItemBySlot(EquipmentSlot.HEAD));
            if (head != null && head.material() == PufferfishMaterial.SCULK) return true;
        }
        int sculkArmor = 0;
        for (var type : PufferfishArmor.TYPES) {
            var stack = entity.getItemBySlot(type.getSlot());
            if (stack.getItem() instanceof ArmorItem armor && armor.getType() == type) {
                @Nullable var variant = PufferfishVariant.of(stack);
                if (variant != null && variant.material() == PufferfishMaterial.SCULK) {
                    sculkArmor++;
                    if (sculkArmor >= 2) return true;
                }
            }
        }
        return false;
    }

    /// Blocks Darkness applications for entities protected by sculk headgear or at least two sculk armor pieces.
    public static void blockDarkness(MobEffectEvent.Applicable event) {
        var instance = event.getEffectInstance();
        if (instance != null && instance.is(MobEffects.DARKNESS) && hasDarknessImmunity(event.getEntity())) {
            event.setResult(MobEffectEvent.Applicable.Result.DO_NOT_APPLY);
        }
    }

    /// Rolls brief Darkness using level randomness so weapon poison RNG tests remain deterministic.
    public static void maybeInflictDarkness(LivingEntity target, @Nullable Entity source) {
        if (target instanceof Cat || !(target.level() instanceof ServerLevel server)) return;
        if (server.random.nextFloat() < DARKNESS_CHANCE) {
            target.addEffect(new MobEffectInstance(MobEffects.DARKNESS, DARKNESS_TICKS), source);
        }
    }

    /// Transfers half of a dying mob's base experience as cultivation progress to up to two nearby sculk recipients.
    public static void devourSoul(LivingDeathEvent event) {
        if (event.isCanceled() || !(event.getEntity() instanceof Mob victim) || !(victim.level() instanceof ServerLevel server)) {
            return;
        }
        int exp = victim.getExperienceReward(server, event.getSource().getEntity());
        if (exp <= 0) return;
        int award = Math.max(1, exp / 2);
        var deathPos = victim.position();
        double radiusSq = SOUL_DEVOUR_RADIUS * SOUL_DEVOUR_RADIUS;
        var box = new AABB(deathPos, deathPos).inflate(SOUL_DEVOUR_RADIUS);
        List<SoulCandidate> candidates = new ArrayList<>();

        for (var fish : server.getEntitiesOfClass(MaterialPufferfish.class, box,
                entity -> entity.isAlive() && entity.kind() == PufferfishMobConfig.Kind.SCULK)) {
            double distSq = fish.distanceToSqr(deathPos);
            if (distSq > radiusSq) continue;
            candidates.add(new SoulCandidate(distSq, fish.getBoundingBox().getCenter(), amount -> {
                var stack = fish.fish().copy();
                if (applySoulReward(server, stack, amount, null, fish.blockPosition(), fish.getRandom())) {
                    fish.setFish(stack);
                }
            }));
        }

        for (var player : server.getEntitiesOfClass(Player.class, box,
                entity -> entity.isAlive() && !entity.isSpectator())) {
            double distSq = player.distanceToSqr(deathPos);
            if (distSq > radiusSq) continue;
            @Nullable var slot = findHeldSculkWeaponSlot(player);
            if (slot == null) continue;
            @Nullable var serverPlayer = player instanceof ServerPlayer sp ? sp : null;
            candidates.add(new SoulCandidate(distSq, player.getBoundingBox().getCenter(), amount -> {
                var stack = player.getItemBySlot(slot);
                applySoulReward(server, stack, amount, serverPlayer, player.blockPosition(), player.getRandom());
            }));
        }

        for (var chariot : server.getEntitiesOfClass(PufferfishChariot.class, box, Entity::isAlive)) {
            double distSq = chariot.distanceToSqr(deathPos);
            if (distSq > radiusSq) continue;
            int wheelSlot = chariot.firstSculkWheelSlot();
            if (wheelSlot < 0) continue;
            @Nullable var serverDriver = chariot.getControllingPassenger() instanceof ServerPlayer sp ? sp : null;
            candidates.add(new SoulCandidate(distSq, chariot.getBoundingBox().getCenter(), amount ->
                    chariot.awardSoulToSculkWheel(server, wheelSlot, amount, serverDriver)));
        }

        if (candidates.isEmpty()) return;
        candidates.sort(Comparator.comparingDouble(SoulCandidate::distSq));
        int count = Math.min(MAX_SOUL_RECIPIENTS, candidates.size());
        for (int i = 0; i < count; i++) {
            var candidate = candidates.get(i);
            emitSoulTrail(server, deathPos.add(0.0, victim.getBbHeight() * 0.5, 0.0), candidate.targetPos);
            candidate.grant.accept(award);
        }
    }

    /// Applies Mending repair, soul awakening roll and cultivation XP to a sculk weapon or wheel stack.
    public static boolean applySoulReward(ServerLevel server, ItemStack stack, int baseAward,
                                          @Nullable ServerPlayer owner, BlockPos pos, RandomSource random) {
        if (stack.isEmpty() || baseAward <= 0) return false;
        boolean changed = false;
        if (stack.isDamaged() && PufferfishEnchantments.storedLevel(stack, Enchantments.MENDING) > 0) {
            int repair = Math.min(stack.getDamageValue(), baseAward * 2);
            stack.setDamageValue(stack.getDamageValue() - repair);
            changed = true;
        }
        int awarded = (int) Math.min(Integer.MAX_VALUE,
                Math.round(baseAward * PufferfishWeather.cultivationMultiplier(server)));
        boolean inConduitRange = PufferfishConduitSpawning.isInRange(server, pos);
        @Nullable var current = stack.get(PufferfishPlease.CULTIVATION.get());
        if (current == null) {
            if (stack.getCount() == 1 && PufferfishItems.isWeapon(stack) && random.nextDouble() < AWAKEN_CHANCE) {
                PufferfishDurability.activate(stack);
                var awakened = new PufferfishCultivation(PufferfishLevel.LEVEL_1, random.nextDouble(), 0, 0)
                        .addExperience(awarded);
                if (inConduitRange) awakened = awakened.advanceAtConduit();
                stack.set(PufferfishPlease.CULTIVATION.get(), awakened);
                if (owner != null) PufferfishCultivation.announcePromotion(owner, stack, PufferfishLevel.LEVEL_0);
                changed = true;
            }
        } else {
            var updated = current.addExperience(awarded);
            if (inConduitRange) updated = updated.advanceAtConduit();
            stack.set(PufferfishPlease.CULTIVATION.get(), updated);
            if (owner != null) PufferfishCultivation.announcePromotion(owner, stack, current.level());
            changed = true;
        }
        return changed;
    }

    /// Finds the first sculk weapon slot worn on the head or held in either hand.
    @Nullable
    private static EquipmentSlot findHeldSculkWeaponSlot(Player player) {
        for (var slot : List.of(EquipmentSlot.MAINHAND, EquipmentSlot.OFFHAND, EquipmentSlot.HEAD)) {
            var stack = player.getItemBySlot(slot);
            if (stack.getCount() != 1 || !PufferfishItems.isWeapon(stack)) continue;
            @Nullable var variant = PufferfishVariant.of(stack);
            if (variant != null && variant.material() == PufferfishMaterial.SCULK) {
                return slot;
            }
        }
        return null;
    }

    /// Emits a ring of cyan sculk soul particles around the sonar origin.
    private static void emitSonarRing(ServerLevel level, Vec3 center) {
        for (int i = 0; i < 12; i++) {
            double angle = (Math.PI * 2.0 * i) / 12.0;
            level.sendParticles(ParticleTypes.SCULK_SOUL,
                    center.x + Math.cos(angle) * 1.6, center.y, center.z + Math.sin(angle) * 1.6,
                    1, 0.04, 0.05, 0.04, 0.02);
        }
    }

    /// Emits a sparse trail of sculk soul particles moving from a dying mob toward the siphoning fish.
    private static void emitSoulTrail(ServerLevel level, Vec3 from, Vec3 to) {
        for (int i = 1; i <= 5; i++) {
            double t = i / 6.0;
            level.sendParticles(ParticleTypes.SCULK_SOUL,
                    from.x + (to.x - from.x) * t,
                    from.y + (to.y - from.y) * t,
                    from.z + (to.z - from.z) * t,
                    1, 0.02, 0.02, 0.02, 0.01);
        }
    }

    /// A candidate recipient ranked by squared distance from the dying mob.
    private record SoulCandidate(double distSq, Vec3 targetPos, IntConsumer grant) {}
}
