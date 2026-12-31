// Copyright (c) 2026 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish.entity;

import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.vehicle.Boat;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.glavo.mcmod.pufferfish.PufferfishBoats;
import org.glavo.mcmod.pufferfish.PufferfishMaterial;
import org.glavo.mcmod.pufferfish.PufferfishVariant;
import org.glavo.mcmod.pufferfish.SculkPufferfishBehavior;
import org.glavo.mcmod.pufferfish.shoal.PelagicShoal;
import org.glavo.mcmod.pufferfish.weather.PufferfishWeather;
import org.glavo.mcmod.pufferfish.weather.PufferfishWeatherType;
import org.jetbrains.annotations.NotNullByDefault;

/// A pufferfish skin boat holding its exact variant for material-specific buoyancy, defense and weather behavior.
@NotNullByDefault
public final class PufferfishBoat extends Boat {
    /// Local Z offset for the front passenger seat.
    public static final float FRONT_SEAT = 0.2F;
    /// Local Z offset for the rear passenger seat.
    public static final float REAR_SEAT = -0.75F;
    /// Pufferfish variant associated with this hull.
    private final PufferfishVariant variant;
    /// Cached registry/texture name derived from the variant.
    private final String skinBoatName;

    /// Constructs a skin boat entity tied to the specified pufferfish variant.
    public PufferfishBoat(EntityType<? extends Boat> type, Level level, PufferfishVariant variant) {
        super(type, level);
        this.variant = variant;
        this.skinBoatName = variant.skinName() + "_boat";
    }

    /// Returns the pufferfish variant represented by this boat.
    public PufferfishVariant variant() {
        return variant;
    }

    /// Returns the boat material derived from its variant.
    public PufferfishMaterial material() {
        return variant.material();
    }

    /// Returns the skin boat registry and texture base name.
    public String skinBoatName() {
        return skinBoatName;
    }

    /// Returns whether this boat uses the heavy sinking hull.
    public boolean isHeavy() {
        return material() == PufferfishMaterial.HEAVY;
    }

    /// Sturdy hulls ignore blast damage without protecting their passengers.
    @Override
    public boolean isInvulnerableTo(DamageSource source) {
        return super.isInvulnerableTo(source)
                || source.is(DamageTypeTags.IS_EXPLOSION) && material() == PufferfishMaterial.STURDY;
    }

    /// Applies heavy hull sinking physics in water.
    public void sinkInWater() {
        setDeltaMovement(getDeltaMovement().add(0, -getGravity(), 0).multiply(0.9F, 0.9F, 0.9F));
    }

    @Override
    protected boolean canAddPassenger(Entity passenger) {
        return isHeavy() ? getPassengers().size() < getMaxPassengers() : super.canAddPassenger(passenger);
    }

    @Override
    public Item getDropItem() {
        return PufferfishBoats.VARIANTS.get(skinBoatName).item().get();
    }

    @Override
    protected Vec3 getPassengerAttachmentPoint(Entity passenger, EntityDimensions dimensions, float partialTick) {
        float seat = getPassengers().indexOf(passenger) > 0 ? REAR_SEAT : FRONT_SEAT;
        return new Vec3(0, 0.33, seat).yRot(-getYRot() * (float) (Math.PI / 180));
    }

    /// Falls return the skin boat rather than vanilla wooden planks.
    @Override
    public boolean causeFallDamage(float distance, float multiplier, DamageSource source) {
        if (distance > 3 && !level().isClientSide && !isRemoved()) {
            destroy(source);
            return true;
        }
        return false;
    }

    /// Applies weather bonuses and material-specific wake, chime and sonar effects on skin boats.
    @Override
    public void tick() {
        super.tick();
        if (!level().isClientSide && isInWater() && level() instanceof ServerLevel server) {
            if (material() == PufferfishMaterial.VOID && tickCount % 3 == 0
                    && (getDeltaMovement().horizontalDistanceSqr() > 0.0025 || getPaddleState(0) || getPaddleState(1))) {
                var wake = position().subtract(Vec3.directionFromRotation(0, getYRot()).scale(0.9));
                server.sendParticles(ParticleTypes.DRAGON_BREATH,
                        wake.x, wake.y + 0.1, wake.z, 4, 0.22, 0.04, 0.22, 0.015);
            }
            if (material() == PufferfishMaterial.AMETHYST
                    && (horizontalCollision || (getControllingPassenger() != null && getDeltaMovement().horizontalDistanceSqr() > 0.04))
                    && tickCount % 20 == 0) {
                server.playSound(null, blockPosition(), SoundEvents.AMETHYST_BLOCK_CHIME,
                        SoundSource.NEUTRAL, 0.35F, 1.35F);
                server.sendParticles(ParticleTypes.END_ROD,
                        getX(), getY() + 0.2, getZ(), 3, 0.35, 0.1, 0.35, 0.02);
            } else if (material() == PufferfishMaterial.SCULK
                    && tickCount % SculkPufferfishBehavior.SONAR_INTERVAL_TICKS == 0) {
                SculkPufferfishBehavior.sonarPulse(
                        server, blockPosition(), getControllingPassenger(), SculkPufferfishBehavior.BOAT_SONAR_RADIUS);
            }
        }
        if (level().dimension() != PelagicShoal.LEVEL) return;
        if (material() == PufferfishMaterial.RADIANT
                && isInWater()
                && getControllingPassenger() != null
                && PufferfishWeather.isActive(level(), PufferfishWeatherType.STARLIGHT_TIDE)) {
            var motion = getDeltaMovement();
            double speed = motion.horizontalDistance();
            if (speed > 0.02 && speed < 0.72) {
                setDeltaMovement(motion.x * 1.03, motion.y, motion.z * 1.03);
            }
        } else if (PufferfishWeather.isActive(level(), PufferfishWeatherType.ABYSSAL_SQUALL)
                && getY() >= 126.0
                && !isHeavy()
                && material() != PufferfishMaterial.STURDY
                && level().canSeeSky(blockPosition())) {
            double angle = level().getGameTime() * 0.002;
            setDeltaMovement(getDeltaMovement().add(Math.cos(angle) * 0.004, 0.0, Math.sin(angle) * 0.004));
        }
    }
}
