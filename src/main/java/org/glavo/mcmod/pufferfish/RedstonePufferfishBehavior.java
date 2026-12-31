// Copyright (c) 2026 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish;

import java.util.HashMap;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.Cat;
import net.minecraft.world.entity.animal.Pufferfish;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.PoweredRailBlock;
import net.minecraft.world.level.block.RedstoneLampBlock;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;

/// Server-authoritative redstone signal, comparator, pulse and rail-charging mechanics for redstone pufferfish.
@NotNullByDefault
public final class RedstonePufferfishBehavior {
    /// Dust particle color matching redstone wire glow.
    public static final DustParticleOptions REDSTONE_DUST = new DustParticleOptions(new Vector3f(1.0F, 0.15F, 0.08F), 1.0F);
    /// Active 20-tick skin pressure pulses keyed by server level and block position.
    private static final Map<ServerLevel, Map<BlockPos, Long>> SKIN_PULSES = new WeakHashMap<>();
    /// Temporarily powered rails and redstone lamps energized by passing redstone chariot wheels.
    private static final Map<ServerLevel, Map<BlockPos, Long>> TRACK_PULSES = new WeakHashMap<>();

    /// Drops cached skin and track pulse entries for an unloaded server level.
    public static void clearLevel(ServerLevel level) {
        SKIN_PULSES.remove(level);
        TRACK_PULSES.remove(level);
    }

    /// Clears all cached redstone pulse tables on server stop.
    public static void clearAll() {
        SKIN_PULSES.clear();
        TRACK_PULSES.clear();
    }

    /// Static redstone helper class.
    private RedstonePufferfishBehavior() {}

    /// Computes comparator analog signal output for a fish on a processing table (15, 11, 7, or 3).
    public static int comparatorSignal(ItemStack stack) {
        if (!stack.is(PufferfishItems.REDSTONE.get())) return 0;
        return Math.max(0, 15 - PufferfishDurability.deflationStage(stack) * 4);
    }

    /// Computes proximity signal emitted by a placed redstone pufferfish (0, 7, or 15).
    public static int proximityPower(ServerLevel level, BlockPos pos) {
        var box = new AABB(pos).inflate(4.0);
        var center = pos.getCenter();
        double nearestSq = Double.POSITIVE_INFINITY;
        for (var living : level.getEntitiesOfClass(LivingEntity.class, box,
                entity -> entity.isAlive() && !entity.isSpectator()
                        && !(entity instanceof Cat) && !(entity instanceof Pufferfish))) {
            nearestSq = Math.min(nearestSq, living.distanceToSqr(center));
        }
        if (nearestSq <= 2.0 * 2.0) return 15;
        if (nearestSq <= 4.0 * 4.0) return 7;
        return 0;
    }

    /// Triggers a 20-tick power-15 pulse from a stepped-on redstone pufferfish skin.
    public static void pulseSkin(Level level, BlockPos pos) {
        if (!(level instanceof ServerLevel server)) return;
        var immutable = pos.immutable();
        var pulses = SKIN_PULSES.computeIfAbsent(server, ignored -> new HashMap<>());
        boolean already = pulses.containsKey(immutable);
        pulses.put(immutable, server.getGameTime() + 20L);
        if (!already) {
            notifyAround(server, immutable);
        }
        server.sendParticles(REDSTONE_DUST, immutable.getX() + 0.5, immutable.getY() + 0.2, immutable.getZ() + 0.5,
                4, 0.25, 0.08, 0.25, 0.02);
    }

    /// Returns the active pulse strength for a redstone skin block at the supplied position.
    public static int skinPower(BlockGetter getter, BlockPos pos) {
        if (!(getter instanceof ServerLevel server)) return 0;
        @Nullable var pulses = SKIN_PULSES.get(server);
        if (pulses == null) return 0;
        @Nullable Long expiry = pulses.get(pos);
        return expiry != null && expiry > server.getGameTime() ? 15 : 0;
    }

    /// Emits redstone static sparks, light knockback, and brief neighbor updates when redstone gear retaliates.
    public static void staticBurst(ServerLevel server, BlockPos origin, @Nullable LivingEntity attacker) {
        server.sendParticles(REDSTONE_DUST, origin.getX() + 0.5, origin.getY() + 0.8, origin.getZ() + 0.5,
                10, 0.45, 0.35, 0.45, 0.05);
        if (attacker != null && !(attacker instanceof Cat) && !(attacker instanceof Pufferfish)) {
            var dir = attacker.position().subtract(origin.getCenter()).multiply(1.0, 0.0, 1.0);
            if (dir.lengthSqr() > 1.0E-5) {
                var impulse = dir.normalize().scale(0.32);
                attacker.push(impulse.x, 0.12, impulse.z);
                attacker.hurtMarked = true;
            }
        }
    }

