// Copyright (c) 2026 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish;

import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.animal.Cat;
import net.minecraft.world.entity.animal.Pufferfish;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.neoforged.neoforge.common.Tags;
import net.neoforged.neoforge.event.entity.ProjectileImpactEvent;
import org.glavo.mcmod.pufferfish.duel.PufferfishDuels;
import org.glavo.mcmod.pufferfish.entity.MaterialPufferfish;
import org.glavo.mcmod.pufferfish.entity.PufferfishChariot;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;

/// Combat hits, projectile dodges, duel sidesteps, shield repels, umbrella thrusts, chariot charges, and display blinks.
@NotNullByDefault
final class VoidCombatActions {
    /// Shared evasive cooldown for projectile dodges and duel sidesteps.
    private static final Map<LivingEntity, Long> NEXT_DODGE = new WeakHashMap<>();

    /// Static void combat actions only.
    private VoidCombatActions() {}

    /// Clears dodge cooldown entries on server shutdown.
    static void clearAll() {
        NEXT_DODGE.clear();
    }

    /// Applies a direct hit bonus only to melee and flail strikes. Throws retain their normal trajectory and return.
    static void hit(ItemStack stack, LivingEntity target, Entity owner, boolean thrown) {
        if (!PufferfishItems.isVoid(stack) || VoidPufferfishBehavior.exhausted(stack)
                || !(target.level() instanceof ServerLevel level)
                || target instanceof Cat || target instanceof Pufferfish || target == owner || target.isAlliedTo(owner)
                || target instanceof TamableAnimal pet && pet.isTame()) return;
        VoidRiftManager.rift(level, target.position(), owner);
        if (!thrown && target.isAlive()) {
            if (!target.getType().is(Tags.EntityTypes.BOSSES)) {
                target.addEffect(new MobEffectInstance(MobEffects.LEVITATION, 30), owner);
            }
            // A successful weapon strike just started its invulnerability window.
            int remaining = target.invulnerableTime;
            target.invulnerableTime = 0;
            try {
                target.hurt(level.damageSources().indirectMagic(owner, owner), 1.5F);
            } finally {
                target.invulnerableTime = remaining;
            }
        }
    }

    /// Relocates a display to a supported air block, preserving all fish components.
    static void blinkDisplay(ServerLevel level, Player player, BlockPos origin, BlockState state, ItemStack fish) {
        @Nullable BlockPos destination = null;
        int candidates = 0;
        var moved = state.setValue(PlacedPufferfishBlock.WATERLOGGED, false);
        for (var pos : BlockPos.betweenClosed(origin.offset(-3, -3, -3), origin.offset(3, 3, 3))) {
            if (pos.distSqr(origin) > 9 || level.isOutsideBuildHeight(pos) || !level.hasChunkAt(pos)
                    || !level.isEmptyBlock(pos) || !level.mayInteract(player, pos)
                    || !level.getBlockState(pos.below()).isFaceSturdy(level, pos.below(), Direction.UP)
                    || !level.isUnobstructed(moved, pos, CollisionContext.empty())) continue;
            if (level.random.nextInt(++candidates) == 0) destination = pos.immutable();
        }
        if (destination == null || !level.setBlock(destination, moved, 2)) return;
        if (!(level.getBlockEntity(destination) instanceof PlacedPufferfishBlockEntity display)
                || !level.removeBlock(origin, false)) {
            level.removeBlock(destination, false);
            return;
        }
        display.setFish(fish);
        level.updateNeighborsAt(destination, moved.getBlock());
        VoidRescueHandler.trail(level, origin.getCenter(), destination.getCenter());
        level.playSound(null, destination, SoundEvents.ENDERMAN_TELEPORT, SoundSource.BLOCKS, 1, 1);
    }

    /// Avoids a projectile only after a valid, unobstructed destination has been found.
    static void dodge(ProjectileImpactEvent event) {
        if (!(event.getRayTraceResult() instanceof EntityHitResult hit) || !(hit.getEntity() instanceof LivingEntity target)
                || !(target.level() instanceof ServerLevel level) || target.isPassenger() || target.isSpectator()) return;
        boolean fish = target instanceof MaterialPufferfish live
                && VoidPufferfishBehavior.activeFish(live.fish()) && !PufferfishDuels.isDueling(live);
        if (!fish && !(target instanceof Player player && VoidPufferfishBehavior.armored(player))) return;
        if (level.getGameTime() < NEXT_DODGE.getOrDefault(target, 0L)
                || target.getRandom().nextFloat() >= (fish ? 0.55F : 0.25F)) return;
        for (int i = 0; i < 16; i++) {
            double angle = target.getRandom().nextDouble() * Math.PI * 2;
            var point = target.position().add(Math.sin(angle) * 3, 0, Math.cos(angle) * 3);
            if (fish) {
                if (!VoidRescueHandler.swimmable(level, target, point)) continue;
            } else {
                @Nullable var landing = VoidRescueHandler.landing(level, target, point);
                if (landing == null) continue;
                point = landing;
            }
            VoidRescueHandler.teleport(level, target, point);
            NEXT_DODGE.put(target, level.getGameTime() + (fish ? 40 : 120));
            event.setCanceled(true);
            return;
        }
    }

