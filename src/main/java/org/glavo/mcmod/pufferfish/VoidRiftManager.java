// Copyright (c) 2026 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;

/// Manages short-lived dragon breath rift clouds spawned by void pufferfish attacks.
@NotNullByDefault
final class VoidRiftManager {
    /// Clouds retain only the attacker's identity, never a world or entity reference.
    @NotNullByDefault
    private record Rift(Vec3 center, UUID owner, long end) {}

    /// Active clouds grouped by server level.
    private static final Map<ServerLevel, List<Rift>> RIFTS = new WeakHashMap<>();

    /// Static rift manager only.
    private VoidRiftManager() {}

    /// Drops active breath clouds belonging to an unloaded server level.
    static void clearLevel(ServerLevel level) {
        RIFTS.remove(level);
    }

    /// Clears all breath clouds on server shutdown.
    static void clearAll() {
        RIFTS.clear();
    }

    /// Starts six pulses without holding a chunk or the attacker's entity alive.
    static void rift(ServerLevel level, Vec3 point, Entity owner) {
        RIFTS.computeIfAbsent(level, ignored -> new ArrayList<>()).add(new Rift(point, owner.getUUID(), level.getGameTime() + 60));
        level.sendParticles(ParticleTypes.DRAGON_BREATH, point.x, point.y + 0.4, point.z, 32, 0.8, 0.2, 0.8, 0.04);
    }

    /// Restricts area damage to living hostile mobs outside the owner's team.
    static boolean hostile(LivingEntity target, @Nullable Entity owner) {
        return PufferfishTargetPredicates.isHostileMob(target, owner)
                && !(target instanceof TamableAnimal pet && pet.isTame());
    }

    /// Ticks clouds only in their originating world and expires them even if their chunk unloads.
    static void clouds(LevelTickEvent.Post event) {
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        @Nullable var clouds = RIFTS.get(level);
        if (clouds == null) return;
        long now = level.getGameTime();
        for (int i = clouds.size() - 1; i >= 0; i--) {
            var cloud = clouds.get(i);
            long left = cloud.end() - now;
            if (left <= 0) clouds.remove(i);
            var point = cloud.center();
            if (left < 0 || left >= 60 || left % 2 != 0 || !level.hasChunkAt(BlockPos.containing(point))) continue;
            level.sendParticles(ParticleTypes.DRAGON_BREATH, point.x, point.y + 0.25, point.z, 8, 1, 0.15, 1, 0.01);
            if (left % 10 != 0) continue;
            @Nullable var owner = level.getEntity(cloud.owner());
            for (var target : level.getEntitiesOfClass(LivingEntity.class, new AABB(point, point).inflate(2.5),
                    e -> hostile(e, owner) && e.distanceToSqr(point) <= 6.25 && !e.getUUID().equals(cloud.owner()))) {
                target.hurt(level.damageSources().dragonBreath(), 2);
            }
        }
        if (clouds.isEmpty()) RIFTS.remove(level);
    }
}
