// Copyright (c) 2026 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Cat;
import net.minecraft.world.entity.animal.Pufferfish;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.decoration.LeashFenceKnotEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.glavo.mcmod.pufferfish.entity.MaterialPufferfish;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;
import org.joml.Vector3f;

/// Server-authoritative sonic shockwave and capped chain-resonance mechanics for amethyst pufferfish.
@NotNullByDefault
public final class AmethystResonance {
    /// Maximum number of relay hops after the initial pulse (0 -> 1 -> 2 -> 3).
    public static final int MAX_HOPS = 3;
    /// Delay in ticks between consecutive chain-resonance hops.
    public static final long RELAY_DELAY_TICKS = 4L;
    /// Cooldown in ticks preventing rapid re-trigger loops from the same source or position.
    public static final long COOLDOWN_TICKS = 15L;
    /// Shockwave damage and knockback radius in blocks.
    public static final double BLAST_RADIUS = 3.5;
    /// Chain-resonance scan radius in blocks.
    public static final int SCAN_RADIUS = 6;
    /// Magic/sonic splash damage applied to non-allied living targets.
    public static final float SPLASH_DAMAGE = 2.0F;
    /// Horizontal knockback impulse applied by the sonic pulse.
    public static final double KNOCKBACK = 0.45;
    /// Lavender dust particles forming the expanding crystalline ring.
    public static final DustParticleOptions AMETHYST_DUST = new DustParticleOptions(new Vector3f(0.75F, 0.45F, 0.96F), 1.1F);
    /// Ascending harmonic pitch sequence across initial pulse and relay hops.
    private static final float @Unmodifiable [] PITCHES = {1.0F, 1.2F, 1.45F, 1.7F};

    /// Per-level cooldown expiry timestamps keyed by block position.
    private static final Map<ServerLevel, Map<BlockPos, Long>> POS_COOLDOWNS = new WeakHashMap<>();
    /// Per-level cooldown expiry timestamps keyed by initiating entity UUID.
    private static final Map<ServerLevel, Map<UUID, Long>> ENTITY_COOLDOWNS = new WeakHashMap<>();
    /// Per-level queue of scheduled chain-resonance relays.
    private static final Map<ServerLevel, List<PendingResonance>> QUEUE = new WeakHashMap<>();

    /// Static resonance utility class.
    private AmethystResonance() {}

    /// Drops scheduled relays and cooldown tables for an unloaded server level.
    public static void clearLevel(ServerLevel level) {
        POS_COOLDOWNS.remove(level);
        ENTITY_COOLDOWNS.remove(level);
        QUEUE.remove(level);
    }

    /// Clears all resonance queues and cooldown maps on server stop.
    public static void clearAll() {
        POS_COOLDOWNS.clear();
        ENTITY_COOLDOWNS.clear();
        QUEUE.clear();
    }

    /// Triggers an amethyst sonic resonance starting at hop 0 with a fresh visited set.
    public static boolean trigger(ServerLevel level, BlockPos origin, @Nullable Entity source) {
        return trigger(level, origin, source, 0, new HashSet<>(), null);
    }

    /// Triggers a sonic resonance and records pulse counts into the returned tracker for callers that inspect chains.
    public static ChainTracker triggerTracked(ServerLevel level, BlockPos origin, @Nullable Entity source) {
        var tracker = new ChainTracker();
        trigger(level, origin, source, 0, new HashSet<>(), tracker);
        return tracker;
    }

    /// Triggers a sonic pulse and schedules up to three delayed chain-resonance hops.
    public static boolean trigger(ServerLevel level, BlockPos origin, @Nullable Entity source, int hop, Set<BlockPos> visited) {
        return trigger(level, origin, source, hop, visited, null);
    }

    /// Triggers a sonic pulse with optional per-chain diagnostics tracking.
    private static boolean trigger(ServerLevel level, BlockPos origin, @Nullable Entity source,
                                   int hop, Set<BlockPos> visited, @Nullable ChainTracker tracker) {
        if (hop > MAX_HOPS) return false;
        var immutableOrigin = origin.immutable();
        long now = level.getGameTime();
        @Nullable var owner = resolveOwner(source);
        var posCooldowns = POS_COOLDOWNS.computeIfAbsent(level, ignored -> new HashMap<>());
        @Nullable Long posExpiry = posCooldowns.get(immutableOrigin);
        if (posExpiry != null && posExpiry > now) return false;
        if (visited.contains(immutableOrigin)) return false;

        if (hop == 0 && owner != null) {
            var entityCooldowns = ENTITY_COOLDOWNS.computeIfAbsent(level, ignored -> new HashMap<>());
            @Nullable Long entityExpiry = entityCooldowns.get(owner.getUUID());
            if (entityExpiry != null && entityExpiry > now) return false;
            entityCooldowns.put(owner.getUUID(), now + COOLDOWN_TICKS);
        }

        if (tracker != null) {
            tracker.record(hop);
        }

        posCooldowns.put(immutableOrigin, now + COOLDOWN_TICKS);
        visited.add(immutableOrigin);

        var center = immutableOrigin.getCenter();
        float pitch = PITCHES[Math.min(Math.max(hop, 0), PITCHES.length - 1)];
        level.playSound(null, immutableOrigin, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.BLOCKS, 1.0F, pitch);
        emitRingParticles(level, center);
        applyShockwave(level, center, owner);
        scanAndRelay(level, immutableOrigin, owner, hop, now, visited, tracker);
        return true;
    }

