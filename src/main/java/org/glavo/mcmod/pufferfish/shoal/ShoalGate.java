// Copyright (c) 2026 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish.shoal;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSetSubtitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitlesAnimationPacket;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.portal.DimensionTransition;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.TriState;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.glavo.mcmod.pufferfish.PufferfishBlocks;
import org.glavo.mcmod.pufferfish.PufferfishConduitBlockEntity;
import org.glavo.mcmod.pufferfish.PufferfishItems;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;

/// Temporary shared temple passages and the permanent return arch on the shoal.
@NotNullByDefault
public final class ShoalGate {
    /// Dry landing on the elevated sea cliff overlooking Crown Reef.
    public static final BlockPos LANDING = new BlockPos(0, 146, -48);
    /// Middle of the five-block-wide return opening atop the arrival cliff.
    public static final BlockPos RETURN = new BlockPos(0, 148, -52);
    /// Player-owned origin retained through saving and respawning.
    private static final String ORIGIN = "pufferfish_please:shoal_origin";
    /// Server-thread passages, indexed by level and moon gate center.
    private static final Map<ServerLevel, Map<BlockPos, Passage>> OPEN = new WeakHashMap<>();
    /// Consecutive ticks crouched beside the emergency exit.
    private static final Map<ServerPlayer, Integer> CROUCHING = new WeakHashMap<>();

    /// An opening faces away from its activating conduit.
    @NotNullByDefault
    private record Passage(BlockPos center, Direction outward, long opened) {
        /// Position of the submerged core on the temple axis.
        BlockPos core() {
            return center.below().relative(outward.getOpposite(), 18);
        }

        /// Maps the gate's local plane to the world for any horizontal orientation.
        BlockPos at(int x, int y) {
            return center.relative(outward.getClockWise(), x).above(y);
        }

        /// Counts the cardinal lanterns and diagonal copper seals, including the lower sill.
        int seals(ServerLevel level) {
            int count = 0;
            for (int side = -1; side <= 1; side += 2) {
                if (level.getBlockState(at(6 * side, 0)).is(Blocks.SEA_LANTERN)) count++;
                if (level.getBlockState(at(0, 6 * side)).is(Blocks.SEA_LANTERN)) count++;
                for (int y = -5; y <= 5; y += 10) {
                    if (level.getBlockState(at(5 * side, y)).is(Blocks.WAXED_CUT_COPPER)) count++;
                }
            }
            return count;
        }

        /// Returns the first dry or obstructed block in the water curtain.
        @Nullable BlockPos obstruction(ServerLevel level) {
            for (int x = -2; x <= 2; x++) for (int y = -2; y <= 2; y++) {
                var pos = at(x, y);
                if (!level.isWaterAt(pos) || !level.getBlockState(pos).getCollisionShape(level, pos).isEmpty()) return pos;
            }
            return null;
        }

        /// Leads swimmers from the conduit to the gate, then outlines its rising curtain.
        void illuminate(ServerLevel level, long age) {
            if (!level.hasChunkAt(center)) return;
            if (age < 40) {
                var point = Vec3.atCenterOf(core()).lerp(center.getCenter(), age / 40.0);
                level.sendParticles(ParticleTypes.WAX_ON, point.x, point.y, point.z, 8, .35, .2, .35, .02);
            } else {
                double y = center.getY() + .5 + (age < 60 ? (age - 40) / 5.0 - 2 : 0);
                int x = Math.abs(outward.getStepZ()), z = Math.abs(outward.getStepX());
                level.sendParticles(ParticleTypes.GLOW, center.getX() + .5, y, center.getZ() + .5,
                        10, x * 1.2, age < 60 ? .15 : 1.2, z * 1.2, .01);
            }
        }
    }

    /// All passage state belongs to the logical server.
    private ShoalGate() {}

    /// Removes open passages cached for an unloaded server level.
    public static void clearLevel(ServerLevel level) {
        OPEN.remove(level);
    }

    /// Clears all open passage and crouch recall state on server stop.
    public static void clearAll() {
        OPEN.clear();
        CROUCHING.clear();
    }

