// Copyright (c) 2026 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish.shoal;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.Mth;
import net.minecraft.world.BossEvent;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;

import static net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_FACING;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.LIT;

/// A stationary, bell-summoned guardian whose breath can be interrupted by the citadel outlets.
@NotNullByDefault
public final class PelagicLeviathan extends Monster {
    /// Pulls swimmers toward the mouth.
    public static final int INHALE = 0;
    /// Armored until vented or ready to release a wave.
    public static final int HOLD = 1;
    /// An expanding blast with a safe lane above it.
    public static final int EXHALE = 2;
    /// The open gills take extra damage.
    public static final int EXPOSED = 3;
    /// Stage shared with the renderer.
    private static final EntityDataAccessor<Integer> PHASE =
            SynchedEntityData.defineId(PelagicLeviathan.class, EntityDataSerializers.INT);
    /// Inflation in twentieths, shared by the renderer and hit box.
    private static final EntityDataAccessor<Integer> SIZE =
            SynchedEntityData.defineId(PelagicLeviathan.class, EntityDataSerializers.INT);
    /// Visible only to nearby challengers.
    private final ServerBossEvent bar = new ServerBossEvent(getDisplayName(), BossEvent.BossBarColor.BLUE,
            BossEvent.BossBarOverlay.NOTCHED_10);
    /// A moving swimmer can intersect a single wave at most once.
    private final Set<UUID> struck = new HashSet<>();
    /// Ticks since entering the current stage.
    private int elapsed;
    /// The closed pair of outlets alternates at low health.
    private boolean closeEastWest;
    /// Delay before an abandoned encounter resets.
    private int unattended;
    /// Last rendered size for interpolation.
    private float previousSize;

    /// Starts deflated and ignores ordinary hostile despawn distances.
    public PelagicLeviathan(EntityType<? extends PelagicLeviathan> type, Level level) {
        super(type, level);
        setPersistenceRequired();
        setNoGravity(true);
        xpReward = 100;
    }

    /// Uses a single health pool across all breaths.
    static AttributeSupplier.Builder attributes() {
        return Monster.createMonsterAttributes().add(Attributes.MAX_HEALTH, 240).add(Attributes.ARMOR, 6)
                .add(Attributes.KNOCKBACK_RESISTANCE, 1).add(Attributes.MOVEMENT_SPEED, 0);
    }

