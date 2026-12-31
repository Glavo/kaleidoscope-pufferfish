// Copyright (c) 2026 Glavo
// SPDX-License-Identifier: MPL-2.0

package org.glavo.mcmod.pufferfish.entity;

import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.MoverType;
import org.glavo.mcmod.pufferfish.PufferfishBalloonConfig;
import org.glavo.mcmod.pufferfish.PufferfishWindBurst;
import org.glavo.mcmod.pufferfish.weather.PufferfishWeather;
import org.glavo.mcmod.pufferfish.weather.PufferfishWeatherType;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;

/// Buoyancy, altitude limits, heavy bathyscaphe diving, mooring sway, and squall wind physics for balloons.
@NotNullByDefault
final class BalloonFlightPhysics {
    /// Static balloon flight physics helper class only.
    private BalloonFlightPhysics() {}

    /// Advances balloon flight, mooring, diving, horizontal thrust, and soft-landing physics by one tick.
    static void tick(PufferfishBalloon balloon) {
        var specs = balloon.specs();
        var driver = balloon.getControllingPassenger();
        boolean driven = driver != null && specs.equipped();
        if (!driven) {
            balloon.inputForward = false;
            balloon.inputBack = false;
            balloon.inputLeft = false;
            balloon.inputRight = false;
            balloon.inputAscend = false;
            balloon.inputDescend = false;
        }
        balloon.updateSteeringYaw();

        var vel = balloon.getDeltaMovement();
        double vx = vel.x;
        double vy = vel.y;
        double vz = vel.z;
        boolean inWater = balloon.isInWater();

        // Tethered harbor mooring keeps the balloon bobbing softly above its anchor point.
        @Nullable var leashHolder = balloon.isLeashed() ? balloon.getLeashHolder() : null;
        if (leashHolder != null && leashHolder.level() == balloon.level()) {
            var anchor = leashHolder.position();
            double targetY = specs.equipped() && !specs.heavy()
                    ? anchor.y + 3.6 + Math.sin(balloon.tickCount * 0.06) * 0.35 : anchor.y;
            double dx = anchor.x - balloon.getX();
            double dz = anchor.z - balloon.getZ();
            double horiz = Math.hypot(dx, dz);
            if (horiz > 2.2) {
                double pull = Math.min(0.08, (horiz - 2.2) * 0.03);
                vx += (dx / horiz) * pull;
                vz += (dz / horiz) * pull;
            }
            if (specs.equipped() && !specs.heavy()) {
                vy = Mth.lerp(0.14, vy, (targetY - balloon.getY()) * 0.12);
            } else {
                vy -= 0.04;
            }
            vx *= 0.85;
            vz *= 0.85;
        } else if (!specs.equipped()) {
            // Empty basket drops swiftly in air and floats gently on water.
            if (inWater) {
                double depth = balloon.getFluidHeight(FluidTags.WATER);
                vy = depth > 0.25 ? vy + 0.08 : Math.max(vy, 0.0);
                vy *= 0.72;
                balloon.fallDistance = 0.0F;
            } else {
                vy -= 0.055;
            }
            vx *= 0.88;
            vz *= 0.88;
        } else if (specs.heavy()) {
            // Heavy bathyscaphe easter egg: grounded in air, agile submarine underwater.
            if (inWater) {
                double vTarget = balloon.inputAscend ? specs.underwaterClimbSpeed()
                        : balloon.inputDescend ? -specs.underwaterClimbSpeed() : 0.0;
                vy = Mth.lerp(0.22, vy, vTarget);
                balloon.fallDistance = 0.0F;
            } else {
                vy -= 0.08;
                if (balloon.inputAscend && balloon.onGround() && balloon.heavyGroanCooldown <= 0) {
                    balloon.heavyGroanCooldown = 25;
                    balloon.level().playSound(null, balloon.blockPosition(),
                            SoundEvents.PUFFER_FISH_BLOW_OUT, SoundSource.PLAYERS, 0.75F, 0.45F);
                    vy = 0.05;
                }
            }
        } else {
            // Standard buoyant pufferfish hot-air balloon.
            double speedMult = PufferfishBalloonConfig.value(PufferfishBalloonConfig.ASCEND_SPEED_MULTIPLIER);
            double pressureMult = 1.0 + 0.18 * balloon.pressure();
            double thermalMult = specs.netherite() && balloon.isOverThermalHeat()
                    && PufferfishBalloonConfig.value(PufferfishBalloonConfig.NETHER_THERMAL_BONUS_ENABLED) ? 1.25 : 1.0;
            int maxAlt = specs.maxAltitude(balloon.level(), PufferfishBalloonConfig.value(PufferfishBalloonConfig.CEILING_OFFSET));
            double climbRate = specs.climbSpeed() * speedMult * pressureMult * thermalMult;
            double descendRate = Math.max(0.14, specs.climbSpeed() * 1.15) * speedMult;

            if (inWater) {
                double depth = balloon.getFluidHeight(FluidTags.WATER);
                double floatTarget = balloon.inputAscend ? Math.max(0.16, climbRate) : (depth > 0.25 ? 0.12 : 0.0);
                vy = Mth.lerp(0.24, vy, floatTarget);
                balloon.fallDistance = 0.0F;
            } else if (balloon.inputAscend && balloon.getY() < maxAlt && climbRate > 0.0) {
                vy = Mth.lerp(0.22, vy, climbRate);
                balloon.fallDistance = 0.0F;
            } else if (balloon.inputDescend) {
                vy = Mth.lerp(0.22, vy, -descendRate);
                if (specs.windBurstLevel() > 0) balloon.fallDistance = 0.0F;
            } else {
                double drift = switch (specs.deflationStage()) {
                    case 2 -> -0.015;
                    case 3 -> -0.06;
                    default -> 0.0;
                };
                vy = Mth.lerp(0.18, vy, drift);
                if (balloon.getY() > maxAlt && vy > 0.0) vy = 0.0;
            }
        }

        // Horizontal flight thrust.
        double rad = balloon.getYRot() * Mth.DEG_TO_RAD;
        double fwdX = -Mth.sin((float) rad);
        double fwdZ = Mth.cos((float) rad);
        if (driven && !balloon.isLeashed()) {
            double hMult = PufferfishBalloonConfig.value(PufferfishBalloonConfig.SPEED_MULTIPLIER);
            double pressureMult = 1.0 + 0.10 * balloon.pressure();
            double thermalMult = specs.netherite() && balloon.isOverThermalHeat()
                    && PufferfishBalloonConfig.value(PufferfishBalloonConfig.NETHER_THERMAL_BONUS_ENABLED) ? 1.25 : 1.0;
            double weatherMult = specs.radiant()
                    && PufferfishWeather.isActive(balloon.level(), PufferfishWeatherType.STARLIGHT_TIDE) ? 1.15 : 1.0;
            double baseSpeed = specs.heavy() && inWater ? specs.underwaterHorizontalSpeed() : specs.horizontalSpeed();
            double topSpeed = baseSpeed * hMult * pressureMult * thermalMult * weatherMult;
            if (balloon.inputForward) {
                vx += fwdX * topSpeed * 0.24;
                vz += fwdZ * topSpeed * 0.24;
            } else if (balloon.inputBack) {
                vx -= fwdX * topSpeed * 0.18;
                vz -= fwdZ * topSpeed * 0.18;
            }
            double hSpeed = Math.hypot(vx, vz);
            if (hSpeed > topSpeed && topSpeed > 0.0) {
                double scale = topSpeed / hSpeed;
                vx *= scale;
                vz *= scale;
            }
        }
        vx *= 0.88;
        vz *= 0.88;

        // Abyssal Squall crosswinds buffet light balloons at high altitude.
        if (!specs.windStable() && specs.equipped() && !inWater && !balloon.isLeashed()
                && balloon.getY() > BalloonSpecs.baseSeaLevel(balloon.level()) + 24
                && PufferfishWeather.isActive(balloon.level(), PufferfishWeatherType.ABYSSAL_SQUALL)) {
            double gust = Math.sin(balloon.tickCount * 0.04) * 0.025;
            vx += gust;
            vz += Math.cos(balloon.tickCount * 0.03) * 0.018;
        }

        if (specs.fireResistant()) {
            balloon.clearFire();
            for (var passenger : balloon.getPassengers()) passenger.clearFire();
        }

        balloon.updateValveState();
        balloon.setDeltaMovement(vx, vy, vz);
        balloon.move(MoverType.SELF, balloon.getDeltaMovement());

        boolean supported = balloon.onGround() || inWater;
        if (supported && !balloon.wasSupported && balloon.fallDistance > 2.5F
                && specs.windBurstLevel() > 0 && !balloon.level().isClientSide) {
            PufferfishWindBurst.burst(balloon, balloon.balloonFishRaw(), balloon.position());
            balloon.fallDistance = 0.0F;
        }
        if (supported) balloon.fallDistance = 0.0F;
        balloon.wasSupported = supported;
    }
}