    /// Briefly powers rails and redstone lamps directly beneath a fast-moving redstone chariot.
    public static void energizeTrack(ServerLevel server, BlockPos center) {
        long expiry = server.getGameTime() + 10L;
        var map = TRACK_PULSES.computeIfAbsent(server, ignored -> new HashMap<>());
        server.sendParticles(REDSTONE_DUST, center.getX() + 0.5, center.getY() + 0.25, center.getZ() + 0.5,
                3, 0.35, 0.1, 0.35, 0.02);
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                for (int dy = -1; dy <= 0; dy++) {
                    var pos = center.offset(dx, dy, dz);
                    var state = server.getBlockState(pos);
                    var immutable = pos.immutable();
                    if (state.is(Blocks.POWERED_RAIL)) {
                        if (!state.getValue(PoweredRailBlock.POWERED)) {
                            var powered = state.setValue(PoweredRailBlock.POWERED, true);
                            // Write through the chunk section or skip neighbor self-clear so the temporary pulse stays lit.
                            var chunk = server.getChunkAt(immutable);
                            var section = chunk.getSection(chunk.getSectionIndex(immutable.getY()));
                            section.setBlockState(immutable.getX() & 15, immutable.getY() & 15, immutable.getZ() & 15, powered);
                            chunk.setUnsaved(true);
                            server.sendBlockUpdated(immutable, state, powered, 2);
                            map.put(immutable, expiry);
                        } else if (map.containsKey(immutable)) {
                            map.put(immutable, expiry);
                        }
                    } else if (state.is(Blocks.REDSTONE_LAMP)) {
                        if (!state.getValue(RedstoneLampBlock.LIT)) {
                            var lit = state.setValue(RedstoneLampBlock.LIT, true);
                            var chunk = server.getChunkAt(immutable);
                            var section = chunk.getSection(chunk.getSectionIndex(immutable.getY()));
                            section.setBlockState(immutable.getX() & 15, immutable.getY() & 15, immutable.getZ() & 15, lit);
                            chunk.setUnsaved(true);
                            server.sendBlockUpdated(immutable, state, lit, 2);
                            server.getChunkSource().getLightEngine().checkBlock(immutable);
                            map.put(immutable, expiry);
                        } else if (map.containsKey(immutable)) {
                            map.put(immutable, expiry);
                        }
                    }
                }
            }
        }
    }

    /// Expires temporary skin and track pulses once their active window ends.
    public static void tick(ServerTickEvent.Post event) {
        for (var level : event.getServer().getAllLevels()) {
            long now = level.getGameTime();
            @Nullable var skinMap = SKIN_PULSES.get(level);
            if (skinMap != null && !skinMap.isEmpty()) {
                var iter = skinMap.entrySet().iterator();
                while (iter.hasNext()) {
                    var entry = iter.next();
                    if (entry.getValue() <= now) {
                        var pos = entry.getKey();
                        iter.remove();
                        if (!level.hasChunkAt(pos)) continue;
                        notifyAround(level, pos);
                    }
                }
            }
            @Nullable var trackMap = TRACK_PULSES.get(level);
            if (trackMap != null && !trackMap.isEmpty()) {
                var iter = trackMap.entrySet().iterator();
                while (iter.hasNext()) {
                    var entry = iter.next();
                    if (entry.getValue() <= now) {
                        var pos = entry.getKey();
                        iter.remove();
                        if (!level.hasChunkAt(pos)) continue;
                        var state = level.getBlockState(pos);
                        if (state.is(Blocks.POWERED_RAIL) && state.getValue(PoweredRailBlock.POWERED)
                                && !level.hasNeighborSignal(pos)) {
                            level.setBlock(pos, state.setValue(PoweredRailBlock.POWERED, false), 3);
                        } else if (state.is(Blocks.REDSTONE_LAMP) && state.getValue(RedstoneLampBlock.LIT)
                                && !level.hasNeighborSignal(pos)) {
                            level.setBlock(pos, state.setValue(RedstoneLampBlock.LIT, false), 3);
                        }
                    }
                }
            }
        }
    }

    /// Notifies the block itself and all cardinal neighbors of redstone state changes.
    private static void notifyAround(Level level, BlockPos pos) {
        var block = level.getBlockState(pos).getBlock();
        level.updateNeighborsAt(pos, block);
        for (var dir : Direction.values()) {
            level.updateNeighborsAt(pos.relative(dir), block);
        }
    }
}
