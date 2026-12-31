// Copyright (c) 2026 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish;

import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundMoveVehiclePacket;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.Cat;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import org.glavo.mcmod.pufferfish.entity.PufferfishBalloon;
import org.glavo.mcmod.pufferfish.entity.PufferfishBoat;
import org.glavo.mcmod.pufferfish.entity.PufferfishChariot;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;

/// Safe foothold anchors, void rescue teleports, and shared blink geometry checks for void relics.
@NotNullByDefault
final class VoidRescueHandler {
    /// Last verified foothold, scoped to its original dimension.
    @NotNullByDefault
    private record Anchor(ResourceKey<Level> dimension, Vec3 position) {}

    /// Weak keys release anchors when the player, cat or vehicle leaves the world.
    private static final Map<Entity, Anchor> ANCHORS = new WeakHashMap<>();
    /// Absolute game time so reconnecting cannot bypass the cooldown.
    private static final String RESCUE_TIME = "pufferfish_please:next_void_rescue";

    /// Static void rescue helpers only.
    private VoidRescueHandler() {}

    /// Clears all cached safe footholds on server shutdown.
    static void clearAll() {
        ANCHORS.clear();
    }

    /// Runs before vanilla void removal, with one anchor sample per second.
    static void tick(EntityTickEvent.Pre event) {
        var entity = event.getEntity();
        if (!(entity.level() instanceof ServerLevel level)) return;
        int bottom = level.getMinBuildHeight();
        if (entity instanceof ItemEntity drop && drop.getY() < bottom - 2 && PufferfishItems.isVoid(drop.getItem())) {
            var destination = fallback(level, drop);
            drop.teleportTo(destination.x, destination.y, destination.z);
            drop.setNoGravity(true);
            stop(drop);
            ring(level, destination);
            return;
        }
        if (!(entity instanceof Player || entity instanceof Cat || entity instanceof PufferfishBoat
                || entity instanceof PufferfishBalloon || entity instanceof PufferfishChariot)
                || entity.isSpectator() || !entity.isAlive()) return;
        // Skip expensive safe-foothold sampling for ordinary unarmored cats and non-void boats.
        if (entity instanceof Cat cat && !PufferfishItems.isVoid(cat.getBodyArmorItem())) return;
        if (entity instanceof PufferfishBoat boat && boat.material() != PufferfishMaterial.VOID) return;
        if (level.getGameTime() % 20 == 0 && entity.onGround() && !entity.isPassenger()
                && safe(level, entity, entity.position())) {
            ANCHORS.put(entity, new Anchor(level.dimension(), entity.position()));
        }
        if (entity.getY() >= bottom - 4) return;
        var root = entity.getRootVehicle();
        if (!VoidPufferfishBehavior.vehicle(root)
                && root.getSelfAndPassengers().noneMatch(e -> e instanceof LivingEntity living && VoidPufferfishBehavior.equipped(living))) {
            return;
        }
        for (var rider : root.getSelfAndPassengers().toList()) {
            if (rider.getPersistentData().getLong(RESCUE_TIME) > level.getGameTime()) return;
        }
        @Nullable var driver = root.getControllingPassenger();
        @Nullable var anchor = driver == null ? null : ANCHORS.get(driver);
        if (anchor == null || anchor.dimension() != level.dimension() || !safe(level, root, anchor.position())) {
            anchor = ANCHORS.get(root);
        }
        var destination = anchor != null && anchor.dimension() == level.dimension() && safe(level, root, anchor.position())
                ? anchor.position() : fallback(level, root);
        teleport(level, root, destination);
        long next = level.getGameTime() + PufferfishCombatConfig.value(PufferfishCombatConfig.VOID_RESCUE_COOLDOWN);
        root.getSelfAndPassengers().forEach(rider -> {
            rider.getPersistentData().putLong(RESCUE_TIME, next);
            if (rider instanceof LivingEntity living) living.addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING, 100));
            if (rider instanceof Player player) {
                player.displayClientMessage(Component.translatable("message.pufferfish_please.void_rescue"), true);
            }
        });
        level.playSound(null, root.blockPosition(), SoundEvents.CHORUS_FRUIT_TELEPORT, SoundSource.PLAYERS, 1, 1);
    }

    /// Searches upward from the fallback height to avoid materializing inside terrain.
    private static Vec3 fallback(ServerLevel level, Entity entity) {
        var point = new Vec3(entity.getX(), level.getMinBuildHeight() + 64, entity.getZ());
        while (point.y < level.getMaxBuildHeight() && !clear(level, entity, point)) point = point.add(0, 1, 0);
        return point;
    }

    /// Validates stable support again at use time in case the terrain has changed.
    static boolean safe(ServerLevel level, Entity entity, Vec3 point) {
        var floor = BlockPos.containing(point.add(0, -0.01, 0));
        if (!level.hasChunkAt(floor)) return false;
        var state = level.getBlockState(floor);
        return state.isFaceSturdy(level, floor, Direction.UP) && !state.is(Blocks.MAGMA_BLOCK)
                && !state.is(Blocks.CACTUS) && !state.is(BlockTags.CAMPFIRES) && clear(level, entity, point);
    }

    /// Includes mounted passengers when checking headroom.
    static boolean clear(ServerLevel level, Entity entity, Vec3 point) {
        return clear(level, entity, point, false);
    }

    /// A charge may pass through enemies but must end at an unoccupied position.
    static boolean clear(ServerLevel level, Entity entity, Vec3 point, boolean sweeping) {
        var box = entity.getBoundingBox().move(point.subtract(entity.position()));
        for (var passenger : entity.getIndirectPassengers()) {
            box = box.minmax(passenger.getBoundingBox().move(point.subtract(entity.position())));
        }
        return level.getWorldBorder().isWithinBounds(box) && level.hasChunkAt(BlockPos.containing(point))
                && (sweeping ? !level.getBlockCollisions(entity, box).iterator().hasNext() : level.noCollision(entity, box))
                && !level.containsAnyLiquid(box)
                && level.getBlockStates(box.deflate(0.001)).noneMatch(s -> s.is(BlockTags.FIRE) || s.is(Blocks.POWDER_SNOW)
                || s.is(Blocks.SWEET_BERRY_BUSH) || s.is(Blocks.WITHER_ROSE));
    }

    /// Clears residual motion on both sides of a server-authoritative teleport.
    static void stop(Entity entity) {
        entity.fallDistance = 0;
        entity.setDeltaMovement(Vec3.ZERO);
        entity.hurtMarked = true;
    }

    /// Moves an entire passenger tree and corrects the controlling client's predicted vehicle position.
    static void teleport(ServerLevel level, Entity entity, Vec3 point) {
        ring(level, entity.position());
        entity.teleportTo(point.x, point.y, point.z);
        entity.getSelfAndPassengers().forEach(VoidRescueHandler::stop);
        if (entity.getControllingPassenger() instanceof ServerPlayer driver) {
            driver.connection.send(new ClientboundMoveVehiclePacket(entity));
        }
        level.playSound(null, entity.blockPosition(), SoundEvents.ENDERMAN_TELEPORT, SoundSource.PLAYERS, 1, 1);
        ring(level, point);
    }

    /// Marks both ends of a blink with an expanding portal ring.
    static void ring(ServerLevel level, Vec3 point) {
        for (int i = 0; i < 12; i++) {
            double angle = Math.PI * i / 6;
            level.sendParticles(i % 2 == 0 ? ParticleTypes.PORTAL : ParticleTypes.REVERSE_PORTAL,
                    point.x + Math.cos(angle), point.y + 0.3, point.z + Math.sin(angle), 2, 0.08, 0.15, 0.08, 0.06);
        }
    }

    /// Leaves a line of short-lived reverse portal particles.
    static void trail(ServerLevel level, Vec3 from, Vec3 to) {
        for (int i = 0; i <= 12; i++) {
            var point = from.lerp(to, i / 12.0);
            level.sendParticles(ParticleTypes.REVERSE_PORTAL, point.x, point.y, point.z, 3, 0.1, 0.1, 0.1, 0.03);
        }
    }

    /// Finds a nearby solid landing one block up or down.
    static @Nullable Vec3 landing(ServerLevel level, Entity entity, Vec3 point) {
        var feet = BlockPos.containing(point);
        for (int dy = 1; dy >= -1; dy--) {
            var candidate = new Vec3(point.x, feet.getY() + dy, point.z);
            if (safe(level, entity, candidate)) return candidate;
        }
        return null;
    }

    /// Keeps a swimming fish in open water without moving it into unloaded terrain.
    static boolean swimmable(ServerLevel level, Entity fish, Vec3 point) {
        var pos = BlockPos.containing(point);
        var box = fish.getBoundingBox().move(point.subtract(fish.position()));
        return level.hasChunkAt(pos) && level.getWorldBorder().isWithinBounds(box)
                && level.isWaterAt(pos) && level.noCollision(fish, box);
    }

    /// Samples sub-block steps so a blink cannot tunnel through a wall or enter an unloaded chunk.
    static Vec3 advance(ServerLevel level, Entity entity, int distance, boolean climb) {
        return advance(level, entity, Vec3.directionFromRotation(0, entity.getYRot()), distance, climb, false);
    }

    /// Samples an umbrella step without crossing a wall or an unsupported ledge.
    static Vec3 umbrellaAdvance(ServerLevel level, Player player, Vec3 direction, double distance) {
        return advance(level, player, direction, distance, false, true);
    }

    /// Vehicle charges can climb, while on-foot steps require support throughout the path.
    private static Vec3 advance(ServerLevel level, Entity entity, Vec3 direction, double distance, boolean climb, boolean grounded) {
        var start = entity.position();
        var end = start;
        for (int i = 1; i <= distance * 4; i++) {
            var point = start.add(direction.scale(i * 0.25));
            if (!clear(level, entity, point, true)) {
                if (!climb || !clear(level, entity, point.add(0, 1, 0), true)) break;
                point = point.add(0, 1, 0);
            }
            if (grounded && !safe(level, entity, point)) break;
            if (clear(level, entity, point)) end = point;
        }
        return end;
    }
}
