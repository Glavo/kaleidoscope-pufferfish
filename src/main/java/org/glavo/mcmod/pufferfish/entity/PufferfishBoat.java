// Copyright (c) 2026 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish.entity;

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

public final class PufferfishBoat extends Boat {
    public static final float FRONT_SEAT = 0.2F;
    public static final float REAR_SEAT = -0.75F;
    private final String skinBoatName;

    public PufferfishBoat(EntityType<? extends Boat> type, Level level, String skinBoatName) {
        super(type, level);
        this.skinBoatName = skinBoatName;
    }

    public String skinBoatName() { return skinBoatName; }

    public boolean isHeavy() { return skinBoatName.equals("heavy_pufferfish_skin_boat"); }

    /// Sturdy hulls ignore blast damage without protecting their passengers.
    @Override
    public boolean isInvulnerableTo(DamageSource source) {
        return super.isInvulnerableTo(source)
                || source.is(DamageTypeTags.IS_EXPLOSION) && skinBoatName.equals("sturdy_pufferfish_skin_boat");
    }

    public void sinkInWater() {
        setDeltaMovement(getDeltaMovement().add(0, -getGravity(), 0).multiply(0.9F, 0.9F, 0.9F));
    }

    @Override
    protected boolean canAddPassenger(Entity passenger) {
        return isHeavy() ? getPassengers().size() < getMaxPassengers() : super.canAddPassenger(passenger);
    }

    @Override
    public Item getDropItem() { return PufferfishBoats.VARIANTS.get(skinBoatName).item().get(); }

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

    /// Applies weather bonuses and amethyst crystal chime splash effects on skin boats.
    @Override
    public void tick() {
        super.tick();
        if (!level().isClientSide
                && isInWater()
                && level() instanceof net.minecraft.server.level.ServerLevel server) {
            if (skinBoatName.equals("void_pufferfish_skin_boat") && tickCount % 3 == 0
                    && (getDeltaMovement().horizontalDistanceSqr() > 0.0025 || getPaddleState(0) || getPaddleState(1))) {
                var wake = position().subtract(net.minecraft.world.phys.Vec3.directionFromRotation(0, getYRot()).scale(0.9));
                server.sendParticles(net.minecraft.core.particles.ParticleTypes.DRAGON_BREATH,
                        wake.x, wake.y + 0.1, wake.z, 4, 0.22, 0.04, 0.22, 0.015);
            }
            if (skinBoatName.equals("amethyst_pufferfish_skin_boat")
                    && (horizontalCollision || (getControllingPassenger() != null && getDeltaMovement().horizontalDistanceSqr() > 0.04))
                    && tickCount % 20 == 0) {
                server.playSound(null, blockPosition(), net.minecraft.sounds.SoundEvents.AMETHYST_BLOCK_CHIME,
                        net.minecraft.sounds.SoundSource.NEUTRAL, 0.35F, 1.35F);
                server.sendParticles(net.minecraft.core.particles.ParticleTypes.END_ROD,
                        getX(), getY() + 0.2, getZ(), 3, 0.35, 0.1, 0.35, 0.02);
            } else if (skinBoatName.equals("sculk_pufferfish_skin_boat")
                    && tickCount % org.glavo.mcmod.pufferfish.SculkPufferfishBehavior.SONAR_INTERVAL_TICKS == 0) {
                org.glavo.mcmod.pufferfish.SculkPufferfishBehavior.sonarPulse(
                        server, blockPosition(), getControllingPassenger(), org.glavo.mcmod.pufferfish.SculkPufferfishBehavior.BOAT_SONAR_RADIUS);
            }
        }
        if (level().dimension() != org.glavo.mcmod.pufferfish.shoal.PelagicShoal.LEVEL) return;
        if (skinBoatName.equals("radiant_pufferfish_skin_boat")
                && isInWater()
                && getControllingPassenger() != null
                && org.glavo.mcmod.pufferfish.weather.PufferfishWeather.isActive(
                        level(), org.glavo.mcmod.pufferfish.weather.PufferfishWeatherType.STARLIGHT_TIDE)) {
            var motion = getDeltaMovement();
            double speed = motion.horizontalDistance();
            if (speed > 0.02 && speed < 0.72) {
                setDeltaMovement(motion.x * 1.03, motion.y, motion.z * 1.03);
            }
        } else if (org.glavo.mcmod.pufferfish.weather.PufferfishWeather.isActive(
                        level(), org.glavo.mcmod.pufferfish.weather.PufferfishWeatherType.ABYSSAL_SQUALL)
                && getY() >= 126.0
                && !isHeavy()
                && !skinBoatName.equals("sturdy_pufferfish_skin_boat")
                && level().canSeeSky(blockPosition())) {
            double angle = level().getGameTime() * 0.002;
            setDeltaMovement(getDeltaMovement().add(Math.cos(angle) * 0.004, 0.0, Math.sin(angle) * 0.004));
        }
    }
}