    /// Initializes the windup and small hit box.
    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(PHASE, INHALE);
        builder.define(SIZE, 0);
    }

    /// The stage is authoritative even if a client joins mid-breath.
    public int phase() {
        return entityData.get(PHASE);
    }

    /// Returns the current fraction of the three-block expansion.
    public float inflation(float partialTick) {
        return Mth.lerp(partialTick, previousSize, entityData.get(SIZE) / 20F);
    }

    /// The body and its damageable bounds expand together.
    @Override
    protected EntityDimensions getDefaultDimensions(Pose pose) {
        float side = 5 + 3 * inflation(1);
        return EntityDimensions.scalable(side, side).withEyeHeight(side * .6F);
    }

    /// Updates both sides' collision bounds on each visible change.
    @Override
    public void onSyncedDataUpdated(EntityDataAccessor<?> key) {
        super.onSyncedDataUpdated(key);
        if (key.equals(SIZE)) refreshDimensions();
    }

    /// Captures the previous size before server AI advances the breath.
    @Override
    public void tick() {
        previousSize = inflation(1);
        super.tick();
    }

    /// The guardian turns over the central well without drifting into the walls.
    @Override
    public void travel(Vec3 velocity) {
        setDeltaMovement(Vec3.ZERO);
    }

    /// Neither swimmers nor passing mobs can dislodge the guardian.
    @Override
    public boolean isPushable() {
        return false;
    }

    /// Water currents cannot move the guardian.
    @Override
    public boolean isPushedByFluid() {
        return false;
    }

    /// Never transport a challenge to another dimension.
    @Override
    public boolean canUsePortal(boolean allowPassengers) {
        return false;
    }

    /// Rotates toward the closest participant and pauses while the room is empty.
    @Override
    protected void customServerAiStep() {
        var level = (ServerLevel) level();
        var players = level.getPlayers(player -> player.isAlive() && !player.isSpectator() && distanceToSqr(player) <= 32 * 32);
        for (var player : List.copyOf(bar.getPlayers())) {
            if (!players.contains(player)) bar.removePlayer(player);
        }
        if (players.isEmpty()) {
            if (++unattended >= 400) {
                outlets(level, false);
                discard();
            }
            return;
        }
        unattended = 0;
        ServerPlayer nearest = players.getFirst();
        for (var player : players) {
            bar.addPlayer(player);
            if (distanceToSqr(player) < distanceToSqr(nearest)) nearest = player;
        }
        var delta = nearest.position().subtract(position());
        float yaw = (float) (Mth.atan2(delta.z, delta.x) * Mth.RAD_TO_DEG) - 90;
        setYRot(Mth.approachDegrees(getYRot(), yaw, 5));
        setYBodyRot(getYRot());
        setYHeadRot(getYRot());
        bar.setProgress(getHealth() / getMaxHealth());
        breathe(level, players);
    }

    /// Removes the HUD immediately when a client leaves tracking range.
    @Override
    public void stopSeenByPlayer(ServerPlayer player) {
        super.stopSeenByPlayer(player);
        bar.removePlayer(player);
    }

    /// Restricts damage to the arena and exposes the gills after a vent or blast.
    @Override
    public boolean hurt(DamageSource source, float amount) {
        if (!source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
            @Nullable var attacker = source.getEntity();
            if (attacker == null || distanceToSqr(attacker) > 32 * 32) return false;
            if (phase() == HOLD) return false;
            if (phase() == EXPOSED) amount *= 1.75F;
        }
        return super.hurt(source, amount);
    }

    /// Extinguishes the outlets before the normal loot and experience drops.
    @Override
    public void die(DamageSource source) {
        if (level() instanceof ServerLevel level) {
            outlets(level, false);
            bar.removeAllPlayers();
        }
        super.die(source);
    }

    /// Low, submerged impact sound.
    @Override
    protected SoundEvent getHurtSound(DamageSource source) {
        return SoundEvents.ELDER_GUARDIAN_HURT;
    }

    /// Marks the end of the challenge.
    @Override
    protected SoundEvent getDeathSound() {
        return SoundEvents.ELDER_GUARDIAN_DEATH;
    }

    /// Runs one step of the encounter without changing the dimension's tide.
    void breathe(ServerLevel level, List<ServerPlayer> players) {
        if (elapsed == 0) {
            updateBar();
            SoundEvent sound = switch (phase()) {
                case HOLD -> SoundEvents.BELL_RESONATE;
                case EXHALE -> SoundEvents.GENERIC_EXPLODE.value();
                case EXPOSED -> SoundEvents.CONDUIT_DEACTIVATE;
                default -> SoundEvents.ELDER_GUARDIAN_AMBIENT;
            };
            level.playSound(null, blockPosition(), sound, SoundSource.HOSTILE, 2, .7F);
        }
        elapsed++;
        switch (phase()) {
            case INHALE -> {
                entityData.set(SIZE, elapsed / 4);
                inhale(level, players);
                if (elapsed >= 80) {
                    closeEastWest = !closeEastWest;
                    advance(HOLD);
                    outlets(level, true);
                }
            }
            case HOLD -> {
                if (elapsed % 10 == 0) signalOutlets(level);
                if (elapsed >= 120) {
                    outlets(level, false);
                    advance(EXHALE);
                }
            }
            case EXHALE -> {
                entityData.set(SIZE, Math.max(0, 20 - elapsed / 2));
                wave(level, players);
                if (elapsed >= 48) advance(EXPOSED);
            }
            case EXPOSED -> {
                entityData.set(SIZE, Math.max(0, entityData.get(SIZE) - 2));
                if (elapsed >= 100) advance(INHALE);
            }
        }
    }

    /// Displays the current counterplay on the boss bar.
    private void updateBar() {
        String key = switch (phase()) {
            case HOLD -> "hold";
            case EXHALE -> "exhale";
            case EXPOSED -> "exposed";
            default -> "inhale";
        };
        bar.setName(Component.translatable("boss.pufferfish_please.leviathan." + key, getDisplayName()));
        bar.setColor(switch (phase()) {
            case HOLD -> BossEvent.BossBarColor.YELLOW;
            case EXHALE -> BossEvent.BossBarColor.RED;
            case EXPOSED -> BossEvent.BossBarColor.GREEN;
            default -> BossEvent.BossBarColor.BLUE;
        });
    }

    /// Starts a new stage with a fresh wave hit list.
    private void advance(int next) {
        entityData.set(PHASE, next);
        elapsed = 0;
        struck.clear();
        updateBar();
    }

    /// Tests stone cover against the swimmer's actual head position.
    private boolean visible(ServerPlayer player) {
        return level().clip(new ClipContext(getBoundingBox().getCenter(), player.getEyePosition(),
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this)).getType() == HitResult.Type.MISS;
    }

    /// Draws swimmers and suspended particles inward. The stone ribs cut off the current.
    private void inhale(ServerLevel level, List<ServerPlayer> players) {
        var mouth = getBoundingBox().getCenter();
        if (elapsed % 4 == 0) {
            for (int i = 0; i < 8; i++) {
                double angle = elapsed * .04 + i * Math.PI / 4;
                var delta = new Vec3(Math.cos(angle), random.nextFloat() - .5, Math.sin(angle));
                var point = mouth.add(delta.scale(11));
                level.sendParticles(ParticleTypes.BUBBLE, point.x, point.y, point.z, 0,
                        -delta.x, -delta.y, -delta.z, .55);
            }
        }
        for (var player : players) {
            if (player.isCreative() || !player.isInWater() || !visible(player)) continue;
            var delta = mouth.subtract(player.getEyePosition());
            if (delta.lengthSqr() > 24 * 24) continue;
            if (delta.length() < getBbWidth() * .6 + 1) {
                if (elapsed % 20 == 0) player.hurt(damageSources().mobAttack(this), 5);
                continue;
            }
            var pull = delta.normalize();
            if (player.getDeltaMovement().dot(pull) < .32) {
                player.push(pull.scale(player.isShiftKeyDown() ? .025 : .065));
                player.hurtMarked = true;
            }
        }
    }

    /// Expands a horizontal wave. A swimmer can pass above it or wait in cover.
    private void wave(ServerLevel level, List<ServerPlayer> players) {
        var origin = position().add(0, 1, 0);
        double radius = elapsed * .5;
        if (elapsed % 3 == 0) {
            for (int i = 0; i < 32; i++) {
                double angle = Math.PI * i / 16;
                double x = origin.x + radius * Math.cos(angle), z = origin.z + radius * Math.sin(angle);
                level.sendParticles(ParticleTypes.BUBBLE_COLUMN_UP, x, origin.y, z, 6, .25, 2, .25, .035);
            }
        }
        for (var player : players) {
            if (player.isCreative() || struck.contains(player.getUUID())) continue;
            var delta = player.position().subtract(origin);
            if (Math.abs(delta.y) > 6 || Math.abs(delta.horizontalDistance() - radius) > 1 || !visible(player)) continue;
            struck.add(player.getUUID());
            // Use blast damage for equipment interactions without touching any blocks.
            if (player.hurt(damageSources().explosion(this, this), 14)) {
                player.push(delta.x / Math.max(1, radius) * .85, .3, delta.z / Math.max(1, radius) * .85);
                player.hurtMarked = true;
            }
        }
    }

    /// Opens all four branches or alternating pairs during the second half.
    private void outlets(ServerLevel level, boolean open) {
        for (var side : Direction.Plane.HORIZONTAL) {
            BlockPos pos = blockPosition().below(4).relative(side, 13);
            if (!level.hasChunkAt(pos)) continue;
            var state = level.getBlockState(pos);
            if (!state.is(SovereignBlocks.VANE.get())) continue;
            boolean available = open && (getHealth() > getMaxHealth() * .5F
                    || (side.getAxis() == Direction.Axis.X) != closeEastWest);
            level.setBlockAndUpdate(pos, state.setValue(LIT, available).setValue(HORIZONTAL_FACING, side.getClockWise()));
        }
    }

    /// Makes usable branches visible from the far side of the hall.
    private void signalOutlets(ServerLevel level) {
        for (var side : Direction.Plane.HORIZONTAL) {
            var pos = blockPosition().below(4).relative(side, 13);
            if (!level.hasChunkAt(pos)) continue;
            var state = level.getBlockState(pos);
            if (state.is(SovereignBlocks.VANE.get()) && state.getValue(LIT)) {
                level.sendParticles(ParticleTypes.GLOW, pos.getX() + .5, pos.getY() + 2, pos.getZ() + .5,
                        18, .35, 1.2, .35, .025);
            }
        }
    }

    /// A flooded channel vents the shared guard immediately, even between AI ticks.
    boolean vent(ServerLevel level, BlockPos pos, Direction facing) {
        var target = blockPosition().below(4);
        if (phase() != HOLD || !pos.relative(facing, 13).equals(target)) return false;
        for (int i = 1; i <= 13; i++) {
            if (!GillBrickBlock.openWater(level, pos.relative(facing, i))) return false;
        }
        for (int i = 1; i <= 13; i++) {
            var point = pos.relative(facing, i).getCenter();
            level.sendParticles(ParticleTypes.BUBBLE_COLUMN_UP, point.x, point.y, point.z, 5, .2, .3, .2, .02);
        }
        level.sendParticles(ParticleTypes.BUBBLE_COLUMN_UP, getX(), getY(), getZ(), 120, 1, 3, 1, .1);
        outlets(level, false);
        advance(EXPOSED);
        return true;
    }

    /// Saves interrupted breaths, including any swimmers the active wave has already struck.
    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.putInt("Breath", phase());
        tag.putInt("BreathTime", elapsed);
        tag.putInt("Inflation", entityData.get(SIZE));
        tag.putBoolean("EastWest", closeEastWest);
        var hits = new ListTag();
        for (var id : struck) hits.add(NbtUtils.createUUID(id));
        tag.put("Struck", hits);
    }

    /// Resumes the same stage without replaying an attack on reload.
    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        advance(Mth.clamp(tag.getInt("Breath"), INHALE, EXPOSED));
        elapsed = Mth.clamp(tag.getInt("BreathTime"), 0, 120);
        entityData.set(SIZE, Mth.clamp(tag.getInt("Inflation"), 0, 20));
        previousSize = inflation(1);
        closeEastWest = tag.getBoolean("EastWest");
        for (var id : tag.getList("Struck", Tag.TAG_INT_ARRAY)) struck.add(NbtUtils.loadUUID(id));
    }
}