    /// Hooks non-consuming pearl use and travel after all levels have finished ticking.
    public static void register(IEventBus modBus) {
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, ShoalGate::usePearl);
        NeoForge.EVENT_BUS.addListener(ShoalGate::tick);
    }

    /// Displays a localized hint without interrupting other players.
    private static void hint(ServerPlayer player, String key) {
        player.displayClientMessage(Component.translatable("message.pufferfish_please.shoal_gate." + key), true);
    }

    /// Checks the actual submerged frame, highlighting missing water before missing frame blocks.
    private static boolean complete(ServerPlayer player, BlockPos core) {
        var level = player.serverLevel();
        if (!level.getBlockState(core).is(PufferfishBlocks.ANCIENT_CONDUIT.get())) return false;
        var frame = new ArrayList<BlockPos>(42);
        if (PufferfishConduitBlockEntity.updateFrame(level, core, frame) && frame.size() == 42) return true;
        boolean wet = PufferfishConduitBlockEntity.isSubmerged(level, core);
        int radius = wet ? 2 : 1;
        for (var pos : BlockPos.betweenClosed(core.offset(-radius, -radius, -radius), core.offset(radius, radius, radius))) {
            if (wet) {
                int x = Math.abs(pos.getX() - core.getX()), y = Math.abs(pos.getY() - core.getY()), z = Math.abs(pos.getZ() - core.getZ());
                if (Math.max(x, Math.max(y, z)) != 2 || x * y * z != 0 || frame.contains(pos)) continue;
            } else if (level.isWaterAt(pos)) continue;
            level.sendParticles(player, wet ? ParticleTypes.WAX_ON : ParticleTypes.BUBBLE_POP, false,
                    pos.getX() + .5, pos.getY() + .5, pos.getZ() + .5, 6, .25, .25, .25, .01);
        }
        if (!wet) hint(player, "submerge");
        else player.displayClientMessage(Component.translatable("message.pufferfish_please.shoal_gate.frame", frame.size()), true);
        return false;
    }

    /// Chooses the nearest facing among valid arches and only renews that particular passage.
    private static void usePearl(PlayerInteractEvent.RightClickBlock event) {
        if (event.isCanceled() || event.getUseItem() == TriState.FALSE || event.getUseBlock() == TriState.FALSE
                || event.getEntity().isSpectator() || !event.getItemStack().is(PufferfishItems.ANCIENT_PEARL.get())
                || event.getLevel().dimension() == PelagicShoal.LEVEL
                || !event.getLevel().getBlockState(event.getPos()).is(PufferfishBlocks.ANCIENT_CONDUIT.get())) return;
        event.setCanceled(true);
        event.setCancellationResult(InteractionResult.sidedSuccess(event.getLevel().isClientSide()));
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        if (player.server.getLevel(PelagicShoal.LEVEL) == null) {
            hint(player, "unavailable");
            return;
        }
        var level = player.serverLevel();
        var core = event.getPos();
        if (!complete(player, core)) return;
        @Nullable Passage best = null;
        @Nullable BlockPos blocked = null;
        double score = -2;
        for (var direction : Direction.Plane.HORIZONTAL) {
            var passage = new Passage(core.above().relative(direction, 18), direction, level.getGameTime());
            if (passage.seals(level) != 8) continue;
            @Nullable var obstacle = passage.obstruction(level);
            if (obstacle != null) {
                blocked = obstacle;
                continue;
            }
            double alignment = player.getLookAngle().dot(Vec3.atLowerCornerOf(direction.getNormal()));
            if (alignment > score) {
                best = passage;
                score = alignment;
            }
        }
        if (best == null) {
            hint(player, blocked == null ? "missing" : "blocked");
            if (blocked != null) level.sendParticles(ParticleTypes.END_ROD, blocked.getX() + .5, blocked.getY() + .5,
                    blocked.getZ() + .5, 24, .3, .3, .3, .01);
            return;
        }
        OPEN.computeIfAbsent(level, ignored -> new HashMap<>()).put(best.center, best);
        level.playSound(null, core, SoundEvents.CONDUIT_ACTIVATE, SoundSource.BLOCKS, 1, 1);
        hint(player, "open");
    }

    /// Expires passages even when their chunks unload. Each player is checked only once per server tick.
    private static void tick(ServerTickEvent.Post event) {
        var server = event.getServer();
        for (var level : server.getAllLevels()) {
            @Nullable var passages = OPEN.get(level);
            long now = level.getGameTime();
            if (passages != null) {
                passages.values().removeIf(gate -> now - gate.opened >= 1200);
                if (passages.isEmpty()) OPEN.remove(level);
                else if (now % 4 == 0) for (var gate : passages.values()) gate.illuminate(level, now - gate.opened);
            }
            if (level.dimension() == PelagicShoal.LEVEL && now % 5 == 0 && level.hasChunkAt(RETURN)) {
                level.sendParticles(ParticleTypes.END_ROD, .5, RETURN.getY() + .5, RETURN.getZ() + .5, 9, 1.15, 1.1, .05, .015);
            }
        }
        for (var player : server.getPlayerList().getPlayers()) checkTravel(player);
    }

    /// Tests a player's feet against the central five-by-five opening.
    private static boolean inCurtain(BlockPos feet, BlockPos center, Direction outward) {
        int dx = feet.getX() - center.getX(), dz = feet.getZ() - center.getZ();
        return Math.abs(dx) <= 2 && Math.abs(dz) <= 2 && Math.abs(feet.getY() - center.getY()) <= 2
                && dx * outward.getStepX() + dz * outward.getStepZ() == 0;
    }

    /// A held pearl points back to the shared island even when the owner has crossed several seas.
    private static void guideHome(ServerPlayer player) {
        if (player.tickCount % 30 != 0 || !player.isHolding(PufferfishItems.ANCIENT_PEARL.get())) return;
        var start = player.getEyePosition().add(0, -.3, 0);
        var toward = RETURN.getCenter().subtract(start);
        if (toward.lengthSqr() < 64) return;
        var step = toward.normalize().scale(.6);
        for (int i = 1; i <= 7; i++) {
            var point = start.add(step.scale(i));
            player.serverLevel().sendParticles(player, ParticleTypes.WAX_ON, false,
                    point.x, point.y, point.z, 2, .045, .045, .045, .01);
        }
    }

    /// Separates normal crossing, unmounted emergency recall and passive repair guidance.
    static void checkTravel(ServerPlayer player) {
        var level = player.serverLevel();
        var feet = player.blockPosition();
        boolean homeward = level.dimension() == PelagicShoal.LEVEL;
        if (!player.isAlive() || player.isSpectator() || player.isChangingDimension()) {
            CROUCHING.remove(player);
            return;
        }
        boolean recalling = homeward && player.isShiftKeyDown() && feet.closerThan(RETURN, 8)
                && !player.isPassenger() && !player.isVehicle();
        if (!recalling) CROUCHING.remove(player);
        if (homeward) {
            guideHome(player);
            boolean inside = inCurtain(feet, RETURN, Direction.SOUTH);
            if (recalling) {
                int ticks = CROUCHING.merge(player, 1, Integer::sum);
                if (ticks % 20 == 1) hint(player, "returning");
                if (ticks >= 60) {
                    CROUCHING.remove(player);
                    returnHome(player);
                    return;
                }
            }
            if (inside && canCross(player)) returnHome(player);
            return;
        }
        if (player.tickCount % 10 == 0 && player.isHolding(PufferfishItems.ANCIENT_PEARL.get())
                && player.pick(player.blockInteractionRange(), 0, false) instanceof BlockHitResult hit
                && hit.getType() == BlockHitResult.Type.BLOCK) complete(player, hit.getBlockPos());
        @Nullable var passages = OPEN.get(level);
        if (passages == null) return;
        for (var gate : passages.values()) {
            if (!inCurtain(feet, gate.center, gate.outward) || !canCross(player)) continue;
            boolean intact = gate.seals(level) == 8 && level.getBlockState(gate.core()).is(PufferfishBlocks.ANCIENT_CONDUIT.get());
            if (!intact || gate.obstruction(level) != null) {
                passages.remove(gate.center);
                hint(player, intact ? "blocked" : "missing");
                return;
            }
            if (!complete(player, gate.core())) {
                passages.remove(gate.center);
                return;
            }
            enter(player, gate);
            return;
        }
    }

    /// Extends the cooldown until the swimmer has left the curtain.
    private static boolean canCross(ServerPlayer player) {
        if (player.isPassenger() || player.isVehicle()) {
            if (player.tickCount % 10 == 0) hint(player, "ride");
            return false;
        }
        if (!player.isOnPortalCooldown()) return true;
        if (player.getPortalCooldown() < 5) player.setPortalCooldown(5);
        return false;
    }

    /// Finds a clear two-block opening, either on safe ground or afloat in open water.
    static @Nullable BlockPos landing(ServerLevel level, BlockPos preferred, boolean allowWater) {
        for (var feet : BlockPos.withinManhattan(preferred, 5, 4, 5)) {
            if (!level.getWorldBorder().isWithinBounds(feet) || level.isOutsideBuildHeight(feet)
                    || level.isOutsideBuildHeight(feet.above())) continue;
            var lower = level.getBlockState(feet);
            var upper = level.getBlockState(feet.above());
            if (!(upper.isAir() || allowWater && upper.is(Blocks.WATER))) continue;
            if (allowWater && lower.is(Blocks.WATER)) return feet.immutable();
            if (!lower.isAir() || !upper.isAir()) continue;
            var floor = feet.below();
            var state = level.getBlockState(floor);
            if (state.isFaceSturdy(level, floor, Direction.UP) && !EntityType.PLAYER.isBlockDangerous(state)) {
                return feet.immutable();
            }
        }
        return null;
    }

    /// Commits the personal return address only after the destination accepts the player.
    private static void enter(ServerPlayer player, Passage gate) {
        @Nullable var shoal = player.server.getLevel(PelagicShoal.LEVEL);
        if (shoal == null) {
            hint(player, "unavailable");
            return;
        }
        var level = player.serverLevel();
        @Nullable var home = landing(level, gate.center.relative(gate.outward.getOpposite(), 3), true);
        @Nullable var shore = landing(shoal, LANDING, false);
        if (home == null || shore == null || !travel(player, shoal, shore, 0)) {
            player.setPortalCooldown(10);
            hint(player, "unsafe");
            return;
        }
        var origin = new CompoundTag();
        origin.putString("Level", level.dimension().location().toString());
        origin.putLong("Gate", gate.center.asLong());
        origin.putLong("Landing", home.asLong());
        origin.putFloat("Yaw", gate.outward.getOpposite().toYRot());
        var data = player.getPersistentData();
        var saved = data.getCompound(Player.PERSISTED_NBT_TAG);
        saved.put(ORIGIN, origin);
        data.put(Player.PERSISTED_NBT_TAG, saved);
        playArrivalCeremony(player, shoal, shore);
        hint(player, "arrival");
    }

    /// Plays the deep-sea harmonic chord and displays a slow-fading title banner upon entering the Shoal.
    private static void playArrivalCeremony(ServerPlayer player, ServerLevel shoal, BlockPos shore) {
        shoal.playSound(null, shore, SoundEvents.CONDUIT_ACTIVATE, SoundSource.AMBIENT, 1.0F, 0.55F);
        shoal.playSound(null, shore, SoundEvents.ELDER_GUARDIAN_AMBIENT, SoundSource.AMBIENT, 0.28F, 0.52F);
        shoal.playSound(null, shore, SoundEvents.BELL_RESONATE, SoundSource.AMBIENT, 0.85F, 0.45F);
        player.connection.send(new ClientboundSetTitlesAnimationPacket(15, 70, 30));
        player.connection.send(new ClientboundSetTitleTextPacket(
                Component.translatable("title.pufferfish_please.pelagic_shoal")));
        player.connection.send(new ClientboundSetSubtitleTextPacket(
                Component.translatable("subtitle.pufferfish_please.pelagic_shoal.arrival")));
    }

    /// Rechecks the original landing even if the temple has disappeared, with a final world-spawn fallback.
    private static void returnHome(ServerPlayer player) {
        var saved = player.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG);
        var origin = saved.getCompound(ORIGIN);
        @Nullable var id = ResourceLocation.tryParse(origin.getString("Level"));
        @Nullable var level = id == null ? null : player.server.getLevel(ResourceKey.create(Registries.DIMENSION, id));
        @Nullable BlockPos pos = null;
        if (level != null && level.dimension() != PelagicShoal.LEVEL && origin.contains("Landing", Tag.TAG_LONG)) {
            pos = landing(level, BlockPos.of(origin.getLong("Landing")), true);
            if (pos == null && origin.contains("Gate", Tag.TAG_LONG)) pos = landing(level, BlockPos.of(origin.getLong("Gate")), true);
        }
        boolean fallback = pos == null;
        if (level == null || pos == null) {
            level = player.server.overworld();
            var spawn = level.getSharedSpawnPos();
            pos = landing(level, spawn, true);
            if (pos == null) pos = landing(level, level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, spawn), true);
        }
        if (pos == null || !travel(player, level, pos, fallback ? 0 : origin.getFloat("Yaw"))) {
            player.setPortalCooldown(10);
            hint(player, "unsafe");
            return;
        }
        saved.remove(ORIGIN);
        if (fallback) hint(player, "fallback");
    }

    /// Transfers through the normal dimension hooks and protects a swimmer returning to deep water.
    private static boolean travel(ServerPlayer player, ServerLevel target, BlockPos pos, float yaw) {
        var transition = new DimensionTransition(target, pos.getBottomCenter(), Vec3.ZERO, yaw, 0,
                DimensionTransition.PLACE_PORTAL_TICKET);
        if (player.changeDimension(transition) == null || player.serverLevel() != target) return false;
        player.setPortalCooldown(12);
        player.setDeltaMovement(Vec3.ZERO);
        player.resetFallDistance();
        player.setAirSupply(player.getMaxAirSupply());
        player.addEffect(new MobEffectInstance(MobEffects.WATER_BREATHING, 400, 0, false, false));
        player.addEffect(new MobEffectInstance(MobEffects.DAMAGE_RESISTANCE, 80, 2, false, false));
        target.playSound(null, pos, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 1, .85F);
        return true;
    }
}