    /// Processes scheduled chain relays and prunes expired cooldown records.
    public static void tick(ServerTickEvent.Post event) {
        for (var level : event.getServer().getAllLevels()) {
            long now = level.getGameTime();
            @Nullable var posMap = POS_COOLDOWNS.get(level);
            if (posMap != null) posMap.values().removeIf(expiry -> expiry <= now);
            @Nullable var entityMap = ENTITY_COOLDOWNS.get(level);
            if (entityMap != null) entityMap.values().removeIf(expiry -> expiry <= now);

            @Nullable var queue = QUEUE.get(level);
            if (queue == null || queue.isEmpty()) continue;
            List<PendingResonance> ready = new ArrayList<>();
            var iter = queue.iterator();
            while (iter.hasNext()) {
                var pending = iter.next();
                if (pending.executeAt <= now) {
                    ready.add(pending);
                    iter.remove();
                }
            }
            for (var pending : ready) {
                @Nullable Entity source = pending.sourceId == null ? null : level.getEntity(pending.sourceId);
                trigger(level, pending.origin, source, pending.hop, pending.visited, pending.tracker);
            }
        }
    }

    /// Checks whether a block position holds a placed amethyst pufferfish or amethyst pufferfish lamp.
    public static boolean isAmethystNode(ServerLevel level, BlockPos pos) {
        return isAmethystNode(level, pos, level.getBlockState(pos));
    }

    /// Checks whether a block position with an already fetched state holds an amethyst display or lamp.
    public static boolean isAmethystNode(ServerLevel level, BlockPos pos, BlockState state) {
        if (PufferfishLamps.isLamp(state.getBlock()) && PufferfishLamps.fish(state.getBlock()).is(PufferfishItems.AMETHYST.get())) {
            return true;
        }
        return state.is(PufferfishBlocks.PLACED_FISH.get())
                && level.getBlockEntity(pos) instanceof PlacedPufferfishBlockEntity entity
                && entity.fish().is(PufferfishItems.AMETHYST.get());
    }

    /// Resolves projectiles back to their owning entity so players and pets stay shielded from their own pulse.
    @Nullable
    private static Entity resolveOwner(@Nullable Entity source) {
        if (source instanceof Projectile projectile && projectile.getOwner() != null) {
            return projectile.getOwner();
        }
        return source;
    }

    /// Emits a horizontal ring of lavender dust and end-rod sparkles around the resonance center.
    private static void emitRingParticles(ServerLevel level, net.minecraft.world.phys.Vec3 center) {
        for (int i = 0; i < 12; i++) {
            double angle = (Math.PI * 2.0 * i) / 12.0;
            double x = center.x + Math.cos(angle) * 1.4;
            double z = center.z + Math.sin(angle) * 1.4;
            level.sendParticles(AMETHYST_DUST, x, center.y, z, 1, 0.05, 0.05, 0.05, 0.01);
            if (i % 2 == 0) {
                level.sendParticles(ParticleTypes.END_ROD, x, center.y, z, 1, 0.04, 0.08, 0.04, 0.02);
            }
        }
    }