    /// Occasionally sidesteps an opponent without crossing a sumo boundary.
    static void sidestep(ServerLevel level, Pufferfish fish, Entity opponent, Vec3 center, double radius) {
        if (!VoidPufferfishBehavior.activeFish(PufferfishData.stored(fish)) || !fish.isAlive()
                || level.getGameTime() < NEXT_DODGE.getOrDefault(fish, 0L) || fish.getRandom().nextInt(4) != 0) return;
        var delta = fish.position().subtract(opponent.position());
        var side = new Vec3(delta.z, 0, -delta.x).normalize().scale(fish.getRandom().nextBoolean() ? 1.25 : -1.25);
        var point = fish.position().add(side);
        if (point.subtract(center).horizontalDistance() < radius && VoidRescueHandler.swimmable(level, fish, point)) {
            VoidRescueHandler.teleport(level, fish, point);
            NEXT_DODGE.put(fish, level.getGameTime() + 30);
        }
    }

    /// Rejoins a handler before vanilla can break an overstretched lead.
    static void follow(ServerLevel level, Pufferfish fish, Player player) {
        if (player.level() != level || fish.level() != level) return;
        if (fish.distanceToSqr(player) <= 7.5 * 7.5 || !VoidPufferfishBehavior.activeFish(PufferfishData.stored(fish))) return;
        var behind = Vec3.directionFromRotation(0, player.getYRot()).scale(-1.5);
        for (int i = 0; i < 8; i++) {
            var point = player.position().add(0, 1.1, 0).add(behind.yRot((float) (i * Math.PI / 4)));
            if (VoidRescueHandler.clear(level, fish, point) || VoidRescueHandler.swimmable(level, fish, point)) {
                VoidRescueHandler.teleport(level, fish, point);
                return;
            }
        }
    }

    /// Sends a close attacker away from the shield and leaves a retaliatory rift.
    static void repel(ServerLevel level, LivingEntity defender, LivingEntity attacker) {
        if (attacker instanceof Cat || attacker.isPassenger() || attacker.distanceToSqr(defender) > 16
                || attacker.isAlliedTo(defender)) return;
        var direction = attacker.position().subtract(defender.position()).multiply(1, 0, 1).normalize();
        var point = attacker.position().add(direction.scale(2.5));
        @Nullable var destination = VoidRescueHandler.landing(level, attacker, point);
        if (destination != null) VoidRescueHandler.teleport(level, attacker, destination);
        VoidRiftManager.rift(level, attacker.position(), defender);
    }

    /// Blinks along the attack line. The original strike already damaged its target.
    static void thrust(ServerLevel level, Player player, LivingEntity struck) {
        if (player.isPassenger()) return;
        var start = player.position();
        var end = VoidRescueHandler.umbrellaAdvance(level, player, Vec3.directionFromRotation(0, player.getYRot()), 6);
        if (start.equals(end)) return;
        @Nullable LivingEntity first = null;
        double closest = Double.POSITIVE_INFINITY;
        var from = start.add(0, player.getBbHeight() * 0.5, 0);
        var to = end.add(0, player.getBbHeight() * 0.5, 0);
        for (var mob : level.getEntitiesOfClass(LivingEntity.class, new AABB(from, to).inflate(1),
                e -> e != struck && VoidRiftManager.hostile(e, player))) {
            var box = mob.getBoundingBox().inflate(0.35);
            if (!box.contains(from) && box.clip(from, to).isEmpty()) continue;
            double distance = mob.distanceToSqr(start);
            if (distance < closest) {
                closest = distance;
                first = mob;
            }
        }
        if (first != null) first.hurt(org.glavo.mcmod.pufferfish.umbrella.PufferfishUmbrellas.damageSource(level, player), 6);
        VoidRescueHandler.trail(level, from, to);
        VoidRescueHandler.teleport(level, player, end);
        VoidRiftManager.rift(level, end, player);
    }

    /// Moves a boosted chariot past low obstacles and rams hostile mobs along the swept path.
    static void charge(ServerLevel level, PufferfishChariot chariot) {
        var start = chariot.position();
        var end = VoidRescueHandler.advance(level, chariot, 5, true);
        if (start.equals(end)) return;
        @Nullable var driver = chariot.getControllingPassenger();
        var source = chariot.ramDamageSource(level, driver);
        var path = chariot.getBoundingBox().expandTowards(end.subtract(start));
        for (var mob : level.getEntitiesOfClass(LivingEntity.class, path, e -> VoidRiftManager.hostile(e, driver))) {
            if (mob.getBoundingBox().inflate(chariot.getBbWidth() * 0.5).clip(start, end).isPresent()) {
                mob.hurt(source, (float) chariot.specs().avgRamDamage());
            }
        }
        VoidRescueHandler.trail(level, start, end);
        VoidRescueHandler.teleport(level, chariot, end);
    }
}