    /// Deals sonic splash damage and horizontal knockback to nearby valid non-allied targets.
    private static void applyShockwave(ServerLevel level, net.minecraft.world.phys.Vec3 center, @Nullable Entity owner) {
        var box = new AABB(center, center).inflate(BLAST_RADIUS);
        var source = owner == null ? level.damageSources().magic() : level.damageSources().indirectMagic(owner, owner);
        double radiusSq = BLAST_RADIUS * BLAST_RADIUS;
        for (var target : level.getEntitiesOfClass(LivingEntity.class, box, entity -> isValidTarget(entity, owner))) {
            if (target.distanceToSqr(center) > radiusSq) continue;
            target.hurt(source, SPLASH_DAMAGE);
            double resist = Math.max(0.0, 1.0 - target.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE));
            if (resist <= 0.0) continue;
            var dir = target.position().subtract(center).multiply(1.0, 0.0, 1.0);
            if (dir.lengthSqr() <= 1.0E-5) continue;
            var impulse = dir.normalize().scale(KNOCKBACK * resist);
            target.push(impulse.x, 0.14 * resist, impulse.z);
            target.hurtMarked = true;
            if (target instanceof ServerPlayer pushed) {
                pushed.connection.send(new ClientboundSetEntityMotionPacket(pushed));
            }
        }
    }

    /// Scans nearby amethyst blocks, displays, lamps and living amethyst fish for sympathetic chime and relay hops.
    private static void scanAndRelay(ServerLevel level, BlockPos origin, @Nullable Entity owner,
                                     int hop, long now, Set<BlockPos> visited, @Nullable ChainTracker tracker) {
        int crystalEchoes = 0;
        int radiusSq = SCAN_RADIUS * SCAN_RADIUS;
        @Nullable var queue = hop < MAX_HOPS ? QUEUE.computeIfAbsent(level, ignored -> new ArrayList<>()) : null;
        var scheduled = new HashSet<BlockPos>();
        var cursor = new BlockPos.MutableBlockPos();
        for (int dx = -SCAN_RADIUS; dx <= SCAN_RADIUS; dx++) {
            for (int dy = -SCAN_RADIUS; dy <= SCAN_RADIUS; dy++) {
                for (int dz = -SCAN_RADIUS; dz <= SCAN_RADIUS; dz++) {
                    int distSq = dx * dx + dy * dy + dz * dz;
                    if (distSq == 0 || distSq > radiusSq) continue;
                    cursor.set(origin.getX() + dx, origin.getY() + dy, origin.getZ() + dz);
                    if (!level.hasChunkAt(cursor)) continue;
                    var state = level.getBlockState(cursor);
                    if (crystalEchoes < 2 && (state.is(Blocks.AMETHYST_BLOCK) || state.is(Blocks.BUDDING_AMETHYST))) {
                        level.playSound(null, cursor.getX() + 0.5, cursor.getY() + 0.5, cursor.getZ() + 0.5,
                                SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.BLOCKS, 0.55F, 1.1F + crystalEchoes * 0.2F);
                        crystalEchoes++;
                    }
                    if (queue != null && isAmethystNode(level, cursor, state)) {
                        var candidate = cursor.immutable();
                        if (!visited.contains(candidate) && scheduled.add(candidate) && !isAlreadyQueued(queue, candidate)) {
                            queue.add(new PendingResonance(now + RELAY_DELAY_TICKS, candidate,
                                    owner == null ? null : owner.getUUID(), hop + 1, visited, tracker));
                        }
                    }
                }
            }
        }
        if (queue == null) return;
        var scanBox = new AABB(origin).inflate(SCAN_RADIUS);
        for (var fish : level.getEntitiesOfClass(MaterialPufferfish.class, scanBox,
                entity -> entity.isAlive() && entity != owner && entity.kind() == PufferfishMobConfig.Kind.AMETHYST)) {
            if (fish.blockPosition().distSqr(origin) > radiusSq) continue;
            var candidate = fish.blockPosition().immutable();
            if (!visited.contains(candidate) && scheduled.add(candidate) && !isAlreadyQueued(queue, candidate)) {
                queue.add(new PendingResonance(now + RELAY_DELAY_TICKS, candidate,
                        owner == null ? fish.getUUID() : owner.getUUID(), hop + 1, visited, tracker));
            }
        }
    }

    /// Checks whether a position is already waiting in the current relay queue.
    private static boolean isAlreadyQueued(List<PendingResonance> queue, BlockPos pos) {
        for (var pending : queue) {
            if (pending.origin.equals(pos)) return true;
        }
        return false;
    }

    /// Excludes cats, pufferfish, spectators, marker stands, initiating owners, allies and owned pets.
    private static boolean isValidTarget(LivingEntity entity, @Nullable Entity owner) {
        if (!entity.isAlive() || entity.isSpectator()) return false;
        if (entity instanceof Cat) return false;
        if (entity instanceof Pufferfish) {
            return owner != null && org.glavo.mcmod.pufferfish.duel.PufferfishDuels.areOpponents(owner, entity);
        }
        if (entity instanceof ArmorStand stand && stand.isMarker()) return false;
        if (owner != null) {
            if (entity == owner || owner.isAlliedTo(entity)) return false;
            if (entity instanceof TamableAnimal pet && pet.isTame() && owner.getUUID().equals(pet.getOwnerUUID())) return false;
            if (owner instanceof Pufferfish fish
                    && org.glavo.mcmod.pufferfish.walking.PufferfishWalking.protects(fish, entity)) {
                return false;
            }
            if (owner instanceof LeashFenceKnotEntity
                    && (entity instanceof Player || entity instanceof TamableAnimal pet && pet.isTame())) {
                return false;
            }
        }
        return true;
    }

    /// A delayed chain-resonance relay sharing its root pulse's visited set.
    private record PendingResonance(long executeAt, BlockPos origin, @Nullable UUID sourceId,
                                    int hop, Set<BlockPos> visited, @Nullable ChainTracker tracker) {}

    /// Per-chain pulse counter isolating concurrent test and gameplay chains.
    public static final class ChainTracker {
        /// Total pulses executed in this chain.
        private int triggers;
        /// Deepest hop reached in this chain.
        private int maxHop;

        /// Records a pulse at the given hop depth.
        private void record(int hop) {
            triggers++;
            maxHop = Math.max(maxHop, hop);
        }

        /// Returns the total number of pulses executed in this chain.
        public int triggers() {
            return triggers;
        }

        /// Returns the deepest hop depth reached in this chain.
        public int maxHop() {
            return maxHop;
        }
    }
}
